package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizRefund;
import com.textbook.loop.domain.BizSettlement;
import com.textbook.loop.domain.BizMerchantMembership;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizMerchantMembershipMapper;
import com.textbook.loop.mapper.BizOrdersMapper;
import com.textbook.loop.mapper.BizSettlementMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 交易主链路的回归测试：把"靠人肉点页面才能发现"的几条不变量钉死在代码里。
 *
 * <p>覆盖：防超卖、幂等重复提交、非法状态迁移、核销码过期/错码、重复申请退款、越权读单。
 * 用 H2 内存库 + 种子数据（买家 id=2 张同学、卖家 id=3 李同学、路人 id=5 陈班长）。</p>
 *
 * <p>注意：属性在注解里覆盖成 mock，是因为本机可能存在 gitignored 的
 * application-market-local.yml（会把 identity-provider 切成 aliyun → 单测打外网）。</p>
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock"
})
@ActiveProfiles("test")
class OrderFlowTest {

    private static final long BUYER = 2L;
    private static final long SELLER = 3L;
    private static final long OUTSIDER = 5L;
    private static final long TEXTBOOK = 1L;
    private static final long COURSE = 1L;

    @Autowired
    private OrderService orderService;

    @Autowired
    private ListingService listingService;

    @Autowired
    private BizListingMapper listingMapper;

    @Autowired
    private BizOrdersMapper ordersMapper;

    @Autowired
    private BizSettlementMapper settlementMapper;

    @Autowired
    private BizMerchantMembershipMapper membershipMapper;

    /**
     * 种子卖家 id=3 同时是已审核商户，演示数据里商户 1 带一个有效会员（免服务费额度）。
     * 修复商品/订单回填 merchant_id 后，会员免服务费会真实生效，导致「阶梯服务费」用例
     * 期望的 PAID 变成 FREE。服务费用例专门验证阶梯计费与退款，先把该会员置为过期；
     * 会员自身的口径由商户模块用例覆盖。
     */
    @BeforeEach
    void expireSeedMembershipForFeeTests() {
        membershipMapper.update(null, new LambdaUpdateWrapper<BizMerchantMembership>()
                .eq(BizMerchantMembership::getMerchantId, 1L)
                .eq(BizMerchantMembership::getStatus, "ACTIVE")
                .set(BizMerchantMembership::getStatus, "EXPIRED"));
    }

    /** 发布强制 7 张照片（封面/封底/版权页/内页 1-4）。 */
    private static final List<String> SEVEN_PHOTOS = List.of(
            "demo/cover.jpg", "demo/back.jpg", "demo/pubdate.jpg",
            "demo/p1.jpg", "demo/p2.jpg", "demo/p3.jpg", "demo/p4.jpg");

