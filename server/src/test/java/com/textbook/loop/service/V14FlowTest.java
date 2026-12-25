package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizMerchantMembership;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizPromotion;
import com.textbook.loop.domain.BizWantDemand;
import com.textbook.loop.domain.MsgNotice;
import com.textbook.loop.domain.SysCategory;
import com.textbook.loop.domain.SysContentAudit;
import com.textbook.loop.domain.SysGrade;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizMerchantMembershipMapper;
import com.textbook.loop.mapper.BizMessageMapper;
import com.textbook.loop.mapper.BizPromotionMapper;
import com.textbook.loop.mapper.MsgNoticeMapper;
import com.textbook.loop.mapper.SysCategoryMapper;
import com.textbook.loop.mapper.SysContentAuditMapper;
import com.textbook.loop.mapper.SysGradeMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.4 后端接口回归：私信风控、基础数据、教务、运营、商户看板、检索排序。
 * 求购免费发布/加急置顶的口径由 {@link WantFlowTest} 覆盖。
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
class V14FlowTest {

    private static final long ADMIN = 1L;
    private static final long BUYER = 2L;
    private static final long SELLER = 3L;
    private static final long OTHER = 4L;
    private static final long TEXTBOOK = 1L;
    private static final long COURSE = 1L;
    private static final List<String> PHOTOS = List.of(
            "demo/cover.jpg", "demo/back.jpg", "demo/pubdate.jpg",
            "demo/p1.jpg", "demo/p2.jpg", "demo/p3.jpg", "demo/p4.jpg");

    @Autowired
    private TradeRiskService tradeRiskService;
    @Autowired
    private ExtraTradeService extraTradeService;
    @Autowired
    private AdminService adminService;
    @Autowired
    private BaseDataService baseDataService;
    @Autowired
    private AcademicService academicService;
    @Autowired
    private OperatorService operatorService;
    @Autowired
    private MerchantService merchantService;
    @Autowired
    private ListingService listingService;
    @Autowired
    private OrderService orderService;
    @Autowired
    private SchoolService schoolService;

    @Autowired
    private SysUserMapper userMapper;
    @Autowired
    private SysContentAuditMapper auditMapper;
    @Autowired
    private MsgNoticeMapper noticeMapper;
    @Autowired
    private BizMessageMapper messageMapper;
    @Autowired
    private BizListingMapper listingMapper;
    @Autowired
    private SysCategoryMapper categoryMapper;
    @Autowired
    private SysGradeMapper gradeMapper;
    @Autowired
    private SysSchoolMapper schoolMapper;
    @Autowired
    private BizPromotionMapper promotionMapper;
    @Autowired
    private BizMerchantMembershipMapper membershipMapper;

    @BeforeEach
    void expireSeedMembership() {
        membershipMapper.update(null, new LambdaUpdateWrapper<BizMerchantMembership>()
                .eq(BizMerchantMembership::getMerchantId, 1L)
                .eq(BizMerchantMembership::getStatus, "ACTIVE")
                .set(BizMerchantMembership::getStatus, "EXPIRED"));
    }

