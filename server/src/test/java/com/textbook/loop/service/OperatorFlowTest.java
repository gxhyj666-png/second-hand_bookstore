package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.BizCommission;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizCommissionMapper;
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

    private static final long BUYER = 2L;
    private static final long SELLER = 3L;
    private static final long OUTSIDER = 5L;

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

        insertCommission(opId, 9001L, "1.50");
        insertCommission(opId, 9002L, "0.25");

        Map<String, Object> res = operatorService.settlePending(opId);
        assertEquals(2, res.get("settled"));
        assertEquals(0, new BigDecimal("1.75").compareTo((BigDecimal) res.get("amount")));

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