    /** 每个用例现发一本书，避免用例之间互相干扰（种子商品可能被别的用例锁掉）。 */
    private BizListing freshListing() {
        BizListing l = listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal("18.00"), "LIKE_NEW",
                "单测用书：封面有轻微折痕", "梅园 3 栋 402", SEVEN_PHOTOS);
        // 新发布默认未上架，下单用例要先上架
        listingService.online(SELLER, l.getId());
        return l;
    }

    /** 卖家确认订单并支付服务费 → 买家确认地点时间，返回 WAIT_VERIFY 的订单。 */
    private BizOrders confirmAndAccept(String orderNo) {
        orderService.confirm(SELLER, orderNo, "MOCK");
        return orderService.confirmMeetChange(BUYER, orderNo);
    }

    /** 待核销阶段的货款收款：卖家发起 + 买家「已付款」+ 卖家「已收款」，核销前置闸门。 */
    private void collectPaid(String orderNo) {
        orderService.collect(SELLER, orderNo, "WECHAT");
        orderService.confirmCollect(BUYER, orderNo);
        orderService.confirmCollect(SELLER, orderNo);
    }

    private int bizCode(Runnable action) {
        BizException ex = assertThrows(BizException.class, action::run);
        return ex.getCode();
    }

    @Test
    @DisplayName("防超卖：同一本书被第二个人下单时直接失败，商品保持 LOCKED")
    void secondOrderOnSameListingIsRejected() {
        BizListing listing = freshListing();
        BizOrders first = orderService.create(BUYER, listing.getId(), null, "ut-lock-first");
        assertNotNull(first.getOrderNo());
        assertEquals("PENDING_PAY", first.getStatus());

        int code = bizCode(() -> orderService.create(BUYER, listing.getId(), null, "ut-lock-second"));
        assertEquals(40900, code);

        BizListing after = listingMapper.selectById(listing.getId());
        assertEquals("LOCKED", after.getStatus());
        assertEquals(1, ordersMapper.selectCount(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getListingId, listing.getId())));
    }

    @Test
    @DisplayName("卖家不能购买自己发布的商品：直接 40000，商品仍可被别人下单")
    void sellerCannotBuyOwnListing() {
        BizListing listing = freshListing();

        BizException ex = assertThrows(BizException.class,
                () -> orderService.create(SELLER, listing.getId(), null, "ut-self-buy"));
        assertEquals(40000, ex.getCode());
        assertTrue(ex.getMessage().contains("不能购买自己发布的商品"), ex.getMessage());

        // 商品没被锁、也没留下脏订单
        assertEquals("ON_SALE", listingMapper.selectById(listing.getId()).getStatus());
        assertEquals(0, ordersMapper.selectCount(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getListingId, listing.getId())));

        // 别人照常能买
        BizOrders buyerOrder = orderService.create(BUYER, listing.getId(), null, "ut-self-buy-2");
        assertEquals("PENDING_PAY", buyerOrder.getStatus());
    }

    @Test
    @DisplayName("幂等：同一 requestId 重复下单返回同一张订单，不会重复扣库存")
    void sameRequestIdReturnsSameOrder() {
        BizListing listing = freshListing();
        BizOrders first = orderService.create(BUYER, listing.getId(), null, "ut-idem-same");
        BizOrders second = orderService.create(BUYER, listing.getId(), null, "ut-idem-same");

        assertEquals(first.getId(), second.getId());
        assertEquals(first.getOrderNo(), second.getOrderNo());
        assertEquals(1, ordersMapper.selectCount(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getListingId, listing.getId())));
    }

    @Test
    @DisplayName("非法状态迁移：未支付的订单不能被卖家核销")
    void cannotVerifyBeforePayment() {
        BizListing listing = freshListing();
        BizOrders order = orderService.create(BUYER, listing.getId(), null, "ut-illegal-verify");

        int code = bizCode(() -> orderService.verify(SELLER, order.getOrderNo(), "123456", "ut-sign.jpg"));
        assertEquals(40900, code);
        assertEquals("PENDING_PAY", ordersMapper.selectById(order.getId()).getStatus());
    }

    @Test
    @DisplayName("货款未确认时不能核销：买家、卖家都确认后才放行")
    void verifyRequiresCollectConfirmed() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-collect-gate");
        confirmAndAccept(created.getOrderNo());
        String code = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));

        BizException ex = assertThrows(BizException.class,
                () -> orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg"));
        assertEquals(40900, ex.getCode());
        assertTrue(ex.getMessage().contains("货款"), ex.getMessage());

        // 只有买家确认「我已付款」：仍不能核销
        orderService.collect(SELLER, created.getOrderNo(), "ALIPAY");
        orderService.confirmCollect(BUYER, created.getOrderNo());
        assertEquals(40900, bizCode(() -> orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg")));

        // 卖家也确认「我已收到款」：放行
        orderService.confirmCollect(SELLER, created.getOrderNo());
        BizOrders verified = orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg");
        assertEquals("WAIT_CONFIRM", verified.getStatus());
    }

    @Test
    @DisplayName("核销码过期：把有效期改到过去，核销必须被拒")
    void expiredVerifyCodeIsRejected() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-code-expire");
        confirmAndAccept(created.getOrderNo());
        collectPaid(created.getOrderNo());

        Map<String, Object> codeView = orderService.verifyCode(created.getOrderNo(), BUYER);
        String code = String.valueOf(codeView.get("code"));
        assertEquals(6, code.length());

        // 直接把有效期改到一分钟前，模拟"买家出示后聊久了"
        ordersMapper.update(null, new LambdaUpdateWrapper<BizOrders>()
                .eq(BizOrders::getId, created.getId())
                .set(BizOrders::getVerifyExpireAt, LocalDateTime.now().minusMinutes(1)));

        BizException ex = assertThrows(BizException.class,
                () -> orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg"));
        assertEquals(40900, ex.getCode());
        assertTrue(ex.getMessage().contains("过期"), ex.getMessage());
    }

    @Test
    @DisplayName("核销码错码：卖家输入错误数字不能完成交易")
    void wrongVerifyCodeIsRejected() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-code-wrong");
        confirmAndAccept(created.getOrderNo());
        collectPaid(created.getOrderNo());
        String right = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));
        String wrong = right.equals("000000") ? "111111" : "000000";

        int code = bizCode(() -> orderService.verify(SELLER, created.getOrderNo(), wrong, "ut-sign.jpg"));
        assertEquals(40900, code);
        assertEquals("WAIT_VERIFY", ordersMapper.selectById(created.getId()).getStatus());
    }

    @Test
    @DisplayName("重复退款：已完成的订单只能提交一次售后申请")
    void completedOrderCanOnlyRefundOnce() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-refund-once");
        confirmAndAccept(created.getOrderNo());
        collectPaid(created.getOrderNo());
        String code = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));
        BizOrders done = orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg");
        assertEquals("WAIT_CONFIRM", done.getStatus());
        done = completeBoth(created.getOrderNo());
        assertEquals("COMPLETED", done.getStatus());

        orderService.applyRefund(BUYER, created.getOrderNo(), "书里有 12 页缺页", "ut-evidence.jpg",
                "REFUND_ONLY", new BigDecimal("10.00"));

        int second = bizCode(() -> orderService.applyRefund(BUYER, created.getOrderNo(),
                "再申请一次", "ut-evidence.jpg", "REFUND_ONLY", new BigDecimal("10.00")));
        assertEquals(40900, second);
    }

    @Test
    @DisplayName("平台服务费：卖家确认时按阶梯支付，结算给卖家 = 全额货款")
    void platformFeeIsCollectedOnSettlement() {
        BizListing listing = freshListing(); // 18.00 → 10-20 元档 2.00
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-fee");
        assertEquals(new BigDecimal("2.00"), created.getCommission());

        BizOrders accepted = confirmAndAccept(created.getOrderNo());
        assertEquals("WAIT_VERIFY", accepted.getStatus());
        assertEquals("PAID", accepted.getFeeStatus());
        assertEquals(new BigDecimal("2.00"), accepted.getCommission());
        collectPaid(created.getOrderNo());

        String code = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));
        BizOrders done = orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg");
        done = completeBoth(created.getOrderNo());

        assertEquals(new BigDecimal("2.00"), done.getCommission());
        BizSettlement settlement = settlementMapper.selectOne(new LambdaQueryWrapper<BizSettlement>()
                .eq(BizSettlement::getOrderId, done.getId()));
        assertNotNull(settlement);
        assertEquals("DONE", settlement.getStatus());
        assertEquals(new BigDecimal("2.00"), settlement.getCommission());
        assertEquals(new BigDecimal("18.00"), settlement.getAmount());
    }

    @Test
    @DisplayName("退款冲正：已结算订单退款后结算行变 FAILED，看板不再计这笔服务费")
    void refundReversesPlatformFee() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-fee-refund");
        confirmAndAccept(created.getOrderNo());
        collectPaid(created.getOrderNo());
        String code = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));
        BizOrders done = orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg");
        done = completeBoth(created.getOrderNo());
        assertEquals("COMPLETED", done.getStatus());

        BizRefund refund = orderService.applyRefund(BUYER, created.getOrderNo(), "书页缺失", "ut-evidence.jpg",
                "REFUND_ONLY", new BigDecimal("18.00"));
        orderService.agreeRefund(SELLER, refund.getId());
        assertEquals("REFUNDED", ordersMapper.selectById(done.getId()).getStatus());

        BizSettlement settlement = settlementMapper.selectOne(new LambdaQueryWrapper<BizSettlement>()
                .eq(BizSettlement::getOrderId, done.getId()));
        assertNotNull(settlement);
        assertEquals("FAILED", settlement.getStatus());
        // 原始服务费金额仍保留在结算行里，便于对账追溯
        assertEquals(new BigDecimal("2.00"), settlement.getCommission());
    }

    @Test
    @DisplayName("核销后双方各确认一次才完成；24 小时未确认由定时任务自动完成")
    void verifyNeedsBothSidesOrAutoComplete() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-autocomplete");
        confirmAndAccept(created.getOrderNo());
        collectPaid(created.getOrderNo());
        String code = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));
        BizOrders verified = orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg");
        assertEquals("WAIT_CONFIRM", verified.getStatus());
        assertNotNull(verified.getAutoCompleteAt());

        // 只有买家确认：还不能完成
        orderService.confirmComplete(BUYER, created.getOrderNo());
        assertEquals("WAIT_CONFIRM", ordersMapper.selectById(created.getId()).getStatus());

        // 双方都确认：完成
        orderService.confirmComplete(SELLER, created.getOrderNo());
        assertEquals("COMPLETED", ordersMapper.selectById(created.getId()).getStatus());
    }

    @Test
    @DisplayName("核销后 24 小时无人确认：定时任务自动完成并写结算")
    void autoCompleteAfterVerify() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-auto-24h");
        confirmAndAccept(created.getOrderNo());
        collectPaid(created.getOrderNo());
        String code = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));
        orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg");
        ordersMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<BizOrders>()
                .eq(BizOrders::getId, created.getId())
                .set(BizOrders::getAutoCompleteAt, LocalDateTime.now().minusMinutes(1)));

        orderService.closeExpiredOrders();

        assertEquals("COMPLETED", ordersMapper.selectById(created.getId()).getStatus());
        assertNotNull(settlementMapper.selectOne(new LambdaQueryWrapper<BizSettlement>()
                .eq(BizSettlement::getOrderId, created.getId())));
    }

    private BizOrders completeBoth(String orderNo) {
        orderService.confirmComplete(BUYER, orderNo);
        return orderService.confirmComplete(SELLER, orderNo);
    }

    @Test
    @DisplayName("越权：与订单无关的用户看不到订单详情与售后记录")
    void outsiderCannotReadOrder() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-outsider");

        int detailCode = bizCode(() -> orderService.detail(created.getOrderNo(), OUTSIDER));
        int refundCode = bizCode(() -> orderService.refunds(created.getOrderNo(), OUTSIDER));
        assertEquals(40300, detailCode);
        assertEquals(40300, refundCode);

        // 买卖双方自己看是正常的
        assertNotNull(orderService.detail(created.getOrderNo(), BUYER));
        assertNotNull(orderService.detail(created.getOrderNo(), SELLER));
    }

    @Test
    @DisplayName("阶梯服务费：8 元 1 元、15 元 2 元、25 元 3 元、50 元按 10%")
    void platformFeeUsesTieredRules() {
        BigDecimal[][] cases = {
                {new BigDecimal("8.00"), new BigDecimal("1.00")},
                {new BigDecimal("15.00"), new BigDecimal("2.00")},
                {new BigDecimal("25.00"), new BigDecimal("3.00")},
                {new BigDecimal("50.00"), new BigDecimal("5.00")}
        };
        for (BigDecimal[] c : cases) {
            BizListing l = listingService.publish(SELLER, TEXTBOOK, COURSE, c[0], "LIKE_NEW",
                    "阶梯服务费用例", "梅园", SEVEN_PHOTOS);
            listingService.online(SELLER, l.getId());
            BizOrders o = orderService.create(BUYER, l.getId(), null, "ut-tier-" + c[0]);
            assertEquals(c[1], o.getCommission(), "服务费不符：" + c[0]);
            orderService.cancel(BUYER, o.getOrderNo());
        }
    }

    @Test
    @DisplayName("只有卖家能确认订单；确认后地点时间只能改一次")
    void sellerConfirmsAndMeetCanChangeOnlyOnce() {
        BizListing listing = freshListing();
        BizOrders order = orderService.create(BUYER, listing.getId(), null, "ut-confirm-role");

        assertEquals(40300, bizCode(() -> orderService.confirm(BUYER, order.getOrderNo(), "MOCK")));
        BizOrders confirmed = orderService.confirm(SELLER, order.getOrderNo(), "MOCK");
        assertEquals("MEET_PENDING", confirmed.getStatus());
        assertEquals("PAID", confirmed.getFeeStatus());

        orderService.changeMeet(SELLER, order.getOrderNo(), "图书馆西门",
                LocalDateTime.now().plusHours(3));
        assertEquals(40900, bizCode(() -> orderService.changeMeet(SELLER, order.getOrderNo(),
                "三食堂门口", LocalDateTime.now().plusHours(4))));

        BizOrders accepted = orderService.confirmMeetChange(BUYER, order.getOrderNo());
        assertEquals("WAIT_VERIFY", accepted.getStatus());
        assertEquals("图书馆西门", accepted.getMeetPlace());
    }

    @Test
    @DisplayName("确认前取消：服务费原路退回，流水记 REFUND")
    void cancelRefundsPaidFee() {
        BizListing listing = freshListing();
        BizOrders order = orderService.create(BUYER, listing.getId(), null, "ut-cancel-fee");
        orderService.confirm(SELLER, order.getOrderNo(), "MOCK");

        BizOrders canceled = orderService.cancel(BUYER, order.getOrderNo());
        assertEquals("CLOSED", canceled.getStatus());
        assertEquals("REFUNDED", canceled.getFeeStatus());
    }

    @Test
    @DisplayName("仅退款：退款金额不能超过商品价格、拒绝退款必须填写原因并返回给买家")
    void refundAmountCapAndRejectReason() {
        BizListing listing = freshListing();
        BizOrders created = orderService.create(BUYER, listing.getId(), null, "ut-refund-cap");
        confirmAndAccept(created.getOrderNo());
        collectPaid(created.getOrderNo());
        String code = String.valueOf(orderService.verifyCode(created.getOrderNo(), BUYER).get("code"));
        orderService.verify(SELLER, created.getOrderNo(), code, "ut-sign.jpg");
        completeBoth(created.getOrderNo());

        // 金额超过商品价格（18.00）：40000
        BizException over = assertThrows(BizException.class, () -> orderService.applyRefund(BUYER,
                created.getOrderNo(), "书页缺失", "ut-evidence.jpg", "REFUND_ONLY", new BigDecimal("40.00")));
        assertEquals(40000, over.getCode());
        assertTrue(over.getMessage().contains("超过订单金额"), over.getMessage());

        // 金额与理由为空：40000
        assertEquals(40000, bizCode(() -> orderService.applyRefund(BUYER, created.getOrderNo(),
                "书页缺失", "ut-evidence.jpg", "REFUND_ONLY", null)));
        assertEquals(40000, bizCode(() -> orderService.applyRefund(BUYER, created.getOrderNo(),
                "  ", "ut-evidence.jpg", "REFUND_ONLY", new BigDecimal("10.00"))));

        // 合法申请：只退款金额 10.00 落库，类型归一为 REFUND_ONLY
        BizRefund refund = orderService.applyRefund(BUYER, created.getOrderNo(),
                "书页缺失", "ut-evidence.jpg", "REFUND_ONLY", new BigDecimal("10.00"));
        assertEquals(new BigDecimal("10.00"), refund.getAmount());
        assertEquals("REFUND_ONLY", refund.getRefundType());
        assertEquals("书页缺失", refund.getReason());
        assertEquals("REFUNDING", ordersMapper.selectById(created.getId()).getStatus());

        // 拒绝不填原因：40000
        assertEquals(40000, bizCode(() -> orderService.rejectRefund(SELLER, refund.getId(), " ")));

        // 填写原因拒绝：状态 REJECTED，原因通过 refunds() 返回给买家/卖家
        BizRefund rejected = orderService.rejectRefund(SELLER, refund.getId(), "书页完好，不符合退款条件");
        assertEquals("REJECTED", rejected.getStatus());
        assertEquals("书页完好，不符合退款条件", rejected.getRejectReason());
        assertEquals("COMPLETED", ordersMapper.selectById(created.getId()).getStatus());
        List<BizRefund> list = orderService.refunds(created.getOrderNo(), BUYER);
        assertEquals(1, list.size());
        assertEquals("书页完好，不符合退款条件", list.get(0).getRejectReason());
    }
}
