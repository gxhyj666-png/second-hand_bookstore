package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizDistributionCommission;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizReferral;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizDistributionCommissionMapper;
import com.textbook.loop.mapper.BizReferralMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 两级分销：A 邀请 B，B 成交时 A 拿一级 1%，A 的邀请人拿二级 0.5%。 */
@Service
public class ReferralService {

    private static final Logger log = LoggerFactory.getLogger(ReferralService.class);
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BizReferralMapper referralMapper;
    private final BizDistributionCommissionMapper commissionMapper;
    private final SysUserMapper userMapper;
    private final WalletService walletService;
    private final AppProps props;

    public ReferralService(BizReferralMapper referralMapper, BizDistributionCommissionMapper commissionMapper,
                           SysUserMapper userMapper, WalletService walletService, AppProps props) {
        this.referralMapper = referralMapper;
        this.commissionMapper = commissionMapper;
        this.userMapper = userMapper;
        this.walletService = walletService;
        this.props = props;
    }

    /** 我的邀请码（没有就生成一个）+ 一级/二级收益概览。 */
    public Map<String, Object> mine(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        String code = ensureCode(user);
        long invitees = referralMapper.selectCount(new LambdaQueryWrapper<BizReferral>()
                .eq(BizReferral::getInviterId, userId));
        List<BizDistributionCommission> rows = commissionMapper.selectList(
                new LambdaQueryWrapper<BizDistributionCommission>()
                        .and(w -> w.eq(BizDistributionCommission::getLevel1Id, userId)
                                .or().eq(BizDistributionCommission::getLevel2Id, userId))
                        .eq(BizDistributionCommission::getStatus, "SETTLED")
                        .orderByDesc(BizDistributionCommission::getId)
                        .last("limit 20"));
        BigDecimal level1 = BigDecimal.ZERO;
        BigDecimal level2 = BigDecimal.ZERO;
        List<Map<String, Object>> recent = new ArrayList<>();
        for (BizDistributionCommission c : rows) {
            boolean first = userId.equals(c.getLevel1Id());
            BigDecimal amount = first ? c.getLevel1Amount() : c.getLevel2Amount();
            if (first) {
                level1 = level1.add(c.getLevel1Amount());
            } else {
                level2 = level2.add(c.getLevel2Amount());
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("orderNo", c.getOrderNo());
            item.put("orderAmount", c.getOrderAmount());
            item.put("level", first ? 1 : 2);
            item.put("amount", amount);
            item.put("createdAt", c.getCreatedAt());
            recent.add(item);
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("code", code);
        map.put("invitees", invitees);
        map.put("level1Earnings", level1.setScale(2, RoundingMode.HALF_UP));
        map.put("level2Earnings", level2.setScale(2, RoundingMode.HALF_UP));
        map.put("totalEarnings", level1.add(level2).setScale(2, RoundingMode.HALF_UP));
        map.put("recent", recent);
        map.put("rate1", props.getDistributionRate1());
        map.put("rate2", props.getDistributionRate2());
        BizReferral bound = referralMapper.selectOne(new LambdaQueryWrapper<BizReferral>()
                .eq(BizReferral::getInviteeId, userId).last("limit 1"));
        map.put("bound", bound != null);
        if (bound != null) {
            SysUser inviter = userMapper.selectById(bound.getInviterId());
            map.put("inviterNickname", inviter == null ? "" : inviter.getNickname());
        }
        return map;
    }

    @Transactional
    public Map<String, Object> bind(Long userId, String code) {
        if (code == null || code.isBlank()) {
            throw BizException.badRequest("请输入邀请码");
        }
        String c = code.trim().toUpperCase();
        SysUser inviter = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getReferralCode, c).last("limit 1"));
        if (inviter == null) {
            throw BizException.notFound("邀请码无效");
        }
        if (inviter.getId().equals(userId)) {
            throw BizException.badRequest("不能绑定自己的邀请码");
        }
        BizReferral exists = referralMapper.selectOne(new LambdaQueryWrapper<BizReferral>()
                .eq(BizReferral::getInviteeId, userId).last("limit 1"));
        if (exists != null) {
            throw BizException.conflict("你已绑定过邀请关系，不能重复绑定");
        }
        BizReferral r = new BizReferral();
        r.setInviterId(inviter.getId());
        r.setInviteeId(userId);
        r.setCode(c);
        r.setBoundAt(LocalDateTime.now());
        try {
            referralMapper.insert(r);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("你已绑定过邀请关系，不能重复绑定");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("inviterId", inviter.getId());
        map.put("inviterNickname", inviter.getNickname());
        return map;
    }

    /**
     * 订单核销完成时计提：买家是被邀请人 → 直接邀请人拿一级，邀请人的邀请人拿二级。
     * 同一订单唯一，重复回调靠唯一键兜住。
     */
    @Transactional
    public void settle(BizOrders order) {
        BizReferral r = referralMapper.selectOne(new LambdaQueryWrapper<BizReferral>()
                .eq(BizReferral::getInviteeId, order.getBuyerId()).last("limit 1"));
        if (r == null) {
            return;
        }
        Long level1Id = r.getInviterId();
        Long level2Id = 0L;
        BizReferral upper = referralMapper.selectOne(new LambdaQueryWrapper<BizReferral>()
                .eq(BizReferral::getInviteeId, level1Id).last("limit 1"));
        if (upper != null) {
            level2Id = upper.getInviterId();
        }
        if (level2Id.equals(order.getBuyerId()) || level2Id.equals(level1Id)) {
            level2Id = 0L;
        }
        BigDecimal amount = order.getAmount() == null ? BigDecimal.ZERO : order.getAmount();
        BigDecimal rate1 = BigDecimal.valueOf(props.getDistributionRate1()).setScale(4, RoundingMode.HALF_UP);
        BigDecimal rate2 = BigDecimal.valueOf(props.getDistributionRate2()).setScale(4, RoundingMode.HALF_UP);
        BigDecimal a1 = amount.multiply(rate1).setScale(2, RoundingMode.HALF_UP);
        BigDecimal a2 = level2Id == 0 ? BigDecimal.ZERO : amount.multiply(rate2).setScale(2, RoundingMode.HALF_UP);
        if (a1.compareTo(BigDecimal.ZERO) <= 0 && a2.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        BizDistributionCommission c = new BizDistributionCommission();
        c.setOrderId(order.getId());
        c.setOrderNo(order.getOrderNo());
        c.setOrderAmount(amount);
        c.setLevel1Id(level1Id);
        c.setLevel1Rate(rate1);
        c.setLevel1Amount(a1);
        c.setLevel2Id(level2Id);
        c.setLevel2Rate(rate2);
        c.setLevel2Amount(a2);
        c.setStatus("SETTLED");
        c.setSettleAt(LocalDateTime.now());
        try {
            commissionMapper.insert(c);
        } catch (DuplicateKeyException e) {
            log.debug("分销提成已存在 orderNo={}", order.getOrderNo());
            return;
        }
        if (a1.compareTo(BigDecimal.ZERO) > 0) {
            walletService.credit(level1Id, a1, "DISTRIBUTION", "ORDER", order.getId(),
                    "一级分销提成 " + order.getOrderNo());
        }
        if (a2.compareTo(BigDecimal.ZERO) > 0) {
            walletService.credit(level2Id, a2, "DISTRIBUTION", "ORDER", order.getId(),
                    "二级分销提成 " + order.getOrderNo());
        }
    }

    /** 订单退款：分销提成置 CANCELLED，并把已入账的金额冲正。 */
    @Transactional
    public void cancel(BizOrders order) {
        BizDistributionCommission c = commissionMapper.selectOne(
                new LambdaQueryWrapper<BizDistributionCommission>()
                        .eq(BizDistributionCommission::getOrderId, order.getId()).last("limit 1"));
        if (c == null || !"SETTLED".equals(c.getStatus())) {
            return;
        }
        c.setStatus("CANCELLED");
        commissionMapper.updateById(c);
        if (c.getLevel1Amount().compareTo(BigDecimal.ZERO) > 0) {
            walletService.debit(c.getLevel1Id(), c.getLevel1Amount(), "DISTRIBUTION_CANCEL", "ORDER",
                    order.getId(), "订单退款冲正 " + order.getOrderNo());
        }
        if (c.getLevel2Amount().compareTo(BigDecimal.ZERO) > 0) {
            walletService.debit(c.getLevel2Id(), c.getLevel2Amount(), "DISTRIBUTION_CANCEL", "ORDER",
                    order.getId(), "订单退款冲正 " + order.getOrderNo());
        }
    }

    public PageResult<BizDistributionCommission> commissions(Long userId, long page, long size) {
        Page<BizDistributionCommission> result = commissionMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizDistributionCommission>()
                        .and(w -> w.eq(BizDistributionCommission::getLevel1Id, userId)
                                .or().eq(BizDistributionCommission::getLevel2Id, userId))
                        .orderByDesc(BizDistributionCommission::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    public PageResult<BizDistributionCommission> adminList(long page, long size) {
        Page<BizDistributionCommission> result = commissionMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizDistributionCommission>()
                        .orderByDesc(BizDistributionCommission::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    private String ensureCode(SysUser user) {
        if (user.getReferralCode() != null && !user.getReferralCode().isBlank()) {
            return user.getReferralCode();
        }
        for (int i = 0; i < 20; i++) {
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < 6; j++) {
                sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
            String code = sb.toString();
            Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getReferralCode, code));
            if (exists != null && exists > 0) {
                continue;
            }
            user.setReferralCode(code);
            try {
                userMapper.updateById(user);
                return code;
            } catch (DuplicateKeyException e) {
                user = userMapper.selectById(user.getId());
            }
        }
        throw BizException.conflict("邀请码生成失败，请稍后重试");
    }
}
