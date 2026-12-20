package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizMerchantMembership;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.domain.SysMerchant;
import com.textbook.loop.mapper.BizMerchantMembershipMapper;
import com.textbook.loop.mapper.SysMerchantMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 商户会员：包月 12 元 / 包年 98 元；会员期内免平台服务费（包月 12 本、包年 100 本）。
 * 免服务费在卖家确认订单时扣减额度，超出后恢复阶梯计费。
 */
@Service
public class MembershipService {

    private final BizMerchantMembershipMapper membershipMapper;
    private final SysMerchantMapper merchantMapper;
    private final PaymentService paymentService;
    private final AppProps props;

    public MembershipService(BizMerchantMembershipMapper membershipMapper, SysMerchantMapper merchantMapper,
                             PaymentService paymentService, AppProps props) {
        this.membershipMapper = membershipMapper;
        this.merchantMapper = merchantMapper;
        this.paymentService = paymentService;
        this.props = props;
    }

    public List<Map<String, Object>> plans() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(plan("MONTH", "包月会员", 1, props.getMembershipMonthPrice(), props.getMembershipMonthQuota()));
        list.add(plan("YEAR", "包年会员", 12, props.getMembershipYearPrice(), props.getMembershipYearQuota()));
        return list;
    }

    private Map<String, Object> plan(String code, String label, int months, double price, int quota) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("code", code);
        map.put("label", label);
        map.put("months", months);
        map.put("amount", BigDecimal.valueOf(price).setScale(2, RoundingMode.HALF_UP));
        map.put("quota", quota);
        return map;
    }

    /** 商户工作台会员卡：当前是否有效、剩余免服务费额度、档位价格。 */
    public Map<String, Object> mine(Long userId) {
        SysMerchant merchant = requireMerchant(userId);
        BizMerchantMembership active = activeOf(merchant.getId());
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("merchantId", merchant.getId());
        map.put("shopName", merchant.getShopName());
        map.put("active", active != null);
        map.put("level", active == null ? "BASIC" : active.getLevel());
        map.put("expireAt", active == null ? null : active.getExpireAt());
        map.put("quota", active == null ? 0 : active.getFreeQuota());
        map.put("used", active == null ? 0 : active.getUsedQuota());
        map.put("remaining", active == null ? 0 : Math.max(0, active.getFreeQuota() - active.getUsedQuota()));
        map.put("plans", plans());
        return map;
    }

    /**
     * 购买会员：先落一条 MEMBERSHIP 支付流水（mock 立即成功），再写会员记录。
     * 续费时把旧的 ACTIVE 记录置 EXPIRED，新周期从当前时间起算。
     */
    @Transactional
    public Map<String, Object> buy(Long userId, String planCode, String channel) {
        return buy(userId, planCode, channel, "PC", null);
    }

    /**
     * 购买会员（带客户端与 IP）：微信 / 支付宝通道走预下单，
     * 返回待支付信息（二维码或跳转链接），到账后由支付回调 / 查单写会员记录。
     */
    @Transactional
    public Map<String, Object> buy(Long userId, String planCode, String channel, String client, String clientIp) {
        SysMerchant merchant = requireMerchant(userId);
        String code = planCode == null ? "YEAR" : planCode.trim().toUpperCase();
        int months;
        int quota;
        BigDecimal amount;
        switch (code) {
            case "MONTH" -> {
                months = 1;
                quota = props.getMembershipMonthQuota();
                amount = BigDecimal.valueOf(props.getMembershipMonthPrice()).setScale(2, RoundingMode.HALF_UP);
            }
            case "YEAR" -> {
                months = 12;
                quota = props.getMembershipYearQuota();
                amount = BigDecimal.valueOf(props.getMembershipYearPrice()).setScale(2, RoundingMode.HALF_UP);
            }
            default -> throw BizException.badRequest("不支持的会员档位：" + planCode);
        }
        BizPayment payment = paymentService.chargeMembership(userId, merchant.getId(), amount, channel,
                client, clientIp, code);
        if (!"PAID".equals(payment.getStatus())) {
            Map<String, Object> pending = new LinkedHashMap<>();
            pending.put("paid", false);
            pending.put("plan", code);
            pending.put("months", months);
            pending.put("amount", amount);
            pending.put("payNo", payment.getPayNo());
            pending.putAll(paymentService.payView(payment));
            return pending;
        }
        LocalDateTime now = LocalDateTime.now();
        membershipMapper.update(null, new LambdaUpdateWrapper<BizMerchantMembership>()
                .eq(BizMerchantMembership::getMerchantId, merchant.getId())
                .eq(BizMerchantMembership::getStatus, "ACTIVE")
                .set(BizMerchantMembership::getStatus, "EXPIRED"));
        BizMerchantMembership m = new BizMerchantMembership();
        m.setMerchantId(merchant.getId());
        m.setUserId(userId);
        m.setLevel("PRO");
        m.setMonths(months);
        m.setAmount(amount);
        m.setFreeQuota(quota);
        m.setUsedQuota(0);
        m.setStartAt(now);
        m.setExpireAt(now.plusMonths(months));
        m.setStatus("ACTIVE");
        m.setPayNo(payment.getPayNo());
        membershipMapper.insert(m);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("membership", m);
        map.put("payNo", payment.getPayNo());
        map.put("paid", true);
        map.put("amount", amount);
        return map;
    }

    /**
     * 卖家确认订单时尝试用会员免服务费额度：命中则把订单服务费置 0 并占用 1 本额度。
     * 返回 true 表示已免单，调用方不再发起服务费支付。
     */
    @Transactional
    public boolean applyFreeFee(BizOrders order) {
        if (order.getMerchantId() == null || order.getMerchantId() <= 0) {
            return false;
        }
        BizMerchantMembership m = activeOf(order.getMerchantId());
        if (m == null) {
            return false;
        }
        int used = m.getUsedQuota() == null ? 0 : m.getUsedQuota();
        if (used >= m.getFreeQuota()) {
            return false;
        }
        m.setUsedQuota(used + 1);
        membershipMapper.updateById(m);
        order.setCommission(BigDecimal.ZERO);
        order.setFeeStatus("FREE");
        return true;
    }

    public BizMerchantMembership activeOf(Long merchantId) {
        return membershipMapper.selectOne(new LambdaQueryWrapper<BizMerchantMembership>()
                .eq(BizMerchantMembership::getMerchantId, merchantId)
                .eq(BizMerchantMembership::getStatus, "ACTIVE")
                .gt(BizMerchantMembership::getExpireAt, LocalDateTime.now())
                .orderByDesc(BizMerchantMembership::getId)
                .last("limit 1"));
    }

    public List<Map<String, Object>> adminList() {
        List<BizMerchantMembership> rows = membershipMapper.selectList(
                new LambdaQueryWrapper<BizMerchantMembership>()
                        .orderByDesc(BizMerchantMembership::getId)
                        .last("limit 200"));
        Map<Long, String> shops = new LinkedHashMap<>();
        if (!rows.isEmpty()) {
            List<Long> ids = rows.stream().map(BizMerchantMembership::getMerchantId).distinct().toList();
            for (SysMerchant m : merchantMapper.selectBatchIds(ids)) {
                shops.put(m.getId(), m.getShopName());
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (BizMerchantMembership r : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", r.getId());
            item.put("merchantId", r.getMerchantId());
            item.put("shopName", shops.getOrDefault(r.getMerchantId(), "商户 " + r.getMerchantId()));
            item.put("level", r.getLevel());
            item.put("months", r.getMonths());
            item.put("amount", r.getAmount());
            item.put("quota", r.getFreeQuota());
            item.put("used", r.getUsedQuota());
            item.put("startAt", r.getStartAt());
            item.put("expireAt", r.getExpireAt());
            item.put("status", r.getStatus());
            item.put("createdAt", r.getCreatedAt());
            list.add(item);
        }
        return list;
    }

    public SysMerchant requireMerchant(Long userId) {
        SysMerchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<SysMerchant>()
                .eq(SysMerchant::getUserId, userId).last("limit 1"));
        if (merchant == null) {
            throw BizException.forbidden("请先提交商户入驻申请");
        }
        if (!"APPROVED".equals(merchant.getStatus())) {
            throw BizException.conflict("商户入驻尚未审核通过，暂不能购买会员");
        }
        return merchant;
    }
}
