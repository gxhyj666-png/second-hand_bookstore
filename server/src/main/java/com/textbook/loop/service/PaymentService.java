package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizListingBoost;
import com.textbook.loop.domain.BizMerchantMembership;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.domain.BizWantDemand;
import com.textbook.loop.mapper.BizListingBoostMapper;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizMerchantMembershipMapper;
import com.textbook.loop.mapper.BizOrdersMapper;
import com.textbook.loop.mapper.BizPaymentMapper;
import com.textbook.loop.mapper.BizWantDemandMapper;
import com.textbook.loop.pay.AlipayGateway;
import com.textbook.loop.pay.QrCodeUtil;
import com.textbook.loop.pay.WechatPayGateway;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.refund.model.Refund;
import com.wechat.pay.java.service.refund.model.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * 支付流水：订单平台服务费由卖方在「确认订单」时支付，取消订单时原路退回。
 *
 * <p>通道：mock 立即成功；wechat 走 Natvie 扫码预下单，订单停在待支付，
 * 由回调或主动查单把流水改成 PAID 后再推进订单状态。这样不会出现"没付钱也确认"。</p>
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Random RANDOM = new Random();
    private static final List<String> CHANNELS = List.of("MOCK", "WECHAT", "ALIPAY");
    /** 求购发布费二维码的有效窗口（分钟） */
    private static final int WANT_PREPAY_MINUTES = 20;
    /** 会员/加急等场景预支付单复用窗口（分钟） */
    private static final int SCENE_PREPAY_MINUTES = 20;

    private final BizPaymentMapper paymentMapper;
    private final BizOrdersMapper ordersMapper;
    private final BizWantDemandMapper wantDemandMapper;
    private final BizMerchantMembershipMapper membershipMapper;
    private final BizListingMapper listingMapper;
    private final BizListingBoostMapper boostMapper;
    private final NoticeService noticeService;
    private final WechatPayGateway wechatPay;
    private final AlipayGateway alipay;
    private final AppProps props;

    /** 查单节流：payNo → 上次查询毫秒时间戳 */
    private final java.util.concurrent.ConcurrentHashMap<String, Long> lastSyncAt =
            new java.util.concurrent.ConcurrentHashMap<>();

    public PaymentService(BizPaymentMapper paymentMapper, BizOrdersMapper ordersMapper,
                          BizWantDemandMapper wantDemandMapper,
                          BizMerchantMembershipMapper membershipMapper,
                          BizListingMapper listingMapper, BizListingBoostMapper boostMapper,
                          NoticeService noticeService, WechatPayGateway wechatPay,
                          AlipayGateway alipay, AppProps props) {
        this.paymentMapper = paymentMapper;
        this.ordersMapper = ordersMapper;
        this.wantDemandMapper = wantDemandMapper;
        this.membershipMapper = membershipMapper;
        this.listingMapper = listingMapper;
        this.boostMapper = boostMapper;
        this.noticeService = noticeService;
        this.wechatPay = wechatPay;
        this.alipay = alipay;
        this.props = props;
    }

    // ------------------------------------------------------------------ 订单服务费

    /** 兼容老调用：PC 端微信扫码。 */
    public BizPayment chargeOrderFee(BizOrders order, Long payerId, String channel) {
        return chargeOrderFee(order, payerId, channel, "PC", null);
    }

    /**
     * 卖家确认订单时支付平台服务费：mock 立即成功；PC 端只出微信二维码；
     * 移动网页/App 走微信 H5 或支付宝手机网站支付，返回可跳转的收银台链接。
     */
    @Transactional
    public BizPayment chargeOrderFee(BizOrders order, Long payerId, String channel, String client, String clientIp) {
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getSellerId().equals(payerId)) {
            throw BizException.forbidden("平台服务费由卖家支付");
        }
        if (!"PENDING_PAY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可支付服务费：" + order.getStatus());
        }
        BigDecimal fee = order.getCommission() == null ? BigDecimal.ZERO : order.getCommission();
        if (fee.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.conflict("该订单无需支付平台服务费");
        }
        String ch = normalizeOrderChannel(channel);
        requireAvailable(ch);
        String mode = resolveMode(ch, client);
        String subject = "同窗书平台服务费-" + order.getOrderNo();

        // 微信/支付宝通道重复点击确认时复用未过期的预支付单，避免重复下单
        if ("WECHAT".equals(ch) || "ALIPAY".equals(ch)) {
            BizPayment reusable = findReusablePrepay(order.getOrderNo());
            if (reusable != null) {
                order.setFeeStatus("PAYING");
                order.setPayChannel(ch);
                return reusable;
            }
        }

        LocalDateTime now = LocalDateTime.now();
        BizPayment p = new BizPayment();
        p.setPayNo(nextPayNo("PAY"));
        p.setOrderId(order.getId());
        p.setOrderNo(order.getOrderNo());
        p.setUserId(payerId);
        p.setScene("ORDER_FEE");
        p.setChannel(ch);
        p.setAmount(fee);
        p.setStatus("CREATED");
        p.setTradeNo("");
        p.setPayUrl("");
        paymentMapper.insert(p);

        if ("MOCK".equals(ch)) {
            p.setStatus("PAID");
            p.setTradeNo("MOCK-" + p.getPayNo());
            p.setPaidAt(now);
            paymentMapper.updateById(p);
            order.setFeeStatus("PAID");
            order.setFeePaidAt(now);
            order.setPayChannel(ch);
            order.setTradeNo(p.getTradeNo());
            order.setPaidAt(now);
            return p;
        }

        // 真实通道：预下单拿 code_url，订单保持 PENDING_PAY 等回调
        long fen = toFen(fee);
        if (!WechatPayGateway.amountInRange(fen)) {
            throw BizException.conflict("服务费金额异常，无法发起支付：" + fee);
        }
        try {
            String payUrl = createPrepay(p.getPayNo(), mode, subject, fee, fen, clientIp);
            p.setPayUrl(payUrl);
            paymentMapper.updateById(p);
        } catch (WechatPayGateway.WechatPayException e) {
            p.setStatus("FAILED");
            paymentMapper.updateById(p);
            throw BizException.conflict("微信支付下单失败：" + brief(e.getMessage()));
        } catch (AlipayGateway.AlipayException e) {
            p.setStatus("FAILED");
            paymentMapper.updateById(p);
            throw BizException.conflict("支付宝下单失败：" + brief(e.getMessage()));
        }
        order.setFeeStatus("PAYING");
        order.setPayChannel(ch);
        return p;
    }

    /**
     * 把流水标记为已支付，并在订单仍待确认时推进到「待见面」。
     * 用条件更新保证回调与主动查单并发时只生效一次。
     */
    @Transactional
    public BizPayment markPaid(String payNo, String tradeNo, LocalDateTime paidAt) {
        BizPayment p = byNo(payNo);
        if (p == null) {
            throw BizException.notFound("支付单不存在：" + payNo);
        }
        if ("PAID".equals(p.getStatus())) {
            return p;
        }
        LocalDateTime payTime = paidAt == null ? LocalDateTime.now() : paidAt;
        int rows = paymentMapper.update(null, new LambdaUpdateWrapper<BizPayment>()
                .eq(BizPayment::getId, p.getId())
                .eq(BizPayment::getStatus, "CREATED")
                .set(BizPayment::getStatus, "PAID")
                .set(BizPayment::getTradeNo, tradeNo == null ? "" : tradeNo)
                .set(BizPayment::getPaidAt, payTime));
        if (rows == 0) {
            return byNo(payNo);
        }
        BizPayment paid = byNo(payNo);
        if ("WANT".equals(paid.getScene())) {
            settleWantPayment(paid, payTime);
            return paid;
        }
        if ("MEMBERSHIP".equals(paid.getScene())) {
            settleMembershipPayment(paid, payTime);
            return paid;
        }
        if ("BOOST".equals(paid.getScene())) {
            settleBoostPayment(paid, payTime);
            return paid;
        }
        if (!"ORDER_FEE".equals(paid.getScene()) || paid.getOrderId() == null || paid.getOrderId() <= 0) {
            return paid;
        }
        BizOrders order = ordersMapper.selectById(paid.getOrderId());
        if (order == null) {
            return paid;
        }
        if ("PENDING_PAY".equals(order.getStatus())) {
            int moved = ordersMapper.update(null, new LambdaUpdateWrapper<BizOrders>()
                    .eq(BizOrders::getId, order.getId())
                    .eq(BizOrders::getStatus, "PENDING_PAY")
                    .set(BizOrders::getFeeStatus, "PAID")
                    .set(BizOrders::getFeePaidAt, payTime)
                    .set(BizOrders::getPaidAt, payTime)
                    .set(BizOrders::getPayChannel, paid.getChannel())
                    .set(BizOrders::getTradeNo, paid.getTradeNo())
                    .set(BizOrders::getStatus, "MEET_PENDING"));
            if (moved == 1) {
                noticeService.push(order.getBuyerId(), "ORDER", "卖家已确认订单",
                        "订单 " + order.getOrderNo() + " 已确认，平台服务费已支付。请与卖家确认见面地点与时间。",
                        "ORDER", order.getId());
            }
        } else if ("CLOSED".equals(order.getStatus())) {
            // 关单后才到账（用户扫码晚于关单）：立即原路退回，避免平台白收钱
            log.warn("订单已关闭但收到支付，触发自动退款 orderNo={} payNo={}", order.getOrderNo(), payNo);
            safeRefundLatePayment(paid, order);
        }
        return paid;
    }

    /** 处理微信支付结果通知：校验商户与金额后落账。 */
    @Transactional
    public BizPayment handleWechatNotify(Transaction tx) {
        if (tx == null) {
            throw new WechatPayGateway.WechatPayException("通知报文为空");
        }
        if (!Objects.equals(props.getWechatAppId(), tx.getAppid())
                || !Objects.equals(props.getWechatMchId(), tx.getMchid())) {
            throw new WechatPayGateway.WechatPayException("回调商户信息不匹配");
        }
        BizPayment p = byNo(tx.getOutTradeNo());
        if (p == null) {
            throw BizException.notFound("支付单不存在：" + tx.getOutTradeNo());
        }
        long expect = toFen(p.getAmount());
        int actual = tx.getAmount() == null || tx.getAmount().getTotal() == null ? -1 : tx.getAmount().getTotal();
        if (actual != (int) expect) {
            throw new WechatPayGateway.WechatPayException(
                    "回调金额不一致，应付 " + expect + " 分，实付 " + actual + " 分");
        }
        if (!WechatPayGateway.isSuccess(tx)) {
            log.info("微信通知非成功状态 payNo={} state={}", tx.getOutTradeNo(), tx.getTradeState());
            return p;
        }
        return markPaid(p.getPayNo(), tx.getTransactionId(), parseWechatTime(tx.getSuccessTime()));
    }

    /** 主动查单并同步（回调丢失时的兜底，前端轮询也走这里）。 */
    public BizPayment queryAndSync(String payNo) {
        BizPayment p = byNo(payNo);
        if (p == null) {
            throw BizException.notFound("支付单不存在：" + payNo);
        }
        if (!"CREATED".equals(p.getStatus())) {
            return p;
        }
        if ("ALIPAY".equals(p.getChannel())) {
            return syncAlipay(p);
        }
        if (!"WECHAT".equals(p.getChannel())) {
            return p;
        }
        // 轮询节流：同一笔 3 秒内不重复打微信查单接口，避免触发频率限制
        long nowMs = System.currentTimeMillis();
        Long last = lastSyncAt.get(payNo);
        if (last != null && nowMs - last < 3000) {
            return p;
        }
        lastSyncAt.put(payNo, nowMs);
        try {
            Transaction tx = wechatPay.query(payNo);
            if (tx == null) {
                return p;
            }
            if (WechatPayGateway.isSuccess(tx)) {
                return markPaid(payNo, tx.getTransactionId(), parseWechatTime(tx.getSuccessTime()));
            }
            Transaction.TradeStateEnum state = tx.getTradeState();
            if (state == Transaction.TradeStateEnum.CLOSED
                    || state == Transaction.TradeStateEnum.REVOKED
                    || state == Transaction.TradeStateEnum.PAYERROR) {
                paymentMapper.update(null, new LambdaUpdateWrapper<BizPayment>()
                        .eq(BizPayment::getId, p.getId())
                        .eq(BizPayment::getStatus, "CREATED")
                        .set(BizPayment::getStatus, "FAILED"));
                return byNo(payNo);
            }
        } catch (WechatPayGateway.WechatPayException e) {
            log.warn("查单失败 payNo={}：{}", payNo, e.getMessage());
        }
        return byNo(payNo);
    }

    /** 支付宝查单：NOT_EXIST 视为未支付，TRADE_CLOSED 置失败，成功则落账。 */
    private BizPayment syncAlipay(BizPayment p) {
        long nowMs = System.currentTimeMillis();
        Long last = lastSyncAt.get(p.getPayNo());
        if (last != null && nowMs - last < 3000) {
            return p;
        }
        lastSyncAt.put(p.getPayNo(), nowMs);
        try {
            AlipayGateway.Trade trade = alipay.query(p.getPayNo());
            if (trade.success()) {
                return markPaid(p.getPayNo(), trade.tradeNo(), LocalDateTime.now());
            }
            if ("TRADE_CLOSED".equals(trade.tradeStatus())) {
                paymentMapper.update(null, new LambdaUpdateWrapper<BizPayment>()
                        .eq(BizPayment::getId, p.getId())
                        .eq(BizPayment::getStatus, "CREATED")
                        .set(BizPayment::getStatus, "FAILED"));
                return byNo(p.getPayNo());
            }
        } catch (AlipayGateway.AlipayException e) {
            log.warn("支付宝查单失败 payNo={}：{}", p.getPayNo(), e.getMessage());
        }
        return byNo(p.getPayNo());
    }

    /** 关闭未支付的微信预支付单（订单超时/取消时），并把手里的流水置为失败。 */
    public void closePrepay(BizOrders order) {
        if (order == null) {
            return;
        }
        List<BizPayment> created = paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getOrderNo, order.getOrderNo())
                .eq(BizPayment::getScene, "ORDER_FEE")
                .eq(BizPayment::getStatus, "CREATED"));
        for (BizPayment p : created) {
            int rows = paymentMapper.update(null, new LambdaUpdateWrapper<BizPayment>()
                    .eq(BizPayment::getId, p.getId())
                    .eq(BizPayment::getStatus, "CREATED")
                    .set(BizPayment::getStatus, "FAILED"));
            if (rows == 1) {
                if ("WECHAT".equals(p.getChannel())) {
                    wechatPay.closeQuietly(p.getPayNo());
                } else if ("ALIPAY".equals(p.getChannel())) {
                    alipay.closeQuietly(p.getPayNo());
                }
            }
        }
    }

    /** 取消已支付服务费的订单：原流水置 REFUNDED，微信通道真实申请退款。 */
    @Transactional
    public BizPayment refundOrderFee(BizOrders order) {
        if (order == null || !"PAID".equals(order.getFeeStatus())) {
            return null;
        }
        List<BizPayment> paid = paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getOrderNo, order.getOrderNo())
                .eq(BizPayment::getScene, "ORDER_FEE")
                .eq(BizPayment::getStatus, "PAID"));
        LocalDateTime now = LocalDateTime.now();
        BigDecimal total = BigDecimal.ZERO;
        String channel = "MOCK";
        int failed = 0;
        for (BizPayment p : paid) {
            channel = p.getChannel() == null ? "MOCK" : p.getChannel();
            boolean refunded;
            String refundTradeNo;
            if ("WECHAT".equals(p.getChannel())) {
                try {
                    String refundNo = nextPayNo("RF");
                    Refund refund = wechatPay.refund(p.getPayNo(), refundNo,
                            toFen(p.getAmount()), toFen(p.getAmount()), "订单取消，退回平台服务费");
                    refundTradeNo = refund == null ? refundNo : String.valueOf(refund.getRefundId());
                    refunded = refund != null
                            && (refund.getStatus() == Status.SUCCESS || refund.getStatus() == Status.PROCESSING);
                    if (!refunded) {
                        log.error("微信退款未受理 payNo={} status={}", p.getPayNo(),
                                refund == null ? "null" : refund.getStatus());
                    }
                } catch (Exception e) {
                    refunded = false;
                    refundTradeNo = "";
                    log.error("微信退款失败 payNo={}：{}", p.getPayNo(), e.getMessage());
                }
            } else if ("ALIPAY".equals(p.getChannel())) {
                try {
                    String refundNo = nextPayNo("RF");
                    refunded = alipay.refund(p.getPayNo(), refundNo, p.getAmount(), "订单取消，退回平台服务费");
                    refundTradeNo = refundNo;
                    if (!refunded) {
                        log.error("支付宝退款未受理 payNo={}", p.getPayNo());
                    }
                } catch (Exception e) {
                    refunded = false;
                    refundTradeNo = "";
                    log.error("支付宝退款失败 payNo={}：{}", p.getPayNo(), e.getMessage());
                }
            } else {
                refunded = true;
                refundTradeNo = "MOCK-REFUND-" + p.getPayNo();
            }
            if (!refunded) {
                failed++;
                continue;
            }
            p.setStatus("REFUNDED");
            p.setRefundedAt(now);
            paymentMapper.updateById(p);
            total = total.add(p.getAmount() == null ? BigDecimal.ZERO : p.getAmount());

            BizPayment refundRow = new BizPayment();
            refundRow.setPayNo(nextPayNo("REF"));
            refundRow.setOrderId(order.getId());
            refundRow.setOrderNo(order.getOrderNo());
            refundRow.setUserId(order.getSellerId());
            refundRow.setScene("REFUND");
            refundRow.setChannel(channel);
            refundRow.setAmount(p.getAmount());
            refundRow.setStatus("REFUNDED");
            refundRow.setTradeNo(refundTradeNo);
            refundRow.setPayUrl("");
            refundRow.setPaidAt(now);
            refundRow.setRefundedAt(now);
            paymentMapper.insert(refundRow);
        }
        if (failed > 0) {
            order.setFeeStatus("PAID");
            log.error("订单 {} 有 {} 笔服务费退款失败，需在后台人工处理", order.getOrderNo(), failed);
            noticeService.push(order.getSellerId(), "REFUND", "服务费退款处理中",
                    "订单 " + order.getOrderNo() + " 已取消，服务费退款暂未成功，平台将人工处理。", "ORDER", order.getId());
            return null;
        }
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            order.setFeeStatus("REFUNDED");
            return null;
        }
        order.setFeeStatus("REFUNDED");
        order.setRefundReason("服务费原路退回");
        return paymentMapper.selectOne(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getOrderNo, order.getOrderNo())
                .eq(BizPayment::getScene, "REFUND")
                .orderByDesc(BizPayment::getId)
                .last("limit 1"));
    }

    // ------------------------------------------------------------------ 其他收费场景

    /** 兼容老调用：PC 端，默认包年。 */
    public BizPayment chargeMembership(Long userId, Long merchantId, BigDecimal amount, String channel) {
        return chargeMembership(userId, merchantId, amount, channel, "PC", null, "YEAR");
    }

    /**
     * 商户会员购买：独立流水场景 MEMBERSHIP（orderId=merchantId，orderNo=套餐代码 MONTH/YEAR）。
     * mock 立即成功；微信/支付宝走预下单，到账后由 {@link #settleMembershipPayment} 写会员记录。
     */
    @Transactional
    public BizPayment chargeMembership(Long userId, Long merchantId, BigDecimal amount, String channel,
                                       String client, String clientIp, String plan) {
        String p = plan == null || plan.isBlank() ? "YEAR" : plan.trim().toUpperCase(Locale.ROOT);
        return chargeScene(userId, "MEMBERSHIP", amount, channel, client, clientIp,
                "同窗书商户会员-" + ("MONTH".equals(p) ? "包月" : "包年"), merchantId, p);
    }

    /** 兼容老调用：PC 端，无关联单。 */
    public BizPayment chargeScene(Long userId, String scene, BigDecimal amount, String channel) {
        return chargeScene(userId, scene, amount, channel, "PC", null, null, 0L, "");
    }

    /**
     * 独立收费场景（会员 / 商品加急等）：mock 立即成功；微信/支付宝预下单后返回待支付流水，
     * 支付成功由 markPaid 按 scene 分发结算（见 settleMembershipPayment / settleBoostPayment）。
     *
     * @param refId     场景关联主键（会员=merchantId，加急=listingId）
     * @param refCode   场景附加代码（会员=套餐 MONTH/YEAR，加急=天数）
     * @param subject   支付主题（支付宝/微信账单展示用）
     */
    @Transactional
    public BizPayment chargeScene(Long userId, String scene, BigDecimal amount, String channel,
                                  String client, String clientIp, String subject, Long refId, String refCode) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.conflict("支付金额异常：" + amount);
        }
        String ch = normalizeOrderChannel(channel);
        requireAvailable(ch);
        String mode = resolveMode(ch, client);
        String realSubject = isBlank(subject) ? ("同窗书-" + scene) : subject;
        long ref = refId == null ? 0L : refId;
        String code = refCode == null ? "" : refCode.trim();

        // 微信/支付宝通道重复点击时复用未过期的预支付单，避免重复下单
        if ("WECHAT".equals(ch) || "ALIPAY".equals(ch)) {
            BizPayment reusable = findReusableScenePrepay(userId, scene, ref, code, ch, amount);
            if (reusable != null) {
                return reusable;
            }
        }

        LocalDateTime now = LocalDateTime.now();
        BizPayment p = new BizPayment();
        p.setPayNo(nextPayNo("PAY"));
        p.setOrderId(ref);
        p.setOrderNo(code);
        p.setUserId(userId);
        p.setScene(scene);
        p.setChannel(ch);
        p.setAmount(amount);
        p.setStatus("CREATED");
        p.setTradeNo("");
        p.setPayUrl("");
        paymentMapper.insert(p);
        if ("MOCK".equals(ch)) {
            p.setStatus("PAID");
            p.setTradeNo("MOCK-" + p.getPayNo());
            p.setPaidAt(now);
            paymentMapper.updateById(p);
            return p;
        }

        long fen = toFen(amount);
        if (!WechatPayGateway.amountInRange(fen)) {
            throw BizException.conflict("支付金额异常，无法发起支付：" + amount);
        }
        try {
            String payUrl = createPrepay(p.getPayNo(), mode, realSubject, amount, fen, clientIp);
            p.setPayUrl(payUrl);
            paymentMapper.updateById(p);
        } catch (WechatPayGateway.WechatPayException e) {
            p.setStatus("FAILED");
            paymentMapper.updateById(p);
            throw BizException.conflict("微信支付下单失败：" + brief(e.getMessage()));
        } catch (AlipayGateway.AlipayException e) {
            p.setStatus("FAILED");
            paymentMapper.updateById(p);
            throw BizException.conflict("支付宝下单失败：" + brief(e.getMessage()));
        }
        return p;
    }

    /** 兼容老调用：PC 端微信扫码。 */
    public BizPayment chargeWant(Long userId, Long demandId, BigDecimal fee, String channel) {
        return chargeWant(userId, demandId, fee, channel, "PC", null);
    }

    /** 求购发布费：支付成功（或回调到账）后由 {@link #settleWantPayment} 把需求转 OPEN。 */
    @Transactional
    public BizPayment chargeWant(Long userId, Long demandId, BigDecimal fee, String channel, String client, String clientIp) {
        if (fee == null || fee.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.conflict("求购发布服务费金额异常：" + fee);
        }
        String ch = normalizeOrderChannel(channel);
        requireAvailable(ch);
        String mode = resolveMode(ch, client);
        String subject = "同窗书求购发布费-D" + demandId;

        // 微信/支付宝通道重复点击时复用未过期的预支付单，避免一次发布生成多张二维码
        if ("WECHAT".equals(ch) || "ALIPAY".equals(ch)) {
            BizPayment reusable = findReusableWantPrepay(demandId);
            if (reusable != null) {
                return reusable;
            }
        }

        LocalDateTime now = LocalDateTime.now();
        BizPayment p = new BizPayment();
        p.setPayNo(nextPayNo("PAY"));
        p.setOrderId(demandId);
        p.setOrderNo("");
        p.setUserId(userId);
        p.setScene("WANT");
        p.setChannel(ch);
        p.setAmount(fee);
        p.setStatus("CREATED");
        p.setTradeNo("");
        p.setPayUrl("");
        paymentMapper.insert(p);

        if ("MOCK".equals(ch)) {
            p.setStatus("PAID");
            p.setTradeNo("MOCK-" + p.getPayNo());
            p.setPaidAt(now);
            paymentMapper.updateById(p);
            return p;
        }

        long fen = toFen(fee);
        if (!WechatPayGateway.amountInRange(fen)) {
            throw BizException.conflict("服务费金额异常，无法发起支付：" + fee);
        }
        try {
            String payUrl = createPrepay(p.getPayNo(), mode, subject, fee, fen, clientIp);
            p.setPayUrl(payUrl);
            paymentMapper.updateById(p);
        } catch (WechatPayGateway.WechatPayException e) {
            p.setStatus("FAILED");
            paymentMapper.updateById(p);
            throw BizException.conflict("微信支付下单失败：" + brief(e.getMessage()));
        } catch (AlipayGateway.AlipayException e) {
            p.setStatus("FAILED");
            paymentMapper.updateById(p);
            throw BizException.conflict("支付宝下单失败：" + brief(e.getMessage()));
        }
        return p;
    }

    /** 求购当前可展示的待支付流水（微信待扫码）。 */
    public BizPayment pendingByWant(Long demandId) {
        return findReusableWantPrepay(demandId);
    }

    /** 批量取每条求购最近一笔发布费流水，用于列表展示支付状态。 */
    public Map<Long, BizPayment> latestWantPayments(java.util.Collection<Long> demandIds) {
        Map<Long, BizPayment> map = new java.util.HashMap<>();
        if (demandIds == null || demandIds.isEmpty()) {
            return map;
        }
        List<BizPayment> rows = paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getScene, "WANT")
                .in(BizPayment::getOrderId, demandIds)
                .orderByAsc(BizPayment::getId));
        for (BizPayment p : rows) {
            if (p.getOrderId() != null) {
                map.put(p.getOrderId(), p);
            }
        }
        return map;
    }

    /** 关闭求购的未支付预支付单（用户关闭需求 / 待支付超时）。 */
    public void closeWantPrepay(Long demandId) {
        if (demandId == null || demandId <= 0) {
            return;
        }
        List<BizPayment> created = paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getScene, "WANT")
                .eq(BizPayment::getOrderId, demandId)
                .eq(BizPayment::getStatus, "CREATED"));
        for (BizPayment p : created) {
            int rows = paymentMapper.update(null, new LambdaUpdateWrapper<BizPayment>()
                    .eq(BizPayment::getId, p.getId())
                    .eq(BizPayment::getStatus, "CREATED")
                    .set(BizPayment::getStatus, "FAILED"));
            if (rows == 1) {
                if ("WECHAT".equals(p.getChannel())) {
                    wechatPay.closeQuietly(p.getPayNo());
                } else if ("ALIPAY".equals(p.getChannel())) {
                    alipay.closeQuietly(p.getPayNo());
                }
            }
        }
    }

    public List<BizPayment> history(String orderNo) {
        return paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getOrderNo, orderNo)
                .orderByDesc(BizPayment::getId));
    }

    /** 订单当前可用于展示的待支付流水（微信待扫码）。 */
    public BizPayment pendingByOrder(String orderNo) {
        return findReusablePrepay(orderNo);
    }

    public BizPayment byNo(String payNo) {
        return paymentMapper.selectOne(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getPayNo, payNo).last("limit 1"));
    }

    // ------------------------------------------------------------------ 内部

    private BizPayment findReusablePrepay(String orderNo) {
        LocalDateTime since = LocalDateTime.now().minusMinutes(Math.max(1, props.getOrderExpireMinutes()));
        return paymentMapper.selectOne(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getOrderNo, orderNo)
                .eq(BizPayment::getScene, "ORDER_FEE")
                .in(BizPayment::getChannel, "WECHAT", "ALIPAY")
                .eq(BizPayment::getStatus, "CREATED")
                .isNotNull(BizPayment::getPayUrl)
                .ne(BizPayment::getPayUrl, "")
                .ge(BizPayment::getCreatedAt, since)
                .orderByDesc(BizPayment::getId)
                .last("limit 1"));
    }

    private BizPayment findReusableWantPrepay(Long demandId) {
        if (demandId == null || demandId <= 0) {
            return null;
        }
        // 求购发布费的二维码给足 20 分钟（需求本身 15 分钟未付就自动关闭，这里留点余量）
        LocalDateTime since = LocalDateTime.now().minusMinutes(WANT_PREPAY_MINUTES);
        return paymentMapper.selectOne(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getScene, "WANT")
                .eq(BizPayment::getOrderId, demandId)
                .in(BizPayment::getChannel, "WECHAT", "ALIPAY")
                .eq(BizPayment::getStatus, "CREATED")
                .isNotNull(BizPayment::getPayUrl)
                .ne(BizPayment::getPayUrl, "")
                .ge(BizPayment::getCreatedAt, since)
                .orderByDesc(BizPayment::getId)
                .last("limit 1"));
    }

    private BizPayment findReusableScenePrepay(Long userId, String scene, long refId, String refCode,
                                               String channel, BigDecimal amount) {
        LocalDateTime since = LocalDateTime.now().minusMinutes(SCENE_PREPAY_MINUTES);
        return paymentMapper.selectOne(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getUserId, userId)
                .eq(BizPayment::getScene, scene)
                .eq(BizPayment::getOrderId, refId)
                .eq(BizPayment::getOrderNo, refCode == null ? "" : refCode)
                .eq(BizPayment::getChannel, channel)
                .eq(BizPayment::getAmount, amount)
                .eq(BizPayment::getStatus, "CREATED")
                .isNotNull(BizPayment::getPayUrl)
                .ne(BizPayment::getPayUrl, "")
                .ge(BizPayment::getCreatedAt, since)
                .orderByDesc(BizPayment::getId)
                .last("limit 1"));
    }

    /** 会员费到账：按流水上的 merchantId(OrderId) + 套餐(OrderNo) 写会员记录（同一 payNo 幂等）。 */
    private void settleMembershipPayment(BizPayment paid, LocalDateTime payTime) {
        if (paid.getOrderId() == null || paid.getOrderId() <= 0) {
            log.warn("会员支付到账但缺少商户 merchantId payNo={}", paid.getPayNo());
            return;
        }
        Long exists = membershipMapper.selectCount(new LambdaQueryWrapper<BizMerchantMembership>()
                .eq(BizMerchantMembership::getPayNo, paid.getPayNo()));
        if (exists != null && exists > 0) {
            return;
        }
        String plan = paid.getOrderNo() == null ? "" : paid.getOrderNo().trim().toUpperCase(Locale.ROOT);
        int months;
        int quota;
        if ("MONTH".equals(plan)) {
            months = 1;
            quota = props.getMembershipMonthQuota();
        } else if ("YEAR".equals(plan)) {
            months = 12;
            quota = props.getMembershipYearQuota();
        } else {
            log.warn("会员支付到账但套餐无法识别 plan={} payNo={}", plan, paid.getPayNo());
            return;
        }
        membershipMapper.update(null, new LambdaUpdateWrapper<BizMerchantMembership>()
                .eq(BizMerchantMembership::getMerchantId, paid.getOrderId())
                .eq(BizMerchantMembership::getStatus, "ACTIVE")
                .set(BizMerchantMembership::getStatus, "EXPIRED"));
        BizMerchantMembership m = new BizMerchantMembership();
        m.setMerchantId(paid.getOrderId());
        m.setUserId(paid.getUserId());
        m.setLevel("PRO");
        m.setMonths(months);
        m.setAmount(paid.getAmount());
        m.setFreeQuota(quota);
        m.setUsedQuota(0);
        m.setStartAt(payTime);
        m.setExpireAt(payTime.plusMonths(months));
        m.setStatus("ACTIVE");
        m.setPayNo(paid.getPayNo());
        membershipMapper.insert(m);
        noticeService.push(paid.getUserId(), "MEMBER", "商户会员已开通",
                "商户会员已开通 " + months + " 个月，免服务费额度 " + quota + " 本。",
                "MEMBERSHIP", m.getId());
        log.info("会员费到账，会员已生效 merchantId={} payNo={}", paid.getOrderId(), paid.getPayNo());
    }

    /** 加急费到账：按流水上的 listingId(OrderId) + 天数(OrderNo) 延长 boost_until 并写加急记录（幂等）。 */
    private void settleBoostPayment(BizPayment paid, LocalDateTime payTime) {
        if (paid.getOrderId() == null || paid.getOrderId() <= 0) {
            log.warn("加急支付到账但缺少商品 listingId payNo={}", paid.getPayNo());
            return;
        }
        Long exists = boostMapper.selectCount(new LambdaQueryWrapper<BizListingBoost>()
                .eq(BizListingBoost::getPayNo, paid.getPayNo()));
        if (exists != null && exists > 0) {
            return;
        }
        BizListing l = listingMapper.selectById(paid.getOrderId());
        if (l == null) {
            log.warn("加急支付到账但商品不存在 listingId={} payNo={}", paid.getOrderId(), paid.getPayNo());
            return;
        }
        int days;
        try {
            days = Integer.parseInt(paid.getOrderNo() == null ? "" : paid.getOrderNo().trim());
        } catch (Exception e) {
            days = props.getBoostDays();
        }
        if (days < 1 || days > 30) {
            days = props.getBoostDays();
        }
        LocalDateTime base = l.getBoostUntil() != null && l.getBoostUntil().isAfter(payTime)
                ? l.getBoostUntil() : payTime;
        LocalDateTime until = base.plusDays(days);
        l.setBoostUntil(until);
        listingMapper.updateById(l);

        BizListingBoost b = new BizListingBoost();
        b.setListingId(l.getId());
        b.setSellerId(paid.getUserId());
        b.setDays(days);
        b.setAmount(paid.getAmount());
        b.setPayNo(paid.getPayNo());
        b.setStatus("ACTIVE");
        b.setStartAt(payTime);
        b.setExpireAt(until);
        b.setCreatedAt(payTime);
        boostMapper.insert(b);
        noticeService.push(paid.getUserId(), "BOOST", "加急已生效",
                "商品加急推广已生效 " + days + " 天，加急至 " + until.toLocalDate() + "。",
                "LISTING", l.getId());
        log.info("加急费到账，商品已加急 listingId={} days={} payNo={}",
                l.getId(), days, paid.getPayNo());
    }

    /** 求购发布费到账：需求由 PENDING_PAY 转 OPEN；需求已关闭则原路退回，避免白收钱。 */
    private void settleWantPayment(BizPayment paid, LocalDateTime payTime) {
        if (paid.getOrderId() == null || paid.getOrderId() <= 0) {
            return;
        }
        BizWantDemand demand = wantDemandMapper.selectById(paid.getOrderId());
        if (demand == null) {
            log.warn("求购发布费到账但需求不存在 demandId={} payNo={}", paid.getOrderId(), paid.getPayNo());
            safeRefundLateWant(paid, null);
            return;
        }
        if ("PENDING_PAY".equals(demand.getStatus())) {
            int moved = wantDemandMapper.update(null, new LambdaUpdateWrapper<BizWantDemand>()
                    .eq(BizWantDemand::getId, demand.getId())
                    .eq(BizWantDemand::getStatus, "PENDING_PAY")
                    .set(BizWantDemand::getStatus, "OPEN")
                    .set(BizWantDemand::getBoostUntil, payTime.plusDays(props.getWantBoostDays()))
                    .set(BizWantDemand::getUpdatedAt, payTime));
            if (moved == 1) {
                log.info("求购发布费到账，需求已开放 demandId={} payNo={}", demand.getId(), paid.getPayNo());
            }
        } else if ("CLOSED".equals(demand.getStatus())) {
            log.warn("求购已关闭但收到发布费，触发自动退款 demandId={} payNo={}", demand.getId(), paid.getPayNo());
            safeRefundLateWant(paid, demand);
        }
    }

    private void safeRefundLateWant(BizPayment p, BizWantDemand demand) {
        boolean wechat = "WECHAT".equals(p.getChannel());
        if (!wechat && !"ALIPAY".equals(p.getChannel())) {
            return;
        }
        try {
            String refundNo = nextPayNo("RF");
            if (wechat) {
                Refund refund = wechatPay.refund(p.getPayNo(), refundNo,
                        toFen(p.getAmount()), toFen(p.getAmount()), "求购未发布成功，退回发布服务费");
                log.info("求购发布费退款已提交 payNo={} refundId={}", p.getPayNo(),
                        refund == null ? "-" : refund.getRefundId());
            } else {
                boolean ok = alipay.refund(p.getPayNo(), refundNo, p.getAmount(), "求购未发布成功，退回发布服务费");
                log.info("求购发布费支付宝退款已提交 payNo={} ok={}", p.getPayNo(), ok);
            }
            if (demand != null) {
                noticeService.push(demand.getBuyerId(), "REFUND", "求购发布费已退回",
                        "求购已关闭，支付的发布服务费正在原路退回。", "WANT", demand.getId());
            }
        } catch (Exception e) {
            log.error("求购发布费退款失败 payNo={}：{}", p.getPayNo(), e.getMessage());
        }
    }

    private void safeRefundLatePayment(BizPayment p, BizOrders order) {
        boolean wechat = "WECHAT".equals(p.getChannel());
        if (!wechat && !"ALIPAY".equals(p.getChannel())) {
            return;
        }
        try {
            String refundNo = nextPayNo("RF");
            if (wechat) {
                Refund refund = wechatPay.refund(p.getPayNo(), refundNo,
                        toFen(p.getAmount()), toFen(p.getAmount()), "订单已关闭，退回平台服务费");
                log.info("关单后退款已提交 payNo={} refundId={}", p.getPayNo(),
                        refund == null ? "-" : refund.getRefundId());
            } else {
                boolean ok = alipay.refund(p.getPayNo(), refundNo, p.getAmount(), "订单已关闭，退回平台服务费");
                log.info("关单后支付宝退款已提交 payNo={} ok={}", p.getPayNo(), ok);
            }
            noticeService.push(order.getSellerId(), "REFUND", "服务费已退回",
                    "订单 " + order.getOrderNo() + " 已关闭，支付的服务费正在原路退回。", "ORDER", order.getId());
        } catch (Exception e) {
            log.error("关单后退款失败 payNo={}：{}", p.getPayNo(), e.getMessage());
            noticeService.push(order.getSellerId(), "REFUND", "服务费退款处理中",
                    "订单 " + order.getOrderNo() + " 已关闭，服务费退款暂未成功，平台将人工处理。", "ORDER", order.getId());
        }
    }

    private String normalizeOrderChannel(String channel) {
        if (channel == null || channel.isBlank()) {
            // 订单服务费是平台收入主通道：配了 wechat 就默认走微信，否则仍用 mock
            String provider = props.getPayProvider();
            return provider == null || provider.isBlank() ? "MOCK" : provider.trim().toUpperCase(Locale.ROOT);
        }
        return normalize(channel, "MOCK");
    }

    private String normalize(String channel, String fallback) {
        String ch = (channel == null || channel.isBlank()) ? fallback : channel.trim().toUpperCase(Locale.ROOT);
        if (!CHANNELS.contains(ch)) {
            throw BizException.badRequest("不支持的支付方式：" + channel);
        }
        return ch;
    }

    private void requireAvailable(String channel) {
        if ("WECHAT".equals(channel)) {
            if (!wechatPay.isConfigured()) {
                throw BizException.conflict("微信支付尚未开通，缺少配置：" + wechatPay.missingConfigHint());
            }
        } else if ("ALIPAY".equals(channel)) {
            if (!alipay.isConfigured()) {
                throw BizException.conflict("支付宝尚未开通，缺少配置：" + alipay.missingConfigHint());
            }
        }
    }

    /**
     * 支付模式：PC 端只出微信扫码；移动网页/App 走微信 H5 或支付宝手机网站支付。
     * 客户端类型由前端显式传（PC/MOBILE/APP），缺省按 PC，避免移动端误出二维码。
     */
    private String resolveMode(String channel, String client) {
        boolean mobile = isMobileClient(client);
        if ("ALIPAY".equals(channel)) {
            if (!mobile) {
                throw BizException.conflict("PC 网页端仅支持微信扫码支付，请用微信扫码；支付宝请改用手机端");
            }
            return "alipay_wap";
        }
        if (mobile && "h5".equalsIgnoreCase(props.getWechatPayMode())) {
            return "h5";
        }
        return "native";
    }

    private static boolean isMobileClient(String client) {
        if (client == null) {
            return false;
        }
        String c = client.trim().toUpperCase(Locale.ROOT);
        return "MOBILE".equals(c) || "APP".equals(c) || "H5".equals(c);
    }

    /** 按模式创建预支付单：native 出 code_url，h5 出跳转链接，alipay_wap 出收银台链接。 */
    private String createPrepay(String payNo, String mode, String subject, BigDecimal fee, long fen, String clientIp) {
        if ("h5".equals(mode)) {
            try {
                return wechatPay.prepayH5(payNo, subject, fen, clientIp, appUrl());
            } catch (WechatPayGateway.WechatPayException e) {
                log.warn("微信 H5 预下单失败，回落扫码支付 payNo={}：{}", payNo, e.getMessage());
                return wechatPay.prepay(payNo, subject, fen);
            }
        }
        if ("alipay_wap".equals(mode)) {
            return alipay.wapPayUrl(payNo, subject, fee, appUrl());
        }
        return wechatPay.prepay(payNo, subject, fen);
    }

    /** 支付完成后跳回的站点根地址（支付宝 return_url / 微信 H5 quit_url）。 */
    private String appUrl() {
        String ret = props.getAlipayReturnUrl();
        if (!isBlank(ret)) {
            int hash = ret.indexOf('#');
            return hash > 0 ? ret.substring(0, hash) : ret;
        }
        return "https://114-55-1-139.sslip.io/";
    }

    /** 前端展示用：native 出二维码，h5 / alipay_wap 给跳转链接。 */
    public String payMode(BizPayment p) {
        if (p == null) {
            return "";
        }
        if ("ALIPAY".equals(p.getChannel())) {
            return "alipay_wap";
        }
        String url = p.getPayUrl() == null ? "" : p.getPayUrl();
        if (url.contains("wx.tenpay.com") || url.contains("weixin://wap/pay")) {
            return "h5";
        }
        return "native";
    }

    public String redirectUrl(BizPayment p) {
        return p == null || "native".equals(payMode(p)) || isBlank(p.getPayUrl()) ? "" : p.getPayUrl();
    }

    /** 通用支付单视图（会员/加急/求购等独立场景）：通道、金额、支付状态与前端需要的二维码/跳转链接。 */
    public Map<String, Object> payView(BizPayment p) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (p == null) {
            return m;
        }
        m.put("payNo", p.getPayNo());
        m.put("scene", p.getScene());
        m.put("channel", p.getChannel());
        m.put("amount", p.getAmount());
        m.put("payStatus", p.getStatus());
        m.put("paid", "PAID".equals(p.getStatus()));
        String mode = payMode(p);
        m.put("payMode", mode);
        String url = p.getPayUrl() == null ? "" : p.getPayUrl();
        if ("native".equals(mode) && !isBlank(url)) {
            m.put("codeUrl", url);
            try {
                m.put("qrImage", QrCodeUtil.pngBase64(url, 360));
            } catch (Exception e) {
                m.put("qrImage", "");
            }
            m.put("redirectUrl", "");
        } else {
            m.put("redirectUrl", url);
            m.put("qrImage", "");
        }
        if (p.getPaidAt() != null) {
            m.put("paidAt", p.getPaidAt());
        }
        return m;
    }

    /** 支付宝异步通知：验签 + 校验 app_id / out_trade_no / 金额，成功则落账。 */
    public BizPayment handleAlipayNotify(Map<String, String> params) {
        if (!alipay.verifyNotify(params)) {
            throw new AlipayGateway.AlipayException("支付宝通知验签失败");
        }
        String appId = params.get("app_id");
        if (!isBlank(appId) && !appId.equals(props.getAlipayAppId())) {
            throw new AlipayGateway.AlipayException("支付宝通知 app_id 不匹配");
        }
        String payNo = params.get("out_trade_no");
        BizPayment p = byNo(payNo);
        if (p == null) {
            throw BizException.notFound("支付单不存在：" + payNo);
        }
        String tradeStatus = params.get("trade_status");
        if (!"TRADE_SUCCESS".equals(tradeStatus) && !"TRADE_FINISHED".equals(tradeStatus)) {
            return p;
        }
        long expect = toFen(p.getAmount());
        long actual;
        try {
            actual = new BigDecimal(params.getOrDefault("total_amount", "0"))
                    .multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (Exception e) {
            throw new AlipayGateway.AlipayException("支付宝通知金额格式异常");
        }
        if (expect != actual) {
            throw new AlipayGateway.AlipayException("支付宝通知金额不一致，应付 " + expect + " 分，实付 " + actual + " 分");
        }
        return markPaid(p.getPayNo(), params.get("trade_no"), LocalDateTime.now());
    }

    private String nextPayNo(String prefix) {
        String ts = LocalDateTime.now().format(NO_FMT);
        for (int i = 0; i < 5; i++) {
            String no = prefix + ts + String.format("%06d", RANDOM.nextInt(1_000_000));
            Long exists = paymentMapper.selectCount(new LambdaQueryWrapper<BizPayment>()
                    .eq(BizPayment::getPayNo, no));
            if (exists == null || exists == 0) {
                return no;
            }
        }
        return prefix + ts + System.nanoTime() % 1_000_000;
    }

    private static long toFen(BigDecimal yuan) {
        if (yuan == null) {
            return 0;
        }
        return yuan.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static LocalDateTime parseWechatTime(String successTime) {
        if (successTime == null || successTime.isBlank()) {
            return LocalDateTime.now();
        }
        try {
            return OffsetDateTime.parse(successTime).toLocalDateTime();
        } catch (Exception e) {
            return LocalDateTime.now();
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /** 微信 SDK 的异常信息常带整段 JSON，截到一行便于直接弹给用户看。 */
    private static String brief(String msg) {
        if (msg == null || msg.isBlank()) {
            return "未知错误，请稍后重试";
        }
        String oneLine = msg.replaceAll("\\s+", " ").trim();
        return oneLine.length() > 120 ? oneLine.substring(0, 120) + "…" : oneLine;
    }
}
