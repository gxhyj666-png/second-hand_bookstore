package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.BizCommission;
import com.textbook.loop.domain.BizPromotion;
import com.textbook.loop.domain.BizPromotionReward;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizCommissionMapper;
import com.textbook.loop.mapper.BizPromotionMapper;
import com.textbook.loop.mapper.BizPromotionRewardMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 运营推广链路的回归测试：推广码查询 / 绑定规则 / 提成结算。
 *
 * <p>种子数据：赵运营（13800000006，推广码 YUN001）已有下线买家 id=2；
 * 其余种子用户（卖家 3、路人 5）没有推广关系，用于验证绑定。</p>
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock"
})
@ActiveProfiles("test")
class OperatorFlowTest {

    @Autowired
    private OperatorService operatorService;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private BizCommissionMapper commissionMapper;

    @Autowired
    private BizPromotionRewardMapper rewardMapper;

    @Autowired
    private BizPromotionMapper promotionMapper;

    private static final long BUYER = 2L;
    private static final long SELLER = 3L;
    private static final long OUTSIDER = 5L;
    /** 只给「拉新奖励」用例用的路人，避免和其他用例的绑定关系互相影响。 */
    private static final long NEWCOMER = 4L;

    private Long operatorId() {
        SysUser u = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getPromoCode, "YUN001").last("limit 1"));
        assertNotNull(u, "种子数据里应有推广码 YUN001 的运营");
        return u.getId();
    }

    private int bizCode(Runnable action) {
        BizException ex = assertThrows(BizException.class, action::run);
        return ex.getCode();
    }

    @Test
    @DisplayName("推广码可公开查询：YUN001 指向赵运营，乱码 40400")
    void lookupByCodeReturnsPromoter() {
        Map<String, Object> info = operatorService.lookupByCode("yun001");
        assertEquals(true, info.get("valid"));
        assertEquals("YUN001", info.get("promoCode"));
        assertEquals("赵运营", info.get("promoterNickname"));

        assertEquals(40400, bizCode(() -> operatorService.lookupByCode("NOPE99")));
        assertEquals(40000, bizCode(() -> operatorService.lookupByCode("  ")));
    }

    @Test
    @DisplayName("绑定推广关系：只能绑一次，不能绑自己，无效码 40400")
    void bindRejectsRepeatSelfAndInvalid() {
        Long opId = operatorId();

        Map<String, Object> bound = operatorService.bind(OUTSIDER, "yun001");
        assertEquals(opId, bound.get("promoterId"));
        assertEquals("赵运营", bound.get("promoterNickname"));

        assertEquals(40900, bizCode(() -> operatorService.bind(OUTSIDER, "YUN001")));

        assertEquals(40400, bizCode(() -> operatorService.bind(SELLER, "BADCODE")));

        assertEquals(40900, bizCode(() -> operatorService.bind(opId, "YUN001")));
    }

    @Test
    @DisplayName("推广关系查询：已绑返回推广员，未绑 bound=false")
    void mineReturnsBoundPromoter() {
        Map<String, Object> buyer = operatorService.mine(BUYER);
        assertEquals(true, buyer.get("bound"));
        assertEquals("YUN001", buyer.get("promoCode"));
        assertEquals("赵运营", buyer.get("promoterNickname"));

        Map<String, Object> seller = operatorService.mine(SELLER);
        assertFalse(Boolean.TRUE.equals(seller.get("bound")));
    }

    @Test
    @DisplayName("提成结算：PENDING 全部置 SETTLED 并记录结算时间，重复结算 40900")
    void settlePendingMarksCommissionsSettled() {
        Long opId = operatorId();
        // 先清掉上一条用例可能留下的待结算，避免金额互相影响
        commissionMapper.delete(new LambdaQueryWrapper<BizCommission>()
                .eq(BizCommission::getPromoterId, opId));
        rewardMapper.delete(new LambdaQueryWrapper<BizPromotionReward>()
                .eq(BizPromotionReward::getPromoterId, opId));

        insertCommission(opId, 9001L, "1.50");
        insertCommission(opId, 9002L, "0.25");
        insertReward(opId, 9001L, "0.30");

        Map<String, Object> res = operatorService.settlePending(opId);
        assertEquals(2, res.get("settled"));
        assertEquals(0, new BigDecimal("1.75").compareTo((BigDecimal) res.get("amount")));
        assertEquals(1, res.get("rewardSettled"));
        assertEquals(0, new BigDecimal("0.30").compareTo((BigDecimal) res.get("rewardAmount")));
        assertEquals(0, new BigDecimal("2.05").compareTo((BigDecimal) res.get("totalAmount")));

        List<BizPromotionReward> rewardRows = rewardMapper.selectList(new LambdaQueryWrapper<BizPromotionReward>()
                .eq(BizPromotionReward::getPromoterId, opId));
        assertEquals(1, rewardRows.size());
        assertEquals("SETTLED", rewardRows.get(0).getStatus());
        assertNotNull(rewardRows.get(0).getSettleAt());

        List<BizCommission> rows = commissionMapper.selectList(new LambdaQueryWrapper<BizCommission>()
                .eq(BizCommission::getPromoterId, opId));
        assertEquals(2, rows.size());
        for (BizCommission c : rows) {
            assertEquals("SETTLED", c.getStatus());
            assertNotNull(c.getSettleAt());
        }

        assertEquals(40900, bizCode(() -> operatorService.settlePending(opId)));
        assertEquals(40400, bizCode(() -> operatorService.settlePending(999999L)));
    }

    @Test
    @DisplayName("拉新奖励：凭推广链接绑定即计 0.1 元，重复绑定不重复计")
    void bindGrantsSignupRewardOnce() {
        Long opId = operatorId();
        promotionMapper.delete(new LambdaQueryWrapper<BizPromotion>()
                .eq(BizPromotion::getInviteeId, NEWCOMER));
        rewardMapper.delete(new LambdaQueryWrapper<BizPromotionReward>()
                .eq(BizPromotionReward::getPromoterId, opId));

        operatorService.bind(NEWCOMER, "yun001");

        Map<String, Object> overview = operatorService.overview(opId);
        assertEquals(0, new BigDecimal("0.10").compareTo((BigDecimal) overview.get("rewardTotal")));
        assertEquals(0, new BigDecimal("0.10").compareTo((BigDecimal) overview.get("rewardPending")));

        List<BizPromotionReward> rows = rewardMapper.selectList(new LambdaQueryWrapper<BizPromotionReward>()
                .eq(BizPromotionReward::getPromoterId, opId)
                .eq(BizPromotionReward::getInviteeId, NEWCOMER));
        assertEquals(1, rows.size());
        assertEquals("SIGNUP", rows.get(0).getRewardType());
        assertEquals("PENDING", rows.get(0).getStatus());

        // 同一个人再绑一次是被拒绝的，奖励也不会变两条
        assertEquals(40900, bizCode(() -> operatorService.bind(NEWCOMER, "YUN001")));
        assertEquals(1, rewardMapper.selectCount(new LambdaQueryWrapper<BizPromotionReward>()
                .eq(BizPromotionReward::getInviteeId, NEWCOMER)).intValue());
    }

    @Test
    @DisplayName("收入趋势：按周/按月分桶，金额与明细一致，参数有上限")
    void earningsBucketsByWeekAndMonth() {
        Long opId = operatorId();
        Map<String, Object> before = operatorService.earnings(opId, "week", 0);
        BigDecimal baseCommission = (BigDecimal) totalsOf(before).get("commission");

        insertCommission(opId, 990001L, "0.42");
        insertReward(opId, 990001L, "0.10");

        Map<String, Object> week = operatorService.earnings(opId, "week", 0);
        assertEquals("week", week.get("granularity"));
        assertEquals(8, ((List<?>) week.get("buckets")).size());
        Map<String, Object> totals = totalsOf(week);
        BigDecimal commission = (BigDecimal) totals.get("commission");
        BigDecimal reward = (BigDecimal) totals.get("reward");
        assertEquals(0, baseCommission.add(new BigDecimal("0.42")).compareTo(commission));
        assertTrue(reward.compareTo(new BigDecimal("0.10")) >= 0);
        assertEquals(0, commission.add(reward).compareTo((BigDecimal) totals.get("total")));

        // 桶内金额加起来必须等于汇总，避免分桶边界把某一笔吞掉
        BigDecimal bucketSum = BigDecimal.ZERO;
        for (Object item : (List<?>) week.get("buckets")) {
            bucketSum = bucketSum.add((BigDecimal) ((Map<?, ?>) item).get("total"));
        }
        assertEquals(0, bucketSum.compareTo((BigDecimal) totals.get("total")));

        Map<String, Object> month = operatorService.earnings(opId, "month", 3);
        assertEquals("month", month.get("granularity"));
        assertEquals(3, ((List<?>) month.get("buckets")).size());

        // 周默认 8、月默认 12，上限一律 26；granularity 非法按周
        assertEquals(8, ((List<?>) operatorService.earnings(opId, null, -1).get("buckets")).size());
        assertEquals(12, ((List<?>) operatorService.earnings(opId, "month", 0).get("buckets")).size());
        assertEquals(26, ((List<?>) operatorService.earnings(opId, "week", 100).get("buckets")).size());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> totalsOf(Map<String, Object> earnings) {
        return (Map<String, Object>) earnings.get("totals");
    }

    private void insertReward(Long promoterId, Long inviteeId, String amount) {
        BizPromotionReward r = new BizPromotionReward();
        r.setPromoterId(promoterId);
        r.setInviteeId(inviteeId);
        r.setRewardType("SIGNUP");
        r.setAmount(new BigDecimal(amount));
        r.setStatus("PENDING");
        rewardMapper.insert(r);
        assertTrue(r.getId() != null && r.getId() > 0);
    }

    private void insertCommission(Long promoterId, Long orderId, String amount) {
        BizCommission c = new BizCommission();
        c.setPromoterId(promoterId);
        c.setOrderId(orderId);
        c.setOrderNo("UT" + orderId);
        c.setOrderAmount(new BigDecimal("18.00"));
        c.setRate(new BigDecimal("0.0100"));
        c.setAmount(new BigDecimal(amount));
        c.setStatus("PENDING");
        commissionMapper.insert(c);
        assertTrue(c.getId() != null && c.getId() > 0);
    }
}
