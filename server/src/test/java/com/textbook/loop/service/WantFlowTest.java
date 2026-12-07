package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.domain.BizWantDemand;
import com.textbook.loop.domain.BizWantImage;
import com.textbook.loop.mapper.BizPaymentMapper;
import com.textbook.loop.mapper.BizWantDemandMapper;
import com.textbook.loop.mapper.BizWantImageMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 求购的付费发布回归：多图选填、支付成功才公开、待支付草稿关闭时连预支付单一起关。
 *
 * <p>微信凭证在用例里显式清空，保证不会真的打微信网关；回调到账用 {@code markPaid}
 * 直接模拟，等于复现「微信通知 → 需求转 OPEN」这一段。</p>
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock",
        "app.pay-provider=mock",
        "app.wechat-mch-id=",
        "app.wechat-app-id=",
        "app.wechat-serial-no=",
        "app.wechat-api-v3-key=",
        "app.wechat-private-key-path="
})
@ActiveProfiles("test")
class WantFlowTest {

    private static final long BUYER = 2L;
    private static final long SELLER = 3L;

    @Autowired
    private WantService wantService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private BizWantDemandMapper demandMapper;

    @Autowired
    private BizWantImageMapper imageMapper;

    @Autowired
    private BizPaymentMapper paymentMapper;

