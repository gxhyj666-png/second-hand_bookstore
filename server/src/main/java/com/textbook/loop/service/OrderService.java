package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.*;
import com.textbook.loop.mapper.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 交易主流程（打磨后的三态模型）：
 *
 * <pre>
 *   下单 PENDING_PAY（仅维持 5 分钟，超时自动关闭）
 *     → 支付 WAIT_VERIFY（卖家可生成 6 位核销码，15 分钟有效，且不晚于约定时间后 15 分钟）
 *     → 线下见面，卖家输入核销码 + 上传签到照片 → COMPLETED（商品 SOLD、结算、双方信用 +5）
 *
 *   取消：待支付买卖双方均可取消；已付款未核销可取消（买家/卖家，责任方扣 3 分）
 *   退货：REFUNDING（RETURN 退货退款 / REFUND_ONLY 仅退款）→ 卖家同意 → 退款
 *         卖家拒绝 → 买家申请介入 ARBITRATING → 平台判定：强制退款（卖家 -5）或交易维持（买家 -5）
 *
 *   爽约：约定时间 +30 分钟后可上报，被上报方 -5 信用分。
 * </pre>
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BizOrdersMapper ordersMapper;
    private final BizListingMapper listingMapper;
    private final SysIdempotentMapper idempotentMapper;
    private final BizPickupPointMapper pointMapper;
    private final BizPickupVerifyMapper verifyMapper;
    private final BizSettlementMapper settlementMapper;
    private final BizMeetMapper meetMapper;
    private final BizRefundMapper refundMapper;
    private final BizNoShowMapper noShowMapper;
    private final BizPromotionMapper promotionMapper;
    private final BizCommissionMapper commissionMapper;
    private final SysUserMapper userMapper;
    private final BizCreditLogMapper creditLogMapper;
    private final NoticeService noticeService;
    private final IdentityService identityService;
    private final AppProps props;
    private final PaymentService paymentService;
    private final MembershipService membershipService;
    private final ReferralService referralService;
    private final SysSchoolMapper schoolMapper;

    public OrderService(BizOrdersMapper ordersMapper, BizListingMapper listingMapper,
                        SysIdempotentMapper idempotentMapper, BizPickupPointMapper pointMapper,
                        BizPickupVerifyMapper verifyMapper, BizSettlementMapper settlementMapper,
                        BizMeetMapper meetMapper, BizRefundMapper refundMapper, BizNoShowMapper noShowMapper,
                        BizPromotionMapper promotionMapper, BizCommissionMapper commissionMapper,
                        SysUserMapper userMapper, BizCreditLogMapper creditLogMapper,
                        NoticeService noticeService, IdentityService identityService, AppProps props,
                        PaymentService paymentService, MembershipService membershipService,
                        ReferralService referralService, SysSchoolMapper schoolMapper) {
        this.ordersMapper = ordersMapper;
        this.listingMapper = listingMapper;
        this.idempotentMapper = idempotentMapper;
        this.pointMapper = pointMapper;
        this.verifyMapper = verifyMapper;
        this.settlementMapper = settlementMapper;
        this.meetMapper = meetMapper;
        this.refundMapper = refundMapper;
        this.noShowMapper = noShowMapper;
        this.promotionMapper = promotionMapper;
        this.commissionMapper = commissionMapper;
        this.userMapper = userMapper;
        this.creditLogMapper = creditLogMapper;
        this.noticeService = noticeService;
        this.identityService = identityService;
        this.props = props;
        this.paymentService = paymentService;
        this.membershipService = membershipService;
        this.referralService = referralService;
        this.schoolMapper = schoolMapper;
    }

    // ------------------------------------------------------------------ 下单/支付

    @Transactional
    public BizOrders create(Long buyerId, Long listingId, Long pointId, String requestId) {
        identityService.requireTradePermission(buyerId);
        String scene = "CREATE_ORDER";
        if (requestId != null && !requestId.isBlank()) {
            SysIdempotent key = new SysIdempotent();
            key.setRequestId(requestId);
            key.setScene(scene);
            key.setResult("");
            try {
                idempotentMapper.insert(key);
            } catch (DuplicateKeyException e) {
                SysIdempotent exist = idempotentMapper.selectById(requestId);
                if (exist != null && exist.getResult() != null && !exist.getResult().isBlank()) {
                    BizOrders done = ordersMapper.selectById(Long.valueOf(exist.getResult()));
                    if (done != null) {
                        return done;
                    }
                }
                throw BizException.conflict("请求正在处理，请勿重复提交");
            }
        }

        BizListing listing = listingMapper.selectById(listingId);
        if (listing == null || !"ON_SALE".equals(listing.getStatus())) {
            throw BizException.conflict("商品已下架或已被预订");
        }
        if (listing.getSellerId().equals(buyerId)) {
            throw BizException.badRequest("不能购买自己发布的商品");
        }
        int locked = listingMapper.update(null, new LambdaUpdateWrapper<BizListing>()
                .eq(BizListing::getId, listingId)
                .eq(BizListing::getStatus, "ON_SALE")
                .set(BizListing::getStatus, "LOCKED"));
        if (locked == 0) {
            throw BizException.conflict("商品已被其他人抢先下单");
        }

        BizOrders order = new BizOrders();
        order.setOrderNo("TB" + LocalDateTime.now().format(NO_FMT) + String.format("%06d", RANDOM.nextInt(1_000_000)));
        order.setBuyerId(buyerId);
        order.setSellerId(listing.getSellerId());
        order.setListingId(listing.getId());
        order.setTextbookId(listing.getTextbookId());
        Long merchantId = listing.getMerchantId() == null ? 0L : listing.getMerchantId();
        if (merchantId <= 0) {
            // 历史/个体端发布的商品可能没带商户 ID：按下单卖家的商户归属兜底，保证商户订单列表能查到
            SysUser seller = userMapper.selectById(listing.getSellerId());
            if (seller != null && seller.getMerchantId() != null && seller.getMerchantId() > 0) {
                merchantId = seller.getMerchantId();
            }
        }
        order.setMerchantId(merchantId);
        if (pointId != null && pointId > 0) {
            BizPickupPoint point = pointMapper.selectById(pointId);
            if (point == null) {
                throw BizException.notFound("自提点不存在");
            }
            order.setPointId(pointId);
            order.setMeetPlace(point.getAddress());
        } else {
            order.setPointId(0L);
            // 买家不再选面交地点：见面地点与时间以卖家发布商品时填写的取书地点/时间为准
            String place = listing.getPickupPlace();
            order.setMeetPlace(place == null ? "" : place.trim());
            LocalDateTime pickupTime = listing.getPickupTime();
            if (pickupTime != null && pickupTime.isAfter(LocalDateTime.now())) {
                order.setMeetTime(pickupTime);
            }
        }
        order.setAmount(listing.getPrice());
        // 平台服务费由卖家在「确认订单」时支付：下单时按阶梯价算好并落库，卖家确认时照此金额收款
        order.setCommission(platformFee(listing.getPrice()));
        order.setFeeStatus("UNPAID");
        order.setStatus("PENDING_PAY");
        order.setVerifyCode("");
        order.setPayChannel("");
        order.setRemark("");
        order.setConfirmDeadline(LocalDateTime.now().plusMinutes(props.getOrderExpireMinutes()));
        order.setExpireAt(order.getConfirmDeadline());
        order.setMeetChangeCount(0);
        ordersMapper.insert(order);

        if (requestId != null && !requestId.isBlank()) {
            idempotentMapper.update(null, new LambdaUpdateWrapper<SysIdempotent>()
                    .eq(SysIdempotent::getRequestId, requestId)
                    .eq(SysIdempotent::getScene, scene)
                    .set(SysIdempotent::getResult, String.valueOf(order.getId())));
        }
        noticeService.push(listing.getSellerId(), "ORDER", "收到新订单",
                "有人下单了《" + listing.getTitle() + "》，请尽快与买家约定见面时间地点。", "ORDER", order.getId());
        return order;
    }

    public BizOrders byNo(String orderNo) {
        BizOrders order = ordersMapper.selectOne(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getOrderNo, orderNo).last("limit 1"));
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        return order;
    }

    /** 兼容老调用：PC 端微信扫码。 */
    public BizOrders confirm(Long sellerId, String orderNo, String channel) {
        return confirm(sellerId, orderNo, channel, "PC", null);
    }

    /**
     * 卖家确认订单并支付平台服务费：PENDING_PAY → MEET_PENDING。
     * 待确认只维持 10 分钟；卖家有未结清服务费的历史订单时先拦下。
     * {@code client}=PC 只出微信二维码，MOBILE/APP 可走微信 H5 或支付宝跳转。
     */
    @Transactional
    public BizOrders confirm(Long sellerId, String orderNo, String channel, String client, String clientIp) {
        BizOrders order = byNo(orderNo);
        if (!order.getSellerId().equals(sellerId)) {
            throw BizException.forbidden("只有卖家可以确认订单");
        }
        if (!"PENDING_PAY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可确认：" + order.getStatus());
        }
        LocalDateTime now = LocalDateTime.now();
        if (order.getExpireAt() != null && order.getExpireAt().isBefore(now)) {
            closeOrder(order, "超时未确认自动取消", "TIMEOUT");
            throw BizException.conflict("订单已超时自动取消");
        }
        long unpaid = ordersMapper.selectCount(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getSellerId, sellerId)
                .in(BizOrders::getFeeStatus, "UNPAID", "PAYING")
                .eq(BizOrders::getStatus, "MEET_PENDING"));
        if (unpaid > 0) {
            throw BizException.conflict("你有 " + unpaid + " 笔订单的平台服务费尚未结清，请先支付后再确认新订单");
        }
        order.setCommission(settlementFee(order));
        boolean memberFree = membershipService.applyFreeFee(order);
        boolean feePaid = true;
        if (!memberFree) {
            var pay = paymentService.chargeOrderFee(order, sellerId, channel, client, clientIp);
            feePaid = "PAID".equals(pay.getStatus());
        }
        if (!feePaid) {
            // 微信扫码待支付：订单停在待支付，等回调/主动查单确认后再推进
            order.setStatus("PENDING_PAY");
            if (order.getMeetPlace() == null) {
                order.setMeetPlace("");
            }
            ordersMapper.updateById(order);
            return order;
        }
        order.setStatus("MEET_PENDING");
        if (order.getMeetPlace() == null) {
            order.setMeetPlace("");
        }
        ordersMapper.updateById(order);
        noticeService.push(order.getBuyerId(), "ORDER", "卖家已确认订单",
                memberFree
                        ? "订单 " + orderNo + " 已确认，卖家会员免除了本单平台服务费。请与卖家确认见面地点与时间。"
                        : "订单 " + orderNo + " 已确认，平台服务费已支付。请与卖家确认见面地点与时间。",
                "ORDER", order.getId());
        return order;
    }

    /** 卖家修改交易地点与时间：地点时间待确认阶段只允许修改一次。 */
    @Transactional
    public BizOrders changeMeet(Long sellerId, String orderNo, String place, LocalDateTime time) {
        BizOrders order = byNo(orderNo);
        if (!order.getSellerId().equals(sellerId)) {
            throw BizException.forbidden("只有卖家可以修改交易地点和时间");
        }
        if (!"MEET_PENDING".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可修改地点时间：" + order.getStatus());
        }
        if (place == null || place.isBlank()) {
            throw BizException.badRequest("请填写交易地点");
        }
        if (time == null) {
            throw BizException.badRequest("请选择交易时间");
        }
        int changed = order.getMeetChangeCount() == null ? 0 : order.getMeetChangeCount();
        if (changed >= 1) {
            throw BizException.conflict("交易地点和时间只允许修改一次");
        }
        order.setMeetPlace(place.trim());
        order.setMeetTime(time);
        order.setMeetChangeCount(changed + 1);
        ordersMapper.updateById(order);
        noticeService.push(order.getBuyerId(), "MEET", "卖家修改了交易地点和时间",
                order.getMeetPlace() + " / " + order.getMeetTime() + "，请确认。", "ORDER", order.getId());
        return order;
    }

    /** 买家确认变更后的交易地点与时间：MEET_PENDING → WAIT_VERIFY，并生成核销码。 */
    @Transactional
    public BizOrders confirmMeetChange(Long buyerId, String orderNo) {
        BizOrders order = byNo(orderNo);
        if (!order.getBuyerId().equals(buyerId)) {
            throw BizException.forbidden("只有买家可以确认交易地点和时间");
        }
        if (!"MEET_PENDING".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可确认地点时间：" + order.getStatus());
        }
        // 卖家没改过地点时间时，用下单时选的自提点兜底，保证买家可以确认推进
        if (order.getMeetPlace() == null || order.getMeetPlace().isBlank()) {
            order.setMeetPlace("校园内当面交易（地点可再约）");
        }
        if (order.getMeetTime() == null) {
            order.setMeetTime(LocalDateTime.now().plusHours(2));
        }
        order.setStatus("WAIT_VERIFY");
        issueCode(order);
        ordersMapper.updateById(order);
        noticeService.push(order.getSellerId(), "ORDER", "买家已确认交易地点和时间",
                "订单 " + orderNo + " 已进入待核销，见面后请输入买家出示的 6 位核销码。", "ORDER", order.getId());
        return order;
    }

    @Transactional
    public BizOrders cancel(Long operatorId, String orderNo) {
        BizOrders order = byNo(orderNo);
        boolean isBuyer = order.getBuyerId().equals(operatorId);
        boolean isSeller = order.getSellerId().equals(operatorId);
        if (!isBuyer && !isSeller) {
            throw BizException.forbidden("无权取消该订单");
        }
        LocalDateTime now = LocalDateTime.now();
        if ("PENDING_PAY".equals(order.getStatus())) {
            closeOrder(order, isBuyer ? "买家取消订单" : "卖家取消订单",
                    isBuyer ? "BUYER_CANCEL" : "SELLER_CANCEL");
            return order;
        }
        if ("MEET_PENDING".equals(order.getStatus()) || "WAIT_VERIFY".equals(order.getStatus())) {
            paymentService.refundOrderFee(order);
            boolean meetPassed = order.getMeetTime() != null && now.isAfter(order.getMeetTime());
            String closeType = isBuyer ? "PAID_CANCEL" : "SELLER_CANCEL";
            closeOrder(order,
                    isBuyer ? "买家取消订单，平台服务费原路退回" : "卖家取消交易，平台服务费原路退回", closeType);
            noticeService.push(isBuyer ? order.getSellerId() : order.getBuyerId(), "ORDER", "订单已取消",
                    "订单 " + orderNo + " 已取消，平台服务费原路退回。", "ORDER", order.getId());
            // 约定时间前 5 分钟内才取消：不管买家还是卖家，都算「临门一脚」失约，扣 1 分
            boolean nearMeet = order.getMeetTime() != null
                    && !now.isBefore(order.getMeetTime().minusMinutes(5))
                    && !now.isAfter(order.getMeetTime().plusMinutes(30));
            if (nearMeet) {
                addCredit(operatorId, -1, "CANCEL_NEAR_MEET", "约定时间前后 5 分钟内取消交易", "ORDER", order.getId());
            } else if (isSeller) {
                addCredit(order.getSellerId(), -3, "SELLER_CANCEL", "卖家取消已确认订单", "ORDER", order.getId());
            } else if (meetPassed) {
                addCredit(order.getBuyerId(), -3, "PAID_CANCEL", "约定时间已到仍取消交易", "ORDER", order.getId());
            }
            return order;
        }
        throw BizException.conflict("订单当前状态不可取消：" + order.getStatus());
    }

    // ------------------------------------------------------------------ 核销码

    /**
     * 核销码硬截止：约定交易时间 + 15 分钟。未约定时间时以生成时间 + 15 分钟为准。
     */
    private LocalDateTime codeDeadline(BizOrders order, LocalDateTime now) {
        int ttl = props.getVerifyCodeTtlMinutes();
        LocalDateTime ttlDeadline = now.plusMinutes(ttl);
        LocalDateTime meetDeadline = order.getMeetTime() == null ? null : order.getMeetTime().plusMinutes(ttl);
        if (meetDeadline == null) {
            return ttlDeadline;
        }
        return meetDeadline.isBefore(ttlDeadline) ? meetDeadline : ttlDeadline;
    }

    /** 生成一枚新核销码（卖家发起 / 过期换新），有效期取「15 分钟」与「约定时间 +15 分钟」的较小者。 */
    private void issueCode(BizOrders order) {
        LocalDateTime now = LocalDateTime.now();
        if (order.getMeetTime() != null && now.isAfter(order.getMeetTime().plusMinutes(props.getVerifyCodeTtlMinutes()))) {
            throw BizException.conflict("已超过约定交易时间 15 分钟，请先与买家重新约定时间");
        }
        order.setVerifyCode(String.format("%06d", RANDOM.nextInt(1_000_000)));
        order.setVerifyExpireAt(codeDeadline(order, now));
        ordersMapper.updateById(order);
    }

    /**
     * 买家出示核销码：6 位数字，15 分钟有效；过期后再次获取会换新码。
     * 但超过约定交易时间 15 分钟后不再换新，需由卖家重新生成。
     */
    @Transactional
    public Map<String, Object> verifyCode(String orderNo, Long userId) {
        BizOrders order = byNo(orderNo);
        if (!order.getBuyerId().equals(userId)) {
            throw BizException.forbidden("只有买家可以出示核销码");
        }
        if (!"WAIT_VERIFY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可出示核销码：" + order.getStatus());
        }
        LocalDateTime now = LocalDateTime.now();
        if (order.getMeetTime() != null && now.isAfter(order.getMeetTime().plusMinutes(props.getVerifyCodeTtlMinutes()))) {
            throw BizException.conflict("已超过约定交易时间 15 分钟，核销码已失效，请联系卖家重新生成");
        }
        boolean expired = order.getVerifyExpireAt() == null || order.getVerifyExpireAt().isBefore(now)
                || order.getVerifyCode() == null || order.getVerifyCode().length() != 6;
        if (expired) {
            issueCode(order);
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("code", order.getVerifyCode());
        map.put("status", order.getStatus());
        map.put("remainSeconds", Math.max(0, Duration.between(now, order.getVerifyExpireAt()).getSeconds()));
        map.put("expireAt", order.getVerifyExpireAt());
        map.put("ttlMinutes", props.getVerifyCodeTtlMinutes());
        map.put("meetTime", order.getMeetTime());
        return map;
    }

    /** 卖家（或商户）重新生成核销码：约定时间过后 15 分钟内仍可重发，重发后原码立即作废。 */
    @Transactional
    public Map<String, Object> regenerateVerifyCode(Long operatorId, String orderNo) {
        BizOrders order = byNo(orderNo);
        SysUser operator = userMapper.selectById(operatorId);
        boolean admin = operator != null && "ADMIN".equals(operator.getRole());
        if (!order.getSellerId().equals(operatorId) && !admin) {
            throw BizException.forbidden("只有卖家可以重新生成核销码");
        }
        if (!"WAIT_VERIFY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可生成核销码：" + order.getStatus());
        }
        issueCode(order);
        noticeService.push(order.getBuyerId(), "ORDER", "核销码已重新生成",
                "订单 " + orderNo + " 的核销码已由卖家重新生成，请重新出示（15 分钟内有效）。", "ORDER", order.getId());
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("code", order.getVerifyCode());
        map.put("expireAt", order.getVerifyExpireAt());
        map.put("remainSeconds", Math.max(0, Duration.between(LocalDateTime.now(), order.getVerifyExpireAt()).getSeconds()));
        return map;
    }

    /**
     * 卖家在待核销阶段发起货款收款：金额 = 订单成交价（平台不代收，只展示卖家收款账号/收款码），
     * 渠道优先用卖家绑定偏好，也允许这次临时改一种。
     */
    @Transactional
    public BizOrders collect(Long userId, String orderNo, String channel) {
        BizOrders order = byNo(orderNo);
        if (!order.getSellerId().equals(userId)) {
            throw BizException.forbidden("只有卖家可以发起收款");
        }
        if (!"WAIT_VERIFY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可发起收款：" + order.getStatus());
        }
        String ch = channel == null ? "" : channel.trim().toUpperCase();
        if (!ch.isEmpty() && !"WECHAT".equals(ch) && !"ALIPAY".equals(ch)) {
            throw BizException.badRequest("收款渠道只能是微信或支付宝");
        }
        if (order.getCollectStartedAt() == null) {
            order.setCollectStartedAt(LocalDateTime.now());
        }
        String target;
        if (!ch.isEmpty()) {
            target = ch;
        } else {
            // 未指定渠道时按卖家已绑定账户取默认值：双账户默认微信，只有一个账户就用那个
            SysUser seller = userMapper.selectById(order.getSellerId());
            boolean hasWechat = seller != null && seller.getPayWechatAccount() != null
                    && !seller.getPayWechatAccount().isBlank();
            boolean hasAlipay = seller != null && seller.getPayAlipayAccount() != null
                    && !seller.getPayAlipayAccount().isBlank();
            target = hasWechat ? "WECHAT" : hasAlipay ? "ALIPAY" : "WECHAT";
        }
        if (order.getCollectBuyerAt() != null && !target.equals(order.getCollectChannel())) {
            throw BizException.conflict("买家已确认付款，不能更换收款渠道");
        }
        order.setCollectChannel(target);
        ordersMapper.updateById(order);
        noticeService.push(order.getBuyerId(), "ORDER", "卖家已发起货款收款",
                "订单 " + orderNo + " 已发起收款（¥" + order.getAmount() + "），请按卖家收款码付款，付完点「我已付款」。",
                "ORDER", order.getId());
        return order;
    }

    /** 双方各自确认货款结清：买家点「我已付款」、卖家点「我已收到款」，都确认后才允许核销。 */
    @Transactional
    public BizOrders confirmCollect(Long userId, String orderNo) {
        BizOrders order = byNo(orderNo);
        boolean buyer = order.getBuyerId().equals(userId);
        boolean seller = order.getSellerId().equals(userId);
        if (!buyer && !seller) {
            throw BizException.forbidden("无权操作该订单");
        }
        if (!"WAIT_VERIFY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可确认收款：" + order.getStatus());
        }
        if (order.getCollectStartedAt() == null) {
            throw BizException.conflict("卖家尚未发起收款");
        }
        LocalDateTime now = LocalDateTime.now();
        if (buyer && order.getCollectBuyerAt() == null) {
            order.setCollectBuyerAt(now);
        } else if (seller && order.getCollectSellerAt() == null) {
            order.setCollectSellerAt(now);
        }
        ordersMapper.updateById(order);
        if (order.getCollectBuyerAt() != null && order.getCollectSellerAt() != null) {
            noticeService.push(order.getSellerId(), "ORDER", "货款已确认",
                    "订单 " + orderNo + " 买卖双方已确认货款结清，可以核销了。", "ORDER", order.getId());
            noticeService.push(order.getBuyerId(), "ORDER", "货款已确认",
                    "订单 " + orderNo + " 货款已双方确认，等待卖家核销。", "ORDER", order.getId());
        } else {
            noticeService.push(buyer ? order.getSellerId() : order.getBuyerId(), "ORDER",
                    buyer ? "买家已确认付款" : "卖家已确认收款",
                    "订单 " + orderNo + " 的" + (buyer ? "买家已确认付款" : "卖家已确认收款") + "，请你也确认。",
                    "ORDER", order.getId());
        }
        return order;
    }

    /** 卖家线下核销：核对 6 位码与有效期并记录签到照片。核销只代表「书已当面交付」，订单进入待双方确认。 */
    @Transactional
    public BizOrders verify(Long operatorId, String orderNo, String code, String signPhotoUrl) {
        BizOrders order = byNo(orderNo);
        SysUser operator = userMapper.selectById(operatorId);
        if (operator == null) {
            throw BizException.notFound("操作人不存在");
        }
        boolean admin = "ADMIN".equals(operator.getRole());
        if (!order.getSellerId().equals(operatorId) && !admin) {
            throw BizException.forbidden("只能由卖家核销");
        }
        if (!"WAIT_VERIFY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可核销：" + order.getStatus());
        }
        if (order.getCollectBuyerAt() == null || order.getCollectSellerAt() == null) {
            throw BizException.conflict("买卖双方确认货款已结清后才能核销");
        }
        if (order.getVerifyCode() == null || order.getVerifyCode().isBlank()) {
            throw BizException.conflict("买家尚未生成核销码");
        }
        if (order.getMeetTime() != null
                && LocalDateTime.now().isAfter(order.getMeetTime().plusMinutes(props.getVerifyCodeTtlMinutes()))) {
            throw BizException.conflict("已超过约定交易时间 15 分钟，核销码失效，请让卖家重新生成");
        }
        if (order.getVerifyExpireAt() == null || order.getVerifyExpireAt().isBefore(LocalDateTime.now())) {
            throw BizException.conflict("核销码已过期，请让卖家重新生成");
        }
        if (code == null || !code.trim().equals(order.getVerifyCode())) {
            throw BizException.conflict("核销码不正确");
        }
        LocalDateTime now = LocalDateTime.now();
        order.setCommission(settlementFee(order));
        // 核销后停在「待双方确认」：货款由双方线下自行扫码结清，平台不参与也不记录
        order.setStatus("WAIT_CONFIRM");
        order.setVerifiedAt(now);
        order.setSignAt(now);
        order.setSignPhotoUrl(signPhotoUrl == null ? "" : signPhotoUrl);
        order.setVerifyCode("");
        order.setAutoCompleteAt(now.plusHours(24));
        ordersMapper.updateById(order);

        BizPickupVerify pv = new BizPickupVerify();
        pv.setOrderId(order.getId());
        pv.setOrderNo(order.getOrderNo());
        pv.setPointId(order.getPointId() == null ? 0L : order.getPointId());
        pv.setOperatorId(operatorId);
        pv.setCode("");
        pv.setMethod("SELLER_SIGN");
        verifyMapper.insert(pv);

        noticeService.push(order.getBuyerId(), "ORDER", "卖家已核销，请确认收书",
                "订单 " + orderNo + " 已当面核销。货款请与卖家当面结清，确认无误后点「确认完成」；双方都确认或 24 小时后系统自动完成。",
                "ORDER", order.getId());
        return order;
    }

    /** 买家到场签到：拍照 + 定位，定位与约定自提点/学校超过 2 公里视为不在现场。 */
    @Transactional
    public BizOrders buyerSign(Long userId, String orderNo, String photoUrl, BigDecimal lat, BigDecimal lng) {
        BizOrders order = byNo(orderNo);
        if (!order.getBuyerId().equals(userId)) {
            throw BizException.forbidden("只有买家可以签到");
        }
        if (!"WAIT_VERIFY".equals(order.getStatus()) && !"WAIT_CONFIRM".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可签到：" + order.getStatus());
        }
        if (photoUrl == null || photoUrl.isBlank()) {
            throw BizException.badRequest("请拍摄签到照片");
        }
        if (lat == null || lng == null) {
            throw BizException.badRequest("签到需要授权定位，请打开定位后重试");
        }
        Integer distance = distanceToMeetPoint(order, lat, lng);
        if (distance != null && distance > 2000) {
            throw BizException.badRequest("位置校验未通过：你距离约定地点约 " + distance + " 米，请到约定地点再签到");
        }
        order.setBuyerSignPhoto(photoUrl.trim());
        order.setBuyerSignAt(LocalDateTime.now());
        order.setSignDistanceM(distance);
        ordersMapper.updateById(order);
        return order;
    }

    /**
     * 双方确认完成：买家、卖家各点一次；两边都点了（或 24 小时到点由定时任务触发）才算完成。
     */
    @Transactional
    public BizOrders confirmComplete(Long userId, String orderNo) {
        BizOrders order = byNo(orderNo);
        boolean buyer = order.getBuyerId().equals(userId);
        boolean seller = order.getSellerId().equals(userId);
        if (!buyer && !seller) {
            throw BizException.forbidden("无权确认该订单");
        }
        if (!"WAIT_CONFIRM".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可确认完成：" + order.getStatus());
        }
        LocalDateTime now = LocalDateTime.now();
        if (buyer) {
            order.setBuyerDoneAt(now);
        } else {
            order.setSellerDoneAt(now);
        }
        ordersMapper.updateById(order);
        if (order.getBuyerDoneAt() != null && order.getSellerDoneAt() != null) {
            finishOrder(order, "双方确认完成交易");
        } else {
            noticeService.push(buyer ? order.getSellerId() : order.getBuyerId(), "ORDER", "对方已确认完成",
                    "订单 " + orderNo + " 的" + (buyer ? "买家" : "卖家") + "已确认完成，请你也确认；24 小时后系统会自动完成。",
                    "ORDER", order.getId());
        }
        return order;
    }

    /** 交易真正完成：商品售出、写结算、双方 +5 信用、推广提成与分销结算。 */
    private void finishOrder(BizOrders order, String reason) {
        LocalDateTime now = LocalDateTime.now();
        BigDecimal fee = settlementFee(order);
        order.setStatus("COMPLETED");
        order.setCompletedAt(now);
        order.setCommission(fee);
        ordersMapper.updateById(order);

        listingMapper.update(null, new LambdaUpdateWrapper<BizListing>()
                .eq(BizListing::getId, order.getListingId())
                .set(BizListing::getStatus, "SOLD"));

        BizSettlement settlement = new BizSettlement();
        settlement.setOrderId(order.getId());
        settlement.setOrderNo(order.getOrderNo());
        settlement.setSellerId(order.getSellerId());
        // 服务费已由卖家单独支付，结算金额 = 成交价（不再从货款里扣）
        settlement.setAmount(order.getAmount());
        settlement.setCommission(fee);
        settlement.setStatus("DONE");
        settlement.setSettleAt(now);
        settlementMapper.insert(settlement);

        addCredit(order.getBuyerId(), 5, "DEAL_DONE", "完成一次交易", "ORDER", order.getId());
        addCredit(order.getSellerId(), 5, "DEAL_DONE", "完成一次交易", "ORDER", order.getId());
        settlePromotion(order);
        referralService.settle(order);
        noticeService.push(order.getBuyerId(), "ORDER", "交易完成",
                "订单 " + order.getOrderNo() + " 已完成（" + reason + "），记得互相评价。", "ORDER", order.getId());
        noticeService.push(order.getSellerId(), "ORDER", "交易完成",
                "订单 " + order.getOrderNo() + " 已完成（" + reason + "），货款已当面结清。", "ORDER", order.getId());
    }

    /** 与约定自提点（没有则与学校）的直线距离，单位米；缺少坐标时返回 null（不做硬校验）。 */
    private Integer distanceToMeetPoint(BizOrders order, BigDecimal lat, BigDecimal lng) {
        BigDecimal refLat = null;
        BigDecimal refLng = null;
        if (order.getPointId() != null && order.getPointId() > 0) {
            BizPickupPoint point = pointMapper.selectById(order.getPointId());
            if (point != null) {
                refLat = point.getLatitude();
                refLng = point.getLongitude();
            }
        }
        if (refLat == null || refLng == null) {
            BizListing listing = listingMapper.selectById(order.getListingId());
            if (listing != null && listing.getSchoolId() != null) {
                SysSchool school = schoolMapper.selectById(listing.getSchoolId());
                if (school != null) {
                    refLat = school.getLatitude();
                    refLng = school.getLongitude();
                }
            }
        }
        if (refLat == null || refLng == null) {
            return null;
        }
        return (int) Math.round(haversine(lat.doubleValue(), lng.doubleValue(),
                refLat.doubleValue(), refLng.doubleValue()) * 1000);
    }

    private static double haversine(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0088;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /**
     * 平台服务费按 V1.2 需求阶梯计费（由卖方在确认订单时支付）：
     * 10 元以内 1 元、10-20 元 2 元、20-30 元 3 元、30 元以上按成交价的 10%。
     */
    private BigDecimal platformFee(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal fee;
        if (amount.compareTo(new BigDecimal("10")) <= 0) {
            fee = new BigDecimal("1");
        } else if (amount.compareTo(new BigDecimal("20")) <= 0) {
            fee = new BigDecimal("2");
        } else if (amount.compareTo(new BigDecimal("30")) <= 0) {
            fee = new BigDecimal("3");
        } else {
            fee = amount.multiply(new BigDecimal("0.10")).setScale(2, RoundingMode.HALF_UP);
        }
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    /** 核销时结算用的服务费：优先用下单时落库的金额，历史订单（记为 0）按当前费率补算。 */
    private BigDecimal settlementFee(BizOrders order) {
        BigDecimal recorded = order.getCommission();
        if (recorded != null && recorded.compareTo(BigDecimal.ZERO) > 0) {
            return recorded;
        }
        return platformFee(order.getAmount());
    }

    /** 下线买家完成交易后，按成交额给运营计提推广提成（同一订单只记一次）。 */
    private void settlePromotion(BizOrders order) {
        BizPromotion promo = promotionMapper.selectOne(new LambdaQueryWrapper<BizPromotion>()
                .eq(BizPromotion::getInviteeId, order.getBuyerId()).last("limit 1"));
        if (promo == null) {
            return;
        }
        BigDecimal rate = BigDecimal.valueOf(props.getPromoterRate()).setScale(4, RoundingMode.HALF_UP);
        BigDecimal amount = order.getAmount() == null ? BigDecimal.ZERO
                : order.getAmount().multiply(rate).setScale(2, RoundingMode.HALF_UP);
        BizCommission c = new BizCommission();
        c.setPromoterId(promo.getPromoterId());
        c.setOrderId(order.getId());
        c.setOrderNo(order.getOrderNo());
        c.setOrderAmount(order.getAmount());
        c.setRate(rate);
        c.setAmount(amount);
        c.setStatus("PENDING");
        try {
            commissionMapper.insert(c);
        } catch (DuplicateKeyException ignore) {
            log.debug("提成已存在 orderNo={}", order.getOrderNo());
        }
    }

    // ------------------------------------------------------------------ 约见

    /** 卖家/买家发起约见（TRADE 交易 / RETURN 退货）：地点 + 时间，对方确认生效。 */
    @Transactional
    public BizMeet proposeMeet(Long operatorId, String orderNo, String type, String place, LocalDateTime time) {
        BizOrders order = byNo(orderNo);
        boolean isSeller = order.getSellerId().equals(operatorId);
        boolean isBuyer = order.getBuyerId().equals(operatorId);
        if (!isSeller && !isBuyer) {
            throw BizException.forbidden("无权发起该订单的约见");
        }
        if (place == null || place.isBlank()) {
            throw BizException.badRequest("请填写见面地点");
        }
        if (time == null) {
            throw BizException.badRequest("请选择见面时间");
        }
        String t = (type == null || type.isBlank()) ? "TRADE" : type.toUpperCase();
        BizMeet meet = new BizMeet();
        meet.setOrderId(order.getId());
        meet.setMeetType(t);
        meet.setProposerId(operatorId);
        meet.setPlace(place.trim());
        meet.setMeetTime(time);
        meet.setRemark("");
        meet.setStatus("PROPOSED");
        meetMapper.insert(meet);
        Long target = isSeller ? order.getBuyerId() : order.getSellerId();
        noticeService.push(target, "MEET", "新的见面时间地点待确认",
                "订单 " + orderNo + " 约在 " + place + " / " + time + "，请确认。", "ORDER", order.getId());
        return meet;
    }

    @Transactional
    public BizMeet confirmMeet(Long operatorId, Long meetId, boolean agreed, String note) {
        BizMeet meet = meetMapper.selectById(meetId);
        if (meet == null) {
            throw BizException.notFound("约见记录不存在");
        }
        BizOrders order = ordersMapper.selectById(meet.getOrderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        boolean participant = order.getBuyerId().equals(operatorId) || order.getSellerId().equals(operatorId);
        if (!participant) {
            throw BizException.forbidden("无权确认该约见");
        }
        if (meet.getProposerId().equals(operatorId)) {
            throw BizException.conflict("发起方无需确认，请等待对方");
        }
        if (!"PROPOSED".equals(meet.getStatus())) {
            throw BizException.conflict("该约见已处理：" + meet.getStatus());
        }
        meet.setStatus(agreed ? "CONFIRMED" : "CANCELED");
        meet.setRemark(note == null ? "" : note);
        meet.setConfirmedAt(LocalDateTime.now());
        meetMapper.updateById(meet);
        if (agreed && "TRADE".equals(meet.getMeetType())) {
            order.setMeetPlace(meet.getPlace());
            order.setMeetTime(meet.getMeetTime());
            ordersMapper.updateById(order);
        }
        noticeService.push(meet.getProposerId(), "MEET", agreed ? "对方已确认见面" : "对方拒绝了约见",
                meet.getPlace() + " / " + meet.getMeetTime(), "ORDER", meet.getOrderId());
        return meet;
    }

    public List<BizMeet> meets(String orderNo, Long userId) {
        BizOrders order = detail(orderNo, userId);
        return meetMapper.selectList(new LambdaQueryWrapper<BizMeet>()
                .eq(BizMeet::getOrderId, order.getId())
                .orderByDesc(BizMeet::getId));
    }

    // ------------------------------------------------------------------ 退货/介入

    @Transactional
    public BizRefund applyRefund(Long buyerId, String orderNo, String reason, String photoUrl, String refundType,
                                 BigDecimal amount) {
        BizOrders order = byNo(orderNo);
        if (!order.getBuyerId().equals(buyerId)) {
            throw BizException.forbidden("只有买家可以申请退款");
        }
        if (!"COMPLETED".equals(order.getStatus())) {
            throw BizException.conflict("只有已完成的订单可以申请退款，当前：" + order.getStatus());
        }
        if (order.getCompletedAt() != null && order.getCompletedAt().plusDays(7).isBefore(LocalDateTime.now())) {
            throw BizException.conflict("已超过 7 天售后期限");
        }
        if (reason == null || reason.isBlank()) {
            throw BizException.badRequest("请填写退款原因");
        }
        if (reason.trim().length() > 200) {
            throw BizException.badRequest("退款原因最多 200 个字");
        }
        if (amount == null) {
            throw BizException.badRequest("请填写退款金额");
        }
        BigDecimal refundAmount = amount.setScale(2, java.math.RoundingMode.HALF_UP);
        if (refundAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.badRequest("退款金额必须大于 0");
        }
        BigDecimal orderAmount = order.getAmount() == null ? BigDecimal.ZERO : order.getAmount();
        if (refundAmount.compareTo(orderAmount) > 0) {
            throw BizException.badRequest("退款金额不能超过订单金额 ¥" + orderAmount.toPlainString());
        }
        // 售后只保留「仅退款」：不再提供退货/退货退款流程
        String type = "REFUND_ONLY";
        // 幂等/并发守卫：用条件更新把 COMPLETED 抢成 REFUNDING，影响行数为 0 说明已经被别的请求改过。
        // 否则两个并发请求都会通过上面的状态检查，各插一条退款单（审计发现的重复退款风险）。
        int claimed = ordersMapper.update(null, new LambdaUpdateWrapper<BizOrders>()
                .eq(BizOrders::getId, order.getId())
                .eq(BizOrders::getStatus, "COMPLETED")
                .set(BizOrders::getStatus, "REFUNDING")
                .set(BizOrders::getRefundReason, reason.trim()));
        if (claimed == 0) {
            throw BizException.conflict("该订单已在售后处理中，请勿重复提交");
        }
        BizRefund refund = new BizRefund();
        refund.setOrderId(order.getId());
        refund.setApplicantId(buyerId);
        refund.setRefundType(type);
        refund.setReason(reason.trim());
        refund.setEvidenceUrl(photoUrl == null ? "" : photoUrl);
        refund.setAmount(refundAmount);
        refund.setStatus("PENDING");
        refund.setPlatformVerdict("");
        refund.setPlatformRemark("");
        refund.setRejectReason("");
        refundMapper.insert(refund);

        order.setStatus("REFUNDING");
        order.setRefundReason(reason.trim());
        noticeService.push(order.getSellerId(), "REFUND", "买家申请退款",
                "订单 " + orderNo + " 买家申请退款 ¥" + refundAmount.toPlainString() + "，原因：" + reason.trim()
                        + "。请及时处理。", "ORDER", order.getId());
        return refund;
    }

    @Transactional
    public BizRefund agreeRefund(Long sellerId, Long refundId) {
        BizRefund refund = requireRefund(refundId);
        BizOrders order = ordersMapper.selectById(refund.getOrderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getSellerId().equals(sellerId)) {
            throw BizException.forbidden("只有卖家可以同意退款");
        }
        if (!"PENDING".equals(refund.getStatus())) {
            throw BizException.conflict("该退款申请已处理：" + refund.getStatus());
        }
        refund.setStatus("AGREED");
        refund.setDecidedBy(sellerId);
        refund.setDecidedAt(LocalDateTime.now());
        refundMapper.updateById(refund);
        // 售后只有「仅退款」：卖家同意即退款完成，不存在退货环节
        refund.setStatus("REFUNDED");
        refund.setRefundedAt(LocalDateTime.now());
        refundMapper.updateById(refund);
        BigDecimal refundAmount = refund.getAmount() == null ? order.getAmount() : refund.getAmount();
        markRefunded(order, "卖家已同意退款 ¥" + refundAmount.toPlainString()
                + "，请按约定线下返还给买家；平台不代收货款");
        return refund;
    }

    @Transactional
    public BizRefund rejectRefund(Long sellerId, Long refundId, String reason) {
        BizRefund refund = requireRefund(refundId);
        BizOrders order = ordersMapper.selectById(refund.getOrderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getSellerId().equals(sellerId)) {
            throw BizException.forbidden("只有卖家可以拒绝退款");
        }
        if (!"PENDING".equals(refund.getStatus())) {
            throw BizException.conflict("该退款申请已处理：" + refund.getStatus());
        }
        if (reason == null || reason.isBlank()) {
            throw BizException.badRequest("请填写拒绝退款的原因");
        }
        if (reason.trim().length() > 200) {
            throw BizException.badRequest("拒绝原因最多 200 个字");
        }
        refund.setStatus("REJECTED");
        refund.setDecidedBy(sellerId);
        refund.setDecidedAt(LocalDateTime.now());
        refund.setRejectReason(reason.trim());
        refundMapper.updateById(refund);
        order.setStatus("COMPLETED");
        ordersMapper.updateById(order);
        noticeService.push(order.getBuyerId(), "REFUND", "卖家拒绝了退款",
                "拒绝原因：" + reason.trim() + "。如不认可，可申请平台介入。", "ORDER", order.getId());
        return refund;
    }

    /** 买家确认退货完成（卖家已收货/线下退回）：钱款原路退回，商品回到在售。 */
    @Transactional
    public BizRefund finishRefund(Long operatorId, Long refundId) {
        BizRefund refund = requireRefund(refundId);
        BizOrders order = ordersMapper.selectById(refund.getOrderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!refund.getApplicantId().equals(operatorId) && !isAdmin(operatorId)) {
            throw BizException.forbidden("只有买家可以确认退货完成");
        }
        if (!"AGREED".equals(refund.getStatus())) {
            throw BizException.conflict("退货尚未被卖家同意");
        }
        refund.setStatus("ARBITRATED");
        refund.setPlatformVerdict("REFUNDED");
        refund.setRefundedAt(LocalDateTime.now());
        refundMapper.updateById(refund);
        markRefunded(order, "买家确认退货完成，钱款原路退回");
        return refund;
    }

    @Transactional
    public BizRefund requestArbitration(Long buyerId, Long refundId, String note) {
        BizRefund refund = requireRefund(refundId);
        BizOrders order = ordersMapper.selectById(refund.getOrderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!refund.getApplicantId().equals(buyerId)) {
            throw BizException.forbidden("只有买家可以申请介入");
        }
        if (!"PENDING".equals(refund.getStatus()) && !"REJECTED".equals(refund.getStatus())) {
            throw BizException.conflict("当前状态不可申请介入：" + refund.getStatus());
        }
        refund.setStatus("ARBITRATING");
        refund.setPlatformRemark(note == null ? "" : note);
        refundMapper.updateById(refund);
        order.setStatus("ARBITRATING");
        ordersMapper.updateById(order);
        noticeService.push(order.getSellerId(), "REFUND", "买家申请平台介入",
                "平台将介入判定，请保持沟通畅通。", "ORDER", order.getId());
        return refund;
    }

    /** 平台判定：买家胜 → 强制退款；卖家胜 → 交易维持完成。 */
    @Transactional
    public BizRefund arbitrate(Long adminId, Long refundId, boolean buyerWin, String note) {
        BizRefund refund = requireRefund(refundId);
        BizOrders order = ordersMapper.selectById(refund.getOrderId());
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!"ARBITRATING".equals(refund.getStatus())) {
            throw BizException.conflict("该退货不在仲裁中：" + refund.getStatus());
        }
        refund.setStatus("ARBITRATED");
        refund.setPlatformVerdict(buyerWin ? "SELLER_FAULT" : "PLATFORM_OK");
        refund.setPlatformRemark(note == null ? "" : note);
        refund.setDecidedBy(adminId);
        refund.setDecidedAt(LocalDateTime.now());
        refundMapper.updateById(refund);
        if (buyerWin) {
            addCredit(order.getSellerId(), -5, "ARBITRATION_SELLER_FAULT",
                    "平台判定卖家责任（商品与描述不符等）", "REFUND", refund.getId());
            markRefunded(order, "平台判定支持买家，强制退款");
        } else {
            addCredit(order.getBuyerId(), -5, "ARBITRATION_BUYER_FAULT",
                    "平台判定买家责任（人为损坏等）", "REFUND", refund.getId());
            order.setStatus("COMPLETED");
            ordersMapper.updateById(order);
            noticeService.push(order.getBuyerId(), "REFUND", "平台判定结果",
                    "平台判定货物无问题，交易维持完成。", "ORDER", order.getId());
        }
        return refund;
    }

    /** 爽约上报：约定时间过 30 分钟后可上报，被上报方 -5 信用分。 */
    @Transactional
    public Map<String, Object> reportNoShow(Long reporterId, String orderNo, String reason) {
        BizOrders order = byNo(orderNo);
        if (!order.getBuyerId().equals(reporterId) && !order.getSellerId().equals(reporterId)) {
            throw BizException.forbidden("只有交易双方可以上报爽约");
        }
        if ("COMPLETED".equals(order.getStatus()) || "CLOSED".equals(order.getStatus())) {
            throw BizException.conflict("订单已结束，无法上报爽约");
        }
        if (order.getMeetTime() == null) {
            throw BizException.conflict("尚未确认见面时间，无法上报爽约");
        }
        if (LocalDateTime.now().isBefore(order.getMeetTime().plusMinutes(30))) {
            throw BizException.conflict("约定时间过后 30 分钟才可上报");
        }
        Long target = order.getBuyerId().equals(reporterId) ? order.getSellerId() : order.getBuyerId();
        BizNoShow ns = new BizNoShow();
        ns.setOrderId(order.getId());
        ns.setReporterId(reporterId);
        ns.setTargetId(target);
        ns.setPhotoUrl("");
        ns.setDescription(reason == null ? "" : reason);
        ns.setCreditDelta(-5);
        ns.setStatus("VALID");
        noShowMapper.insert(ns);
        addCredit(target, -5, "NO_SHOW", "约定时间未到且未沟通", "ORDER", order.getId());
        noticeService.push(target, "ORDER", "爽约记录",
                "订单 " + orderNo + " 被上报爽约，已扣 5 信誉分。如有异议可联系平台。", "ORDER", order.getId());
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("recorded", true);
        map.put("targetUserId", target);
        map.put("creditDelta", -5);
        return map;
    }

    // ------------------------------------------------------------------ 查询/定时

    /** 售后相关状态（用于「售后」聚合筛选） */
    public static final List<String> AFTER_SALE_STATUS = List.of("REFUNDING", "REFUND_AGREED", "ARBITRATING", "REFUNDED");

    public PageResult<BizOrders> list(Long userId, String role, String status, long page, long size) {
        return list(userId, role, status, null, false, page, size);
    }

    /** 进行中的订单状态：除 COMPLETED / CLOSED / REFUNDED 终态外，全部计入「订单」角标。 */
    public static final List<String> ACTIVE_STATUS = List.of("PENDING_PAY", "MEET_PENDING", "WAIT_VERIFY",
            "WAIT_CONFIRM", "REFUNDING", "REFUND_AGREED", "ARBITRATING");

    /** 底部「订单」角标：我买到的 + 我卖出的进行中订单数（同一单只算一次）。 */
    public Map<String, Object> actionCount(Long userId) {
        Long buyer = ordersMapper.selectCount(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getBuyerId, userId)
                .in(BizOrders::getStatus, ACTIVE_STATUS));
        Long seller = ordersMapper.selectCount(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getSellerId, userId)
                .in(BizOrders::getStatus, ACTIVE_STATUS));
        Long total = ordersMapper.selectCount(new LambdaQueryWrapper<BizOrders>()
                .and(w -> w.eq(BizOrders::getBuyerId, userId).or().eq(BizOrders::getSellerId, userId))
                .in(BizOrders::getStatus, ACTIVE_STATUS));
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("buyer", buyer == null ? 0L : buyer);
        map.put("seller", seller == null ? 0L : seller);
        map.put("total", total == null ? 0L : total);
        return map;
    }

    /**
     * 订单分页查询。
     *
     * @param keyword  订单号模糊或教材名模糊（都按「包含」匹配）
     * @param afterSale 只看售后中的订单（REFUNDING / REFUND_AGREED / ARBITRATING / REFUNDED）
     */
    public PageResult<BizOrders> list(Long userId, String role, String status, String keyword,
                                      boolean afterSale, long page, long size) {
        long p = page <= 0 ? 1 : page;
        long s = size <= 0 ? 10 : Math.min(size, 50);
        LambdaQueryWrapper<BizOrders> qw = new LambdaQueryWrapper<>();
        if ("seller".equalsIgnoreCase(role)) {
            qw.eq(BizOrders::getSellerId, userId);
        } else {
            qw.eq(BizOrders::getBuyerId, userId);
        }
        if (status != null && !status.isBlank()) {
            qw.eq(BizOrders::getStatus, status.toUpperCase());
        } else if (afterSale) {
            qw.in(BizOrders::getStatus, AFTER_SALE_STATUS);
        }
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            List<Long> listingIds = listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                            .select(BizListing::getId)
                            .like(BizListing::getTitle, kw))
                    .stream().map(BizListing::getId).toList();
            qw.and(w -> {
                w.like(BizOrders::getOrderNo, kw);
                if (!listingIds.isEmpty()) {
                    w.or().in(BizOrders::getListingId, listingIds);
                }
            });
        }
        qw.orderByDesc(BizOrders::getId);
        Page<BizOrders> pg = ordersMapper.selectPage(new Page<>(p, s), qw);
        return new PageResult<>(pg.getRecords(), pg.getTotal(), p, s);
    }

    /** 订单的退货申请列表（买卖双方与管理员可看，按时间倒序） */
    public List<BizRefund> refunds(String orderNo, Long userId) {
        BizOrders order = byNo(orderNo);
        if (!order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId) && !isAdmin(userId)) {
            throw BizException.forbidden("无权查看该订单");
        }
        return refundMapper.selectList(new LambdaQueryWrapper<BizRefund>()
                .eq(BizRefund::getOrderId, order.getId())
                .orderByDesc(BizRefund::getId));
    }

    public BizOrders detail(String orderNo, Long userId) {
        BizOrders order = byNo(orderNo);
        if (!order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId) && !isAdmin(userId)) {
            throw BizException.forbidden("无权查看该订单");
        }
        // 卖家绑定的线下收款账号：买家据此选择付款渠道（都有时微信优先，买家可自由改用另一种）
        SysUser seller = userMapper.selectById(order.getSellerId());
        if (seller != null) {
            String wechat = seller.getPayWechatAccount() == null ? "" : seller.getPayWechatAccount();
            String alipay = seller.getPayAlipayAccount() == null ? "" : seller.getPayAlipayAccount();
            order.setSellerPayWechat(wechat);
            order.setSellerPayAlipay(alipay);
            order.setSellerPayPreferred(!wechat.isEmpty() ? "WECHAT" : (!alipay.isEmpty() ? "ALIPAY" : ""));
            order.setSellerPayWechatQr(seller.getPayWechatQr() == null ? "" : seller.getPayWechatQr());
            order.setSellerPayAlipayQr(seller.getPayAlipayQr() == null ? "" : seller.getPayAlipayQr());
        }
        return order;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    @Transactional
    public void closeExpiredOrders() {
        List<BizOrders> list = ordersMapper.selectList(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getStatus, "PENDING_PAY")
                .lt(BizOrders::getExpireAt, LocalDateTime.now()));
        for (BizOrders order : list) {
            try {
                closeOrder(order, "超时未确认自动取消", "TIMEOUT");
            } catch (Exception e) {
                log.warn("关闭订单失败 orderNo={} err={}", order.getOrderNo(), e.getMessage());
            }
        }
        if (!list.isEmpty()) {
            log.info("自动关闭超时订单 {} 笔", list.size());
        }
        // 核销后双方一直没点确认完成 → 24 小时到点自动完成，钱货两清不悬着
        List<BizOrders> stale = ordersMapper.selectList(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getStatus, "WAIT_CONFIRM")
                .isNotNull(BizOrders::getAutoCompleteAt)
                .lt(BizOrders::getAutoCompleteAt, LocalDateTime.now()));
        for (BizOrders order : stale) {
            try {
                finishOrder(order, "核销后 24 小时未确认，系统自动完成");
            } catch (Exception e) {
                log.warn("自动完成订单失败 orderNo={} err={}", order.getOrderNo(), e.getMessage());
            }
        }
        if (!stale.isEmpty()) {
            log.info("自动完成核销后超时订单 {} 笔", stale.size());
        }
    }

    // ------------------------------------------------------------------ 内部

    private BizRefund requireRefund(Long refundId) {
        BizRefund refund = refundMapper.selectById(refundId);
        if (refund == null) {
            throw BizException.notFound("退货申请不存在");
        }
        return refund;
    }

    private void markRefunded(BizOrders order, String note) {
        order.setStatus("REFUNDED");
        ordersMapper.updateById(order);
        // 退款成功要把平台服务费冲正：结算行改成 FAILED，看板按 DONE 汇总时自然不计入
        settlementMapper.update(null, new LambdaUpdateWrapper<BizSettlement>()
                .eq(BizSettlement::getOrderId, order.getId())
                .eq(BizSettlement::getStatus, "DONE")
                .set(BizSettlement::getStatus, "FAILED"));
        commissionMapper.update(null, new LambdaUpdateWrapper<BizCommission>()
                .eq(BizCommission::getOrderId, order.getId())
                .eq(BizCommission::getStatus, "PENDING")
                .set(BizCommission::getStatus, "CANCELLED"));
        referralService.cancel(order);
        listingMapper.update(null, new LambdaUpdateWrapper<BizListing>()
                .eq(BizListing::getId, order.getListingId())
                .set(BizListing::getStatus, "ON_SALE"));
        noticeService.push(order.getBuyerId(), "REFUND", "退款已完成",
                "订单 " + order.getOrderNo() + " " + note, "ORDER", order.getId());
        noticeService.push(order.getSellerId(), "REFUND", "退款已完成",
                "订单 " + order.getOrderNo() + " " + note, "ORDER", order.getId());
    }

    private void closeOrder(BizOrders order, String reason, String closeType) {
        order.setStatus("CLOSED");
        order.setCloseType(closeType == null ? "" : closeType);
        order.setClosedAt(LocalDateTime.now());
        order.setRemark(reason);
        ordersMapper.updateById(order);
        // 关单同时关掉微信预支付单，避免用户对着已取消的订单继续付款
        paymentService.closePrepay(order);
        releaseListing(order.getListingId());
        noticeService.push(order.getBuyerId(), "ORDER", "订单已关闭",
                "订单 " + order.getOrderNo() + "：" + reason, "ORDER", order.getId());
    }

    private void releaseListing(Long listingId) {
        if (listingId == null) {
            return;
        }
        listingMapper.update(null, new LambdaUpdateWrapper<BizListing>()
                .eq(BizListing::getId, listingId)
                .eq(BizListing::getStatus, "LOCKED")
                .set(BizListing::getStatus, "ON_SALE"));
    }

    private void addCredit(Long userId, int delta, String reason, String detail, String refType, Long refId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            return;
        }
        int score = Math.min(150, Math.max(0, (user.getCreditScore() == null ? 100 : user.getCreditScore()) + delta));
        user.setCreditScore(score);
        userMapper.updateById(user);

        BizCreditLog logRow = new BizCreditLog();
        logRow.setUserId(userId);
        logRow.setChangeVal(delta);
        logRow.setScoreAfter(score);
        logRow.setReason(reason);
        logRow.setRefType(refType);
        logRow.setRefId(refId);
        creditLogMapper.insert(logRow);
        log.debug("credit {} {} -> {} ({})", userId, delta, score, detail);
    }

    private boolean isAdmin(Long userId) {
        SysUser user = userId == null ? null : userMapper.selectById(userId);
        return user != null && "ADMIN".equals(user.getRole());
    }
}