    private BizListing freshListing(String condition) {
        BizListing l = listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal("18.00"), condition,
                "单测用书：v14", "梅园 3 栋 402", PHOTOS);
        listingService.online(SELLER, l.getId());
        return l;
    }

    private long userIdByPhone(String phone) {
        SysUser u = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getPhone, phone)
                .last("limit 1"));
        assertNotNull(u, "种子账号不存在：" + phone);
        return u.getId();
    }

    // ------------------------------------------------------------------ 私信风控

    @Test
    @DisplayName("风控规则：手机号/微信号脱敏判 HIGH，规避话术无账号判 MID，普通内容 LOW")
    void riskRules() {
        TradeRiskService.RiskResult r1 = tradeRiskService.analyze("加我微信 abc12345，手机 138 0013 8000");
        assertEquals("HIGH", r1.riskLevel);
        assertEquals("PHONE", r1.riskType);
        assertFalse(r1.content.contains("13800138000"));
        assertFalse(r1.content.contains("138 0013 8000"));
        assertTrue(r1.content.contains("138****8000"), r1.content);
        assertTrue(r1.content.contains("[联系方式已屏蔽]"), r1.content);
        assertFalse(r1.content.contains("abc12345"));

        TradeRiskService.RiskResult r2 = tradeRiskService.analyze("我们线下交易吧");
        assertEquals("MID", r2.riskLevel);
        assertEquals("CONTACT", r2.riskType);

        TradeRiskService.RiskResult r3 = tradeRiskService.analyze("好的，明天图书馆门口见");
        assertEquals("LOW", r3.riskLevel);
        assertEquals("好的，明天图书馆门口见", r3.content);
    }

    @Test
    @DisplayName("私信发送：TEXT 脱敏 + riskLevel/riskType 落库 + 写 MESSAGE 审计 + 双方收交易安全提醒")
    void sendTextTriggersRisk() {
        var conv = extraTradeService.openConversation(OTHER, 1L);
        String raw = "加我微信 abc12345，电话 138 0013 8000";
        var msg = extraTradeService.send(OTHER, conv.getId(), "TEXT", raw, null);

        assertEquals("HIGH", msg.getRiskLevel());
        assertNotNull(msg.getRiskType());
        assertTrue(msg.getContent().contains("138****8000"), msg.getContent());
        assertTrue(msg.getContent().contains("[联系方式已屏蔽]"), msg.getContent());
        assertFalse(msg.getContent().contains("abc12345"));

        List<com.textbook.loop.domain.BizMessage> list = extraTradeService.messages(OTHER, conv.getId(), null);
        assertTrue(list.stream().anyMatch(m -> m.getId().equals(msg.getId())
                && "HIGH".equals(m.getRiskLevel())), "messages() 应带 riskLevel");

        List<SysContentAudit> audits = auditMapper.selectList(new LambdaQueryWrapper<SysContentAudit>()
                .eq(SysContentAudit::getBizType, "MESSAGE").eq(SysContentAudit::getBizId, msg.getId()));
        assertEquals(1, audits.size());
        SysContentAudit a = audits.get(0);
        assertEquals("REVIEW", a.getStatus());
        assertEquals(OTHER, a.getUserId());
        assertEquals(raw, a.getContent(), "审计里保存脱敏前原文");
        assertTrue(a.getReason() != null && a.getReason().contains("私信风控"), a.getReason());

        List<MsgNotice> notices = noticeMapper.selectList(new LambdaQueryWrapper<MsgNotice>()
                .eq(MsgNotice::getTitle, "交易安全提醒").eq(MsgNotice::getRefId, msg.getId()));
        assertTrue(notices.size() >= 2, "会话双方各收到一条提醒");
        assertTrue(notices.stream().anyMatch(n -> n.getContent().contains("私下交易无维权凭据")));

        // 卡片消息不走内容风控，内容原样保留
        var card = extraTradeService.send(OTHER, conv.getId(), "LISTING_CARD", "查看商品", "{\"listingId\":1}");
        assertEquals("LOW", card.getRiskLevel());
        assertEquals("查看商品", card.getContent());
    }

    @Test
    @DisplayName("私信审核：驳回 → REJECT + 发送者打逃单嫌疑 risk_flag + 双方收私下交易风险提示；通过 → PASS")
    void reviewMessageAudit() {
        long sender = userIdByPhone("13800000004");
        var conv = extraTradeService.openConversation(sender, 1L);
        var msg1 = extraTradeService.send(sender, conv.getId(), "TEXT", "脱离平台转账吧", null);
        SysContentAudit a1 = auditMapper.selectOne(new LambdaQueryWrapper<SysContentAudit>()
                .eq(SysContentAudit::getBizType, "MESSAGE").eq(SysContentAudit::getBizId, msg1.getId())
                .last("limit 1"));
        assertNotNull(a1);

        adminService.reviewAudit(ADMIN, a1.getId(), false, "要求加微信");
        SysContentAudit after = auditMapper.selectById(a1.getId());
        assertEquals("REJECT", after.getStatus());
        SysUser u = userMapper.selectById(sender);
        assertEquals(1, u.getRiskFlag());
        assertTrue(u.getRiskReason().startsWith("私信引流/私下交易："), u.getRiskReason());
        assertNotNull(u.getRiskAt());
        List<MsgNotice> notices = noticeMapper.selectList(new LambdaQueryWrapper<MsgNotice>()
                .eq(MsgNotice::getTitle, "私下交易风险提示").eq(MsgNotice::getRefId, msg1.getId()));
        assertTrue(notices.size() >= 2, "会话双方应各收到私下交易风险提示");
        assertTrue(notices.stream().anyMatch(n -> n.getContent().contains("已标记逃单嫌疑")));

        // 同一发送者再发一条并通过审核
        var msg2 = extraTradeService.send(sender, conv.getId(), "TEXT", "线下聊聊", null);
        SysContentAudit a2 = auditMapper.selectOne(new LambdaQueryWrapper<SysContentAudit>()
                .eq(SysContentAudit::getBizType, "MESSAGE").eq(SysContentAudit::getBizId, msg2.getId())
                .last("limit 1"));
        assertNotNull(a2);
        adminService.reviewAudit(ADMIN, a2.getId(), true, "");
        assertEquals("PASS", auditMapper.selectById(a2.getId()).getStatus());

        // 清理：取消标记
        adminService.flagRiskUser(ADMIN, sender, false, "", false);
    }

    @Test
    @DisplayName("风控标记：hideListings=true 下架该用户全部 ON_SALE 商品并写 reject_reason；取消标记后清零")
    void flagRiskUserHidesListings() {
        long outsider = 5L;
        BizListing l = listingService.publish(outsider, TEXTBOOK, COURSE, new BigDecimal("9.00"), "GOOD",
                "单测风控隐藏", "梅园 3 栋 402", PHOTOS);
        listingService.online(outsider, l.getId());

        Map<String, Object> res = adminService.flagRiskUser(ADMIN, outsider, true, "逃单嫌疑", true);
        assertEquals(1, res.get("riskFlag"));
        BizListing after = listingMapper.selectById(l.getId());
        assertEquals("OFFLINE", after.getStatus());
        assertEquals("风控隐藏：涉嫌私下交易", after.getRejectReason());
        assertEquals(1, userMapper.selectById(outsider).getRiskFlag());

        adminService.flagRiskUser(ADMIN, outsider, false, "", false);
        assertEquals(0, userMapper.selectById(outsider).getRiskFlag());
        assertEquals("", userMapper.selectById(outsider).getRiskReason());

        Map<String, Object> overview = adminService.riskOverview();
        assertTrue(overview.containsKey("flaggedUsers"));
        assertTrue(overview.containsKey("frozenUsers"));
        assertTrue(overview.containsKey("pendingAudits"));
        assertTrue(overview.containsKey("pendingMessageAudits"));

        PageResult<Map<String, Object>> flagged = adminService.riskUsers("13800000005", true, 1, 10);
        assertNotNull(flagged.records());
    }

    // ------------------------------------------------------------------ 基础数据

    @Test
    @DisplayName("基础数据：类别新增/编辑/重名/软删；年级按学校；学校 CRUD 与公开接口新字段")
    void baseDataCrud() {
        String suffix = String.valueOf(System.nanoTime());
        String catName = "单测类别" + suffix;
        Map<String, Object> cat = baseDataService.saveCategory(null, catName, 50, "ENABLED");
        long catId = ((Number) cat.get("id")).longValue();
        assertTrue(baseDataService.publicCategories().stream().anyMatch(c -> catName.equals(c.get("name"))));
        // 重名 40900
        assertEquals(40900, assertThrows(BizException.class,
                () -> baseDataService.saveCategory(null, catName, 1, "ENABLED")).getCode());
        baseDataService.saveCategory(catId, catName, 51, "DISABLED");
        assertFalse(baseDataService.publicCategories().stream().anyMatch(c -> catName.equals(c.get("name"))),
                "禁用类别公开接口不可见");
        assertTrue(baseDataService.adminCategories().stream().anyMatch(c -> catName.equals(c.get("name"))));
        baseDataService.deleteCategory(catId);
        assertTrue(categoryMapper.selectList(new LambdaQueryWrapper<SysCategory>()
                .eq(SysCategory::getId, catId)).isEmpty(), "软删后查不到");
        assertTrue(categoryMapper.selectCount(new LambdaQueryWrapper<>()) >= 6, "应保留种子类别");

        // 年级
        String gradeName = "单测年级" + suffix;
        Map<String, Object> g = baseDataService.saveGrade(null, 0L, gradeName, 60, null);
        long gid = ((Number) g.get("id")).longValue();
        assertEquals(40900, assertThrows(BizException.class,
                () -> baseDataService.saveGrade(null, 0L, gradeName, 1, null)).getCode());
        baseDataService.deleteGrade(gid);
        assertTrue(gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>().eq(SysGrade::getId, gid)).isEmpty());

        // 学校
        String schoolName = "单测学校" + suffix;
        Map<String, Object> school = baseDataService.saveSchool(null, schoolName, "深圳市", "宝安区", "广东省",
                new BigDecimal("22.555"), new BigDecimal("113.883"), "本科一批", "UNDERGRADUATE", "综合",
                12000, "ENABLED", "学校简介" + suffix, "张校长", "宝安大道 1 号");
        long sid = ((Number) school.get("id")).longValue();
        assertEquals("张校长", school.get("president"));

        // 公开接口返回 intro/president/address
        Map<String, Object> pub = schoolService.list(null, null).stream()
                .filter(r -> String.valueOf(r.get("id")).equals(String.valueOf(sid))).findFirst().orElse(null);
        assertNotNull(pub);
        assertEquals("学校简介" + suffix, pub.get("intro"));
        assertEquals("张校长", pub.get("president"));
        assertEquals("宝安大道 1 号", pub.get("address"));
        Map<String, Object> detail = schoolService.detail(sid);
        assertEquals("张校长", detail.get("president"));
        assertTrue(detail.containsKey("intro"));
        assertTrue(detail.containsKey("address"));

        // 编辑时 null 字段保持原值
        baseDataService.saveSchool(sid, null, null, null, null, null, null, null, null, null, null,
                null, "新简介", null, null);
        SysSchool edited = schoolMapper.selectById(sid);
        assertEquals(schoolName, edited.getName());
        assertEquals("新简介", edited.getIntro());
        assertEquals("张校长", edited.getPresident());
        assertEquals("宝安大道 1 号", edited.getAddress());

        // 重名 40900
        assertEquals(40900, assertThrows(BizException.class,
                () -> baseDataService.saveSchool(null, schoolName, "深圳市", "宝安区", "广东省",
                        null, null, "", "", "", null, "ENABLED", "", "", "")).getCode());

        // 软删后公开列表查不到
        baseDataService.deleteSchool(sid);
        assertTrue(schoolService.list(null, null).stream()
                .noneMatch(r -> String.valueOf(r.get("id")).equals(String.valueOf(sid))));
        assertEquals(40400, assertThrows(BizException.class, () -> schoolService.detail(sid)).getCode());
    }

    // ------------------------------------------------------------------ 教务端

    @Test
    @DisplayName("教务端：本校学校读写、年级（平台通用只读、本校可增改删）、财务按月分桶")
    void academicFlows() {
        long academic = userIdByPhone("13800000007");
        Map<String, Object> school = academicService.school(academic, null);
        assertEquals(1L, ((Number) school.get("id")).longValue());
        assertTrue(school.containsKey("intro"));
        assertTrue(school.containsKey("president"));
        assertTrue(school.containsKey("address"));
        assertTrue(school.containsKey("studentNum"));
        // 空值保持原值
        Object oldIntro = school.get("intro");
        Map<String, Object> updated = academicService.updateSchool(academic, null, "", "", null, "");
        assertEquals(oldIntro == null ? "" : oldIntro, updated.get("intro"));

        List<Map<String, Object>> grades = academicService.grades(academic, null);
        assertTrue(grades.size() >= 5, "应包含 5 条平台通用年级");
        Map<String, Object> platform = grades.stream()
                .filter(x -> Boolean.FALSE.equals(x.get("own"))).findFirst().orElse(null);
        assertNotNull(platform, "平台通用年级 own=false");
        long platformId = ((Number) platform.get("id")).longValue();
        BizException ex1 = assertThrows(BizException.class,
                () -> academicService.updateGrade(academic, null, platformId, "改名", null, null));
        assertTrue(ex1.getCode() == 40400 || ex1.getCode() == 40300, "平台通用年级不可改：" + ex1.getCode());
        BizException ex2 = assertThrows(BizException.class,
                () -> academicService.deleteGrade(academic, null, platformId));
        assertTrue(ex2.getCode() == 40400 || ex2.getCode() == 40300);

        String name = "本校年级" + System.nanoTime();
        Map<String, Object> created = academicService.addGrade(academic, null, name, 5);
        long gid = ((Number) created.get("id")).longValue();
        assertEquals(1L, ((Number) created.get("schoolId")).longValue());
        assertEquals(40900, assertThrows(BizException.class,
                () -> academicService.addGrade(academic, null, name, 6)).getCode());
        academicService.updateGrade(academic, null, gid, name + "改", 7, "DISABLED");
        assertEquals(name + "改", gradeMapper.selectById(gid).getName());
        academicService.deleteGrade(academic, null, gid);
        assertNull(gradeMapper.selectById(gid));

        // 财务：造一笔有效订单（MEET_PENDING）
        BizListing l = freshListing("LIKE_NEW");
        BizOrders o = orderService.create(BUYER, l.getId(), null, "ut-v14-fin-" + System.nanoTime());
        orderService.confirm(SELLER, o.getOrderNo(), "MOCK");
        Map<String, Object> fin = academicService.finance(academic, null, 6);
        assertEquals(1L, ((Number) fin.get("schoolId")).longValue());
        assertTrue(fin.containsKey("schoolName"));
        Map<?, ?> totals = (Map<?, ?>) fin.get("totals");
        for (String k : List.of("orderCount", "paidOrderCount", "gmv", "commission", "refundAmount", "net")) {
            assertTrue(totals.containsKey(k), "totals 缺少 " + k);
        }
        assertTrue(((Number) totals.get("orderCount")).longValue() >= 1);
        assertTrue(new BigDecimal(String.valueOf(totals.get("gmv"))).compareTo(new BigDecimal("18.00")) >= 0);
        List<Map<String, Object>> buckets = (List<Map<String, Object>>) fin.get("buckets");
        assertEquals(6, buckets.size());
        YearMonth now = YearMonth.now();
        assertEquals(now.toString(), buckets.get(5).get("key"));
        assertEquals(now.getYear() + "年" + now.getMonthValue() + "月", buckets.get(5).get("label"));
        assertTrue(buckets.get(0).get("key").toString().compareTo(buckets.get(5).get("key").toString()) < 0);
        Map<String, Object> fin12 = academicService.finance(academic, null, 99);
        assertEquals(12, ((List<?>) fin12.get("buckets")).size(), "months 上限 12");
    }

    // ------------------------------------------------------------------ 运营端

    @Test
    @DisplayName("运营端：推广二维码、下线审核（越权 40400/重复 40900/通知）、提现设置与记录")
    void operatorFlows() {
        long operator = userIdByPhone("13800000006");
        Map<String, Object> qr = operatorService.promoQr(operator);
        String code = String.valueOf(qr.get("promoCode"));
        assertFalse(code.isBlank());
        assertEquals("https://114.55.1.139/#/login?promo=" + code, qr.get("link"),
                "v1.7 起默认站点地址改为 IP 直连（sslip.io 域名被 ICP 拦截）");
        assertTrue(String.valueOf(qr.get("qrImage")).startsWith("data:image/png;base64,"));

        Map<String, Object> overview = operatorService.overview(operator);
        assertTrue(overview.containsKey("pendingInvitees"));

        // 找一条自己名下的下线关系来审核
        BizPromotion p = promotionMapper.selectOne(new LambdaQueryWrapper<BizPromotion>()
                .eq(BizPromotion::getPromoterId, operator).eq(BizPromotion::getReviewStatus, "PENDING")
                .last("limit 1"));
        if (p == null) {
            // 种子里存在关系但可能已被其它用例处理，补一条
            p = new BizPromotion();
            p.setPromoterId(operator);
            p.setInviteeId(5L);
            p.setPromoCode(code);
            p.setSource("CODE");
            p.setReviewStatus("PENDING");
            p.setBoundAt(LocalDateTime.now());
            promotionMapper.insert(p);
        }
        long inviteeId = p.getInviteeId();
        PageResult<Map<String, Object>> pending = operatorService.invitees(operator, "PENDING", 1, 50);
        assertTrue(pending.records().stream().anyMatch(r -> String.valueOf(r.get("userId"))
                .equals(String.valueOf(inviteeId))), "待审核下线列表应含该下线");

        // 越权：不属于自己的下线 → 40400
        assertEquals(40400, assertThrows(BizException.class,
                () -> operatorService.reviewInvitee(operator, 999999L, true, "")).getCode());

        Map<String, Object> reviewed = operatorService.reviewInvitee(operator, inviteeId, true, "通过");
        assertEquals("APPROVED", reviewed.get("reviewStatus"));
        assertEquals("通过", reviewed.get("reviewRemark"));
        assertNotNull(reviewed.get("reviewedAt"));
        List<MsgNotice> notices = noticeMapper.selectList(new LambdaQueryWrapper<MsgNotice>()
                .eq(MsgNotice::getTitle, "下线审核结果"));
        assertTrue(notices.stream().anyMatch(n -> n.getUserId().equals(inviteeId)));
        // 重复审核 → 40900
        assertEquals(40900, assertThrows(BizException.class,
                () -> operatorService.reviewInvitee(operator, inviteeId, true, "")).getCode());

        // 提现设置
        Map<String, Object> w1 = operatorService.updateWithdrawSettings(operator, " wx_123 ", "ali@x.com");
        assertEquals("wx_123", w1.get("wechat"));
        assertEquals("ali@x.com", w1.get("alipay"));
        assertEquals("WECHAT", w1.get("preferred"));
        Map<String, Object> w2 = operatorService.updateWithdrawSettings(operator, "", "only@ali.com");
        assertEquals("ALIPAY", w2.get("preferred"));
        Map<String, Object> w3 = operatorService.withdrawSettings(operator);
        assertEquals("", w3.get("wechat"));
        assertEquals("only@ali.com", w3.get("alipay"));
        assertEquals(40000, assertThrows(BizException.class,
                () -> operatorService.updateWithdrawSettings(operator, "a b", "")).getCode());
        assertEquals(40000, assertThrows(BizException.class,
                () -> operatorService.updateWithdrawSettings(operator, "x".repeat(65), "")).getCode());

        // 提现记录与申请校验
        PageResult<com.textbook.loop.domain.BizWithdraw> page = operatorService.withdrawals(operator, null, 1, 20);
        assertNotNull(page.records());
        assertEquals(40000, assertThrows(BizException.class,
                () -> operatorService.createWithdrawal(operator, BigDecimal.ZERO, "ALIPAY", "赵运营", "a@b.com")).getCode());

        // 还原设置，避免影响其它用例
        operatorService.updateWithdrawSettings(operator, "", "");
    }

    // ------------------------------------------------------------------ 商户看板

    @Test
    @DisplayName("商户看板：salesByDay 30 天补齐 0、salesByBook/ranking、finance 聚合")
    void merchantDashboard() {
        BizListing l = freshListing("LIKE_NEW");
        BizOrders o = orderService.create(BUYER, l.getId(), null, "ut-v14-dash-" + System.nanoTime());
        orderService.confirm(SELLER, o.getOrderNo(), "MOCK");

        Map<String, Object> dash = merchantService.dashboard(SELLER);
        List<Map<String, Object>> days = (List<Map<String, Object>>) dash.get("salesByDay");
        assertNotNull(days);
        assertEquals(30, days.size());
        assertEquals(java.time.LocalDate.now().toString(), days.get(29).get("date"));
        for (int i = 1; i < days.size(); i++) {
            assertTrue(days.get(i - 1).get("date").toString().compareTo(days.get(i).get("date").toString()) < 0);
        }
        Map<String, Object> today = days.get(29);
        assertTrue(today.containsKey("orders") && today.containsKey("amount") && today.containsKey("commission"));
        assertTrue(((Number) today.get("orders")).longValue() >= 1);

        List<Map<String, Object>> byBook = (List<Map<String, Object>>) dash.get("salesByBook");
        assertNotNull(byBook);
        assertTrue(byBook.stream().anyMatch(r -> String.valueOf(r.get("listingId")).equals(String.valueOf(l.getId()))
                && new BigDecimal(String.valueOf(r.get("amount"))).compareTo(new BigDecimal("18.00")) >= 0));

        List<Map<String, Object>> ranking = (List<Map<String, Object>>) dash.get("ranking");
        assertNotNull(ranking);
        assertTrue(ranking.size() <= 5);

        Map<String, Object> finance = (Map<String, Object>) dash.get("finance");
        for (String k : List.of("gmv", "refundAmount", "commission", "settledAmount", "pendingSettlement",
                "totalOrders", "completedOrders", "refundOrders")) {
            assertTrue(finance.containsKey(k), "finance 缺少 " + k);
        }
        assertTrue(new BigDecimal(String.valueOf(finance.get("gmv"))).compareTo(new BigDecimal("18.00")) >= 0);
        assertTrue(new BigDecimal(String.valueOf(finance.get("commission"))).compareTo(BigDecimal.ZERO) > 0,
                "mock 支付服务费后 commission 应 > 0");
        assertTrue(((Number) finance.get("totalOrders")).longValue() >= 1);

        // 原有字段保留
        assertTrue(dash.containsKey("merchantId"));
        assertTrue(dash.containsKey("shopName"));
        assertTrue(dash.containsKey("onSale"));
        assertTrue(dash.containsKey("series"));
        assertTrue(dash.containsKey("views"));
        assertTrue(dash.containsKey("favorites"));
    }

    // ------------------------------------------------------------------ 检索排序

    @Test
    @DisplayName("检索：sort=condition 成色新→旧、sort=oldest 最早上架、sort=distance 不报错、scope=district")
    void listingSearchNewSorts() {
        BizListing poor = listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal("5.00"), "POOR",
                "单测排序-poor", "梅园 3 栋 402", PHOTOS);
        listingService.online(SELLER, poor.getId());
        BizListing news = listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal("30.00"), "NEW",
                "单测排序-new", "梅园 3 栋 402", PHOTOS);
        listingService.online(SELLER, news.getId());

        // 成色新→旧
        PageResult<BizListing> byCond = listingService.search(BUYER, null, null, null, null, "condition",
                null, null, null, 1L, "school", null, null, 1, 50);
        List<String> orders = byCond.records().stream().map(BizListing::getConditionLevel).toList();
        List<String> rank = List.of("NEW", "LIKE_NEW", "GOOD", "FAIR", "POOR");
        for (int i = 1; i < orders.size(); i++) {
            assertTrue(rank.indexOf(orders.get(i - 1)) <= rank.indexOf(orders.get(i)),
                    "成色排序错误：" + orders);
        }
        assertTrue(orders.size() >= 2);

        // 最早上架：publishedAt 升序
        PageResult<BizListing> byOldest = listingService.search(BUYER, null, null, null, null, "oldest",
                null, null, null, 1L, "school", null, null, 1, 50);
        List<BizListing> olds = byOldest.records();
        for (int i = 1; i < olds.size(); i++) {
            LocalDateTime a = olds.get(i - 1).getPublishedAt();
            LocalDateTime b = olds.get(i).getPublishedAt();
            if (a != null && b != null) {
                assertTrue(!a.isAfter(b), "oldest 应按上架时间升序");
            }
        }

        // 距离排序：传经纬度不报错且返回 PageResult
        SysSchool s1 = schoolMapper.selectById(1L);
        PageResult<BizListing> byDist = listingService.search(BUYER, null, null, null, null, "distance",
                null, null, null, 1L, "school", s1.getLatitude().doubleValue(),
                s1.getLongitude().doubleValue(), 1, 50);
        assertNotNull(byDist.records());
        assertTrue(byDist.total() >= 0);
        assertTrue(byDist.records().stream().allMatch(r -> Long.valueOf(1L).equals(r.getSchoolId())));

        // 无经纬度参数时退回默认排序
        PageResult<BizListing> noCoord = listingService.search(BUYER, null, null, null, null, "distance",
                null, null, null, 1L, "school", null, null, 1, 50);
        assertNotNull(noCoord.records());

        // scope=district：只返回同区县启用学校（桂航与桂电同在桂林七星区，故结果允许 1 或 2）
        SysSchool self = schoolMapper.selectById(1L);
        List<Long> districtSchoolIds = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>()
                        .eq(SysSchool::getStatus, "ENABLED")
                        .eq(SysSchool::getProvince, self.getProvince())
                        .eq(SysSchool::getCity, self.getCity())
                        .eq(SysSchool::getDistrict, self.getDistrict()))
                .stream().map(SysSchool::getId).toList();
        assertTrue(districtSchoolIds.contains(1L));
        PageResult<BizListing> district = listingService.search(BUYER, null, null, null, null, "relevance",
                null, null, null, 1L, "district", null, null, 1, 50);
        assertNotNull(district.records());
        assertTrue(district.records().stream().allMatch(r -> districtSchoolIds.contains(r.getSchoolId())),
                "scope=district 只应返回同区县学校商品");
    }
}