    private List<String> pics(int n) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add("/api/v1/files/202612/want-" + i + ".jpg");
        }
        return list;
    }

    @Test
    @DisplayName("带图发布（mock 支付）：立即开放、图片落库、按册计费")
    void publishWithImages() {
        Map<String, Object> res = wantService.publish(BUYER, 0L, "单测求购-带图",
                new BigDecimal("10"), new BigDecimal("20"), 3, "要无笔记", pics(2), "MOCK");
        Map<String, Object> demand = (Map<String, Object>) res.get("demand");
        long id = ((Number) demand.get("id")).longValue();

        assertEquals("OPEN", demand.get("status"));
        assertEquals(new BigDecimal("6.00"), new BigDecimal(String.valueOf(res.get("fee"))));
        assertFalse((Boolean) res.get("needPay"), "mock 通道下单即已支付，不该弹二维码");

        List<BizWantImage> images = imageMapper.selectList(new LambdaQueryWrapper<BizWantImage>()
                .eq(BizWantImage::getDemandId, id).orderByAsc(BizWantImage::getSortNo));
        assertEquals(2, images.size());
        assertEquals("/api/v1/files/202612/want-0.jpg", images.get(0).getUrl());
        assertEquals(0, images.get(0).getSortNo());

        Map<String, Object> view = wantService.list(BUYER, 1L, 1, 50).records().stream()
                .filter(x -> ((Number) x.get("id")).longValue() == id).findFirst().orElse(null);
        assertNotNull(view, "本校广场应该能看到刚发布的求购");
        assertEquals("PAID", view.get("payStatus"));
    }

    @Test
    @DisplayName("不传图也能发布：图片字段为空数组，不报错")
    void publishWithoutImages() {
        Map<String, Object> res = wantService.publish(BUYER, 0L, "单测求购-无图",
                BigDecimal.ZERO, BigDecimal.ZERO, 1, "", null, "MOCK");
        Map<String, Object> demand = (Map<String, Object>) res.get("demand");
        assertEquals("OPEN", demand.get("status"));
        assertEquals(List.of(), demand.get("images"));
        assertEquals(new BigDecimal("2.00"), new BigDecimal(String.valueOf(res.get("fee"))));
    }

    @Test
    @DisplayName("图片不限张数：10 张全部落库，ISBN/成色/视频/截止时间一起保存")
    void unlimitedImages() {
        LocalDateTime expire = LocalDateTime.now().plusDays(10).withNano(0);
        Map<String, Object> res = wantService.publish(BUYER, 0L, "9787040396638", "单测求购-多图",
                new BigDecimal("10"), new BigDecimal("20"), 2, "LIKE_NEW", "要无笔记",
                "/api/v1/files/202612/want-v.mp4", expire, pics(10), "MOCK");
        Map<String, Object> demand = (Map<String, Object>) res.get("demand");
        long id = ((Number) demand.get("id")).longValue();

        assertEquals("OPEN", demand.get("status"));
        assertEquals("9787040396638", demand.get("isbn"));
        assertEquals("LIKE_NEW", demand.get("conditionLevel"));
        assertEquals("/api/v1/files/202612/want-v.mp4", demand.get("videoUrl"));
        assertEquals(expire, demand.get("expireAt"));

        List<BizWantImage> images = imageMapper.selectList(new LambdaQueryWrapper<BizWantImage>()
                .eq(BizWantImage::getDemandId, id).orderByAsc(BizWantImage::getSortNo));
        assertEquals(10, images.size(), "图片张数不再设上限");
        assertEquals(9, images.get(9).getSortNo());
    }

    @Test
    @DisplayName("到期自动关闭：过期的 OPEN 需求被扫描置 CLOSED")
    void sweepClosesExpiredDemand() {
        BizWantDemand d = new BizWantDemand();
        d.setBuyerId(BUYER);
        d.setSchoolId(1L);
        d.setTextbookId(0L);
        d.setTitle("单测求购-已过期");
        d.setPriceMin(BigDecimal.ONE);
        d.setPriceMax(BigDecimal.TEN);
        d.setQuantity(1);
        d.setStatus("OPEN");
        d.setNote("");
        d.setExpireAt(LocalDateTime.now().minusHours(2));
        d.setRemindAt(LocalDateTime.now().minusDays(1));
        d.setReminded(1);
        demandMapper.insert(d);

        wantService.sweepExpired();

        assertEquals("CLOSED", demandMapper.selectById(d.getId()).getStatus());
    }

    @Test
    @DisplayName("到期前提醒：进入提醒窗口只提醒一次，需求仍是 OPEN")
    void sweepRemindsBeforeExpire() {
        BizWantDemand d = new BizWantDemand();
        d.setBuyerId(BUYER);
        d.setSchoolId(1L);
        d.setTextbookId(0L);
        d.setTitle("单测求购-即将到期");
        d.setPriceMin(BigDecimal.ONE);
        d.setPriceMax(BigDecimal.TEN);
        d.setQuantity(1);
        d.setStatus("OPEN");
        d.setNote("");
        d.setExpireAt(LocalDateTime.now().plusHours(12).withNano(0));
        d.setRemindAt(LocalDateTime.now().minusMinutes(1));
        d.setReminded(0);
        demandMapper.insert(d);

        wantService.sweepExpired();

        BizWantDemand after = demandMapper.selectById(d.getId());
        assertEquals("OPEN", after.getStatus(), "未到期不能关闭");
        assertEquals(1, after.getReminded(), "提醒标记只置一次");
    }

    @Test
    @DisplayName("微信回调到账后待支付需求才转 OPEN")
    void paidByNotifyOpensDemand() {
        BizWantDemand d = new BizWantDemand();
        d.setBuyerId(BUYER);
        d.setSchoolId(1L);
        d.setTextbookId(0L);
        d.setTitle("单测求购-待支付");
        d.setPriceMin(BigDecimal.ONE);
        d.setPriceMax(BigDecimal.TEN);
        d.setQuantity(1);
        d.setStatus("PENDING_PAY");
        d.setNote("");
        demandMapper.insert(d);

        BizPayment p = new BizPayment();
        p.setPayNo("PAYWANTTEST0001");
        p.setOrderId(d.getId());
        p.setOrderNo("");
        p.setUserId(BUYER);
        p.setScene("WANT");
        p.setChannel("WECHAT");
        p.setAmount(new BigDecimal("2.00"));
        p.setStatus("CREATED");
        p.setTradeNo("");
        p.setPayUrl("weixin://wxpay/bizpayurl?pr=test");
        paymentMapper.insert(p);

        // 支付前广场看不到（list 只查 OPEN）
        boolean visible = wantService.list(BUYER, 1L, 1, 50).records().stream()
                .anyMatch(x -> ((Number) x.get("id")).longValue() == d.getId());
        assertFalse(visible, "未支付的需求不能出现在广场");

        paymentService.markPaid("PAYWANTTEST0001", "WXTX0001", LocalDateTime.now());

        assertEquals("OPEN", demandMapper.selectById(d.getId()).getStatus());
        assertEquals("PAID", paymentService.byNo("PAYWANTTEST0001").getStatus());
    }

    @Test
    @DisplayName("关闭待支付草稿：需求置 CLOSED 且预支付单置 FAILED")
    void closePendingDraft() {
        BizWantDemand d = new BizWantDemand();
        d.setBuyerId(SELLER);
        d.setSchoolId(1L);
        d.setTextbookId(0L);
        d.setTitle("单测求购-关闭草稿");
        d.setPriceMin(BigDecimal.ONE);
        d.setPriceMax(BigDecimal.ONE);
        d.setQuantity(1);
        d.setStatus("PENDING_PAY");
        d.setNote("");
        demandMapper.insert(d);

        BizPayment p = new BizPayment();
        p.setPayNo("PAYWANTTEST0002");
        p.setOrderId(d.getId());
        p.setOrderNo("");
        p.setUserId(SELLER);
        p.setScene("WANT");
        p.setChannel("WECHAT");
        p.setAmount(new BigDecimal("2.00"));
        p.setStatus("CREATED");
        p.setTradeNo("");
        p.setPayUrl("weixin://wxpay/bizpayurl?pr=test2");
        paymentMapper.insert(p);

        wantService.close(SELLER, d.getId());

        assertEquals("CLOSED", demandMapper.selectById(d.getId()).getStatus());
        assertEquals("FAILED", paymentService.byNo("PAYWANTTEST0002").getStatus());
    }
}
