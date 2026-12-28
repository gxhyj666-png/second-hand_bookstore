package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizCommission;
import com.textbook.loop.domain.BizGroupBuy;
import com.textbook.loop.domain.BizConversation;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizMessage;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizRefund;
import com.textbook.loop.domain.BizReview;
import com.textbook.loop.domain.BizSettlement;
import com.textbook.loop.domain.BizTicket;
import com.textbook.loop.domain.StatDaily;
import com.textbook.loop.domain.SysAdminLog;
import com.textbook.loop.domain.SysCourse;
import com.textbook.loop.domain.SysCourseTextbook;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizCommissionMapper;
import com.textbook.loop.mapper.BizGroupBuyMapper;
import com.textbook.loop.mapper.BizConversationMapper;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizMessageMapper;
import com.textbook.loop.mapper.BizOrdersMapper;
import com.textbook.loop.mapper.BizRefundMapper;
import com.textbook.loop.mapper.BizReviewMapper;
import com.textbook.loop.mapper.BizSettlementMapper;
import com.textbook.loop.mapper.BizTicketMapper;
import com.textbook.loop.mapper.BizTrackEventMapper;
import com.textbook.loop.mapper.StatDailyMapper;
import com.textbook.loop.domain.SysContentAudit;
import com.textbook.loop.domain.SysUserBan;
import com.textbook.loop.mapper.SysAdminLogMapper;
import com.textbook.loop.mapper.SysContentAuditMapper;
import com.textbook.loop.mapper.SysUserBanMapper;
import com.textbook.loop.mapper.SysCourseMapper;
import com.textbook.loop.mapper.SysCourseTextbookMapper;
import com.textbook.loop.mapper.SysTextbookMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 运营后台：看板、用户、教材、商品审核、订单、接龙。
 */
@Service
public class AdminService {

    private final SysUserMapper userMapper;
    private final BizListingMapper listingMapper;
    private final BizOrdersMapper ordersMapper;
    private final BizRefundMapper refundMapper;
    private final SysTextbookMapper textbookMapper;
    private final BizTicketMapper ticketMapper;
    private final BizGroupBuyMapper groupBuyMapper;
    private final BizReviewMapper reviewMapper;
    private final BizTrackEventMapper trackMapper;
    private final StatDailyMapper statMapper;
    private final SysAdminLogMapper adminLogMapper;
    private final SysCourseTextbookMapper courseTextbookMapper;
    private final SysCourseMapper courseMapper;
    private final BizSettlementMapper settlementMapper;
    private final BizCommissionMapper commissionMapper;
    private final SysContentAuditMapper auditMapper;
    private final SysUserBanMapper banMapper;
    private final AiContentService aiContentService;
    private final BizMessageMapper messageMapper;
    private final BizConversationMapper conversationMapper;
    private final NoticeService noticeService;

    public AdminService(SysUserMapper userMapper, BizListingMapper listingMapper, BizOrdersMapper ordersMapper,
                        BizRefundMapper refundMapper,
                        SysTextbookMapper textbookMapper, BizTicketMapper ticketMapper,
                        BizGroupBuyMapper groupBuyMapper, BizReviewMapper reviewMapper,
                        BizTrackEventMapper trackMapper, StatDailyMapper statMapper,
                        SysAdminLogMapper adminLogMapper, SysCourseTextbookMapper courseTextbookMapper,
                        SysCourseMapper courseMapper, BizSettlementMapper settlementMapper,
                        BizCommissionMapper commissionMapper,
                        SysContentAuditMapper auditMapper, SysUserBanMapper banMapper,
                        AiContentService aiContentService,
                        BizMessageMapper messageMapper, BizConversationMapper conversationMapper,
                        NoticeService noticeService) {
        this.userMapper = userMapper;
        this.listingMapper = listingMapper;
        this.ordersMapper = ordersMapper;
        this.refundMapper = refundMapper;
        this.textbookMapper = textbookMapper;
        this.ticketMapper = ticketMapper;
        this.groupBuyMapper = groupBuyMapper;
        this.reviewMapper = reviewMapper;
        this.trackMapper = trackMapper;
        this.statMapper = statMapper;
        this.adminLogMapper = adminLogMapper;
        this.courseTextbookMapper = courseTextbookMapper;
        this.courseMapper = courseMapper;
        this.settlementMapper = settlementMapper;
        this.commissionMapper = commissionMapper;
        this.auditMapper = auditMapper;
        this.banMapper = banMapper;
        this.aiContentService = aiContentService;
        this.messageMapper = messageMapper;
        this.conversationMapper = conversationMapper;
        this.noticeService = noticeService;
    }

    public Map<String, Object> dashboard() {
        long userCount = userMapper.selectCount(null);
        long listingCount = listingMapper.selectCount(new LambdaQueryWrapper<BizListing>()
                .in(BizListing::getStatus, "ON_SALE", "LOCKED"));
        long orderCount = ordersMapper.selectCount(null);
        long pendingTickets = ticketMapper.selectCount(new LambdaQueryWrapper<BizTicket>()
                .in(BizTicket::getStatus, "PENDING", "PROCESSING"));
        long openGroups = groupBuyMapper.selectCount(new LambdaQueryWrapper<BizGroupBuy>()
                .eq(BizGroupBuy::getStatus, "OPEN"));
        long pendingListings = listingMapper.selectCount(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getStatus, "PENDING"));

        List<BizOrders> settled = ordersMapper.selectList(new LambdaQueryWrapper<BizOrders>()
                .in(BizOrders::getStatus, "COMPLETED"));
        BigDecimal gmv = settled.stream()
                .map(o -> o.getAmount() == null ? BigDecimal.ZERO : o.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userCount", userCount);
        m.put("onSaleCount", listingCount);
        m.put("orderCount", orderCount);
        m.put("gmv", gmv);
        // 平台收入口径：服务费（结算成功才计入）− 推广提成（待结算 + 已结算，退款已置 CANCELLED）
        BigDecimal platformFee = firstDecimal(settlementMapper.selectObjs(new QueryWrapper<BizSettlement>()
                .select("COALESCE(SUM(commission), 0)").eq("status", "DONE")));
        BigDecimal promoterCommission = firstDecimal(commissionMapper.selectObjs(new QueryWrapper<BizCommission>()
                .select("COALESCE(SUM(amount), 0)").in("status", "PENDING", "SETTLED")));
        m.put("platformFee", platformFee);
        m.put("promoterCommission", promoterCommission);
        m.put("netRevenue", platformFee.subtract(promoterCommission));
        m.put("pendingTickets", pendingTickets);
        m.put("openGroups", openGroups);
        m.put("pendingListings", pendingListings);
        m.put("series", series());
        m.put("funnel", funnel());
        m.put("conditionDist", conditionDist());
        return m;
    }

    /** `selectObjs` 的 SUM 结果可能是 BigDecimal / Long / String，统一转成金额。 */
    private static BigDecimal firstDecimal(List<Object> values) {
        if (values == null || values.isEmpty() || values.get(0) == null) {
            return BigDecimal.ZERO;
        }
        Object v = values.get(0);
        return v instanceof BigDecimal bd ? bd : new BigDecimal(v.toString());
    }

    private List<Map<String, Object>> series() {
        List<StatDaily> rows = statMapper.selectList(new LambdaQueryWrapper<StatDaily>()
                .ge(StatDaily::getStatDate, LocalDate.now().minusDays(6))
                .orderByAsc(StatDaily::getStatDate));
        List<Map<String, Object>> list = new ArrayList<>();
        for (StatDaily r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", r.getStatDate() == null ? "" : r.getStatDate().toString().substring(5));
            m.put("gmv", r.getGmv());
            m.put("orders", r.getOrderCount());
            m.put("verifies", r.getVerifyCount());
            m.put("listings", r.getListingCount());
            list.add(m);
        }
        return list;
    }

    private List<Map<String, Object>> funnel() {
        LocalDateTime since = LocalDateTime.now().minusDays(7);
        List<String> events = List.of("VIEW_LISTING", "DETAIL", "PUBLISH", "CREATE_ORDER", "PAY", "VERIFY");
        List<Map<String, Object>> list = new ArrayList<>();
        for (String e : events) {
            long c = trackMapper.selectCount(new LambdaQueryWrapper<com.textbook.loop.domain.BizTrackEvent>()
                    .eq(com.textbook.loop.domain.BizTrackEvent::getEvent, e)
                    .ge(com.textbook.loop.domain.BizTrackEvent::getCreatedAt, since));
            list.add(Map.of("stage", e, "count", c));
        }
        return list;
    }

    private List<Map<String, Object>> conditionDist() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (String c : List.of("NEW", "LIKE_NEW", "GOOD", "FAIR", "POOR")) {
            long n = listingMapper.selectCount(new LambdaQueryWrapper<BizListing>()
                    .eq(BizListing::getConditionLevel, c));
            list.add(Map.of("name", c, "value", n));
        }
        return list;
    }

    public PageResult<SysUser> users(String keyword, String role, String status, long page, long size) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>()
                .eq(role != null && !role.isBlank(), SysUser::getRole, role)
                .eq(status != null && !status.isBlank(), SysUser::getStatus, status)
                .and(keyword != null && !keyword.isBlank(), w -> w
                        .like(SysUser::getNickname, keyword)
                        .or().like(SysUser::getPhone, keyword)
                        .or().like(SysUser::getStudentNo, keyword)
                        .or().like(SysUser::getRealName, keyword))
                .orderByDesc(SysUser::getId);
        return PageResult.of(userMapper.selectPage(Page.of(page, size), q));
    }

    @Transactional
    public void freeze(Long adminId, Long userId, boolean frozen) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        if ("ADMIN".equals(user.getRole())) {
            throw BizException.conflict("不能冻结管理员账号");
        }
        user.setStatus(frozen ? "FROZEN" : "NORMAL");
        userMapper.updateById(user);
        log(adminId, frozen ? "USER_FREEZE" : "USER_UNFREEZE", "USER:" + userId, user.getNickname());
    }

    @Transactional
    public void verifyStudent(Long adminId, Long userId, boolean approved, String reason) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        if (!"PENDING".equals(user.getVerifyState())) {
            throw BizException.conflict("该用户不在待审核状态：" + user.getVerifyState());
        }
        if (approved) {
            // 学生身份标记只在这里发放；实名还没过就仍是 PENDING，等实名通过时再转 VERIFIED
            user.setStudentVerified(1);
            user.setVerifyState(Integer.valueOf(1).equals(user.getIdVerified()) ? "VERIFIED" : "PENDING");
        } else {
            user.setStudentVerified(0);
            user.setVerifyState("REJECTED");
        }
        userMapper.updateById(user);
        log(adminId, approved ? "USER_VERIFY_APPROVE" : "USER_VERIFY_REJECT", "USER:" + userId,
                reason == null ? "" : reason);
    }

    public PageResult<BizListing> listings(String status, String keyword, long page, long size) {        LambdaQueryWrapper<BizListing> q = new LambdaQueryWrapper<BizListing>()
                .eq(status != null && !status.isBlank(), BizListing::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), BizListing::getTitle, keyword)
                .orderByDesc(BizListing::getId);
        return PageResult.of(listingMapper.selectPage(Page.of(page, size), q));
    }

    @Transactional
    public void approveListing(Long adminId, Long listingId) {
        BizListing l = listingMapper.selectById(listingId);
        if (l == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!"PENDING".equals(l.getStatus())) {
            throw BizException.conflict("只有待审核商品可以上架");
        }
        l.setStatus("ON_SALE");
        l.setPublishedAt(LocalDateTime.now());
        listingMapper.updateById(l);
        log(adminId, "LISTING_APPROVE", "LISTING:" + listingId, l.getTitle());
    }

    @Transactional
    public void rejectListing(Long adminId, Long listingId, String reason) {
        BizListing l = listingMapper.selectById(listingId);
        if (l == null) {
            throw BizException.notFound("商品不存在");
        }
        l.setStatus("REJECTED");
        l.setRejectReason(reason == null ? "不符合发布规范" : reason);
        listingMapper.updateById(l);
        log(adminId, "LISTING_REJECT", "LISTING:" + listingId, l.getRejectReason());
    }

    public PageResult<Map<String, Object>> orders(String status, long page, long size) {
        Page<BizOrders> result = ordersMapper.selectPage(Page.of(page, size), new LambdaQueryWrapper<BizOrders>()
                .eq(status != null && !status.isBlank(), BizOrders::getStatus, status)
                .orderByDesc(BizOrders::getId));
        List<BizOrders> rows = result.getRecords();
        if (rows.isEmpty()) {
            return new PageResult<>(List.of(), result.getTotal(), result.getCurrent(), result.getSize());
        }
        Set<Long> listingIds = new HashSet<>();
        Set<Long> userIds = new HashSet<>();
        for (BizOrders order : rows) {
            listingIds.add(order.getListingId());
            userIds.add(order.getBuyerId());
            userIds.add(order.getSellerId());
        }
        Map<Long, String> titles = new HashMap<>();
        for (BizListing listing : listingMapper.selectBatchIds(listingIds)) {
            titles.put(listing.getId(), listing.getTitle());
        }
        Map<Long, String> names = new HashMap<>();
        for (SysUser user : userMapper.selectBatchIds(userIds)) {
            names.put(user.getId(), user.getNickname());
        }
        Set<Long> orderIds = new HashSet<>();
        for (BizOrders order : rows) {
            orderIds.add(order.getId());
        }
        Map<Long, BizRefund> latestRefunds = new HashMap<>();
        for (BizRefund refund : refundMapper.selectList(new LambdaQueryWrapper<BizRefund>()
                .in(BizRefund::getOrderId, orderIds)
                .orderByDesc(BizRefund::getId))) {
            latestRefunds.putIfAbsent(refund.getOrderId(), refund);
        }
        List<Map<String, Object>> views = new ArrayList<>();
        for (BizOrders order : rows) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", order.getId());
            view.put("orderNo", order.getOrderNo());
            view.put("title", titles.getOrDefault(order.getListingId(), "教材 #" + order.getListingId()));
            view.put("listingId", order.getListingId());
            view.put("buyerId", order.getBuyerId());
            view.put("buyer", names.getOrDefault(order.getBuyerId(), "#" + order.getBuyerId()));
            view.put("sellerId", order.getSellerId());
            view.put("seller", names.getOrDefault(order.getSellerId(), "#" + order.getSellerId()));
            view.put("amount", order.getAmount());
            view.put("commission", order.getCommission());
            view.put("status", order.getStatus());
            view.put("meetPlace", order.getMeetPlace());
            view.put("payChannel", order.getPayChannel());
            view.put("createdAt", order.getCreatedAt());
            view.put("refundReason", order.getRefundReason());
            BizRefund refund = latestRefunds.get(order.getId());
            if (refund != null) {
                view.put("refundId", refund.getId());
                view.put("refundStatus", refund.getStatus());
                view.put("refundAmount", refund.getAmount());
                view.put("refundCreatedAt", refund.getCreatedAt());
                view.put("refundEvidenceUrl", refund.getEvidenceUrl());
                view.put("platformVerdict", refund.getPlatformVerdict());
                view.put("platformRemark", refund.getPlatformRemark());
            }
            views.add(view);
        }
        return new PageResult<>(views, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 后台按订单号查详情：不受买卖双方归属限制（仲裁页需要）。 */
    public BizOrders orderDetail(String orderNo) {
        BizOrders order = ordersMapper.selectOne(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getOrderNo, orderNo).last("limit 1"));
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        return order;
    }

    public PageResult<SysTextbook> textbooks(String keyword, long page, long size) {
        return PageResult.of(textbookMapper.selectPage(Page.of(page, size), new LambdaQueryWrapper<SysTextbook>()
                .and(keyword != null && !keyword.isBlank(), w -> w
                        .like(SysTextbook::getTitle, keyword)
                        .or().like(SysTextbook::getIsbn13, keyword)
                        .or().like(SysTextbook::getAuthor, keyword))
                .orderByDesc(SysTextbook::getId)));
    }

    @Transactional
    public SysTextbook saveTextbook(Long adminId, SysTextbook book) {
        if (book.getTitle() == null || book.getTitle().isBlank()) {
            throw BizException.badRequest("教材名称不能为空");
        }
        book.setTitle(book.getTitle().trim());
        if (book.getIsbn13() != null) {
            book.setIsbn13(book.getIsbn13().replace("-", "").trim());
        }
        String isbn = book.getIsbn13();
        if (isbn == null || isbn.isBlank()) {
            // isbn13 上有唯一索引，空字符串只能存在一条，这里要求必填，避免第二条空 ISBN 直接 500
            throw BizException.badRequest("ISBN-13 不能为空");
        }
        if (!isbn.matches("^\\d{13}$")) {
            throw BizException.badRequest("ISBN-13 必须是 13 位数字：" + isbn);
        }
        Long exists = textbookMapper.selectCount(new LambdaQueryWrapper<SysTextbook>()
                .eq(SysTextbook::getIsbn13, isbn)
                .ne(book.getId() != null, SysTextbook::getId, book.getId()));
        if (exists != null && exists > 0) {
            throw BizException.badRequest("该 ISBN 已存在：" + isbn);
        }
        if (book.getId() == null) {
            book.setStatus(book.getStatus() == null ? "ENABLED" : book.getStatus());
            textbookMapper.insert(book);
            log(adminId, "TEXTBOOK_CREATE", "TEXTBOOK:" + book.getId(), book.getTitle());
        } else {
            textbookMapper.updateById(book);
            log(adminId, "TEXTBOOK_UPDATE", "TEXTBOOK:" + book.getId(), book.getTitle());
        }
        return book;
    }

    @Transactional
    public void deleteTextbook(Long adminId, Long id) {
        SysTextbook book = textbookMapper.selectById(id);
        if (book == null) {
            throw BizException.notFound("教材不存在");
        }
        long used = listingMapper.selectCount(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getTextbookId, id));
        if (used > 0) {
            throw BizException.conflict("该教材已被 " + used + " 件商品引用，无法删除");
        }
        // 无商品引用时先解绑课程，再删教材
        courseTextbookMapper.hardDeleteByTextbookId(id);
        textbookMapper.deleteById(id);
        log(adminId, "TEXTBOOK_DELETE", "TEXTBOOK:" + id, book.getTitle());
    }

    /** 教材关联的课程（后台教材库展开行）。 */
    public List<Map<String, Object>> textbookCourses(Long textbookId) {
        List<SysCourseTextbook> binds = courseTextbookMapper.selectList(
                new LambdaQueryWrapper<SysCourseTextbook>()
                        .eq(SysCourseTextbook::getTextbookId, textbookId));
        // 一门教材可能被十几门课共用，批量取课程名，避免逐行 selectById
        Set<Long> courseIds = new HashSet<>();
        for (SysCourseTextbook bind : binds) {
            courseIds.add(bind.getCourseId());
        }
        Map<Long, SysCourse> courseMap = new HashMap<>();
        if (!courseIds.isEmpty()) {
            for (SysCourse c : courseMapper.selectBatchIds(courseIds)) {
                courseMap.put(c.getId(), c);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysCourseTextbook bind : binds) {
            SysCourse course = courseMap.get(bind.getCourseId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("courseId", bind.getCourseId());
            row.put("name", course == null ? "已删除课程" : course.getName());
            row.put("teacher", bind.getTeacher() != null && !bind.getTeacher().isBlank()
                    ? bind.getTeacher() : (course == null ? "" : course.getTeacher()));
            row.put("bindType", bind.getBindType());
            row.put("semester", bind.getSemester());
            rows.add(row);
        }
        return rows;
    }

    public PageResult<BizGroupBuy> groupBuys(String status, long page, long size) {
        return PageResult.of(groupBuyMapper.selectPage(Page.of(page, size), new LambdaQueryWrapper<BizGroupBuy>()
                .eq(status != null && !status.isBlank(), BizGroupBuy::getStatus, status)
                .orderByDesc(BizGroupBuy::getId)));
    }

    public PageResult<BizReview> reviews(long page, long size) {
        return PageResult.of(reviewMapper.selectPage(Page.of(page, size),
                new LambdaQueryWrapper<BizReview>().orderByDesc(BizReview::getId)));
    }

    @Transactional
    public void hideReview(Long adminId, Long reviewId) {
        BizReview r = reviewMapper.selectById(reviewId);
        if (r == null) {
            throw BizException.notFound("评价不存在");
        }
        r.setStatus("HIDDEN");
        reviewMapper.updateById(r);
        log(adminId, "REVIEW_HIDE", "REVIEW:" + reviewId, "");
    }


    // ------------------------------------------------------------------
    // P3：内容审核 / 封禁 / 操作日志
    // ------------------------------------------------------------------

    public PageResult<SysContentAudit> audits(String status, long page, long size) {
        return audits(status, null, page, size);
    }

    /** v1.4：支持按 bizType 筛选（含 MESSAGE） */
    public PageResult<SysContentAudit> audits(String status, String bizType, long page, long size) {
        if (bizType == null || bizType.isBlank()) {
            return aiContentService.list(status, page, size);
        }
        var q = new LambdaQueryWrapper<SysContentAudit>()
                .eq(status != null && !status.isBlank(), SysContentAudit::getStatus, status)
                .eq(SysContentAudit::getBizType, bizType.trim().toUpperCase())
                .orderByDesc(SysContentAudit::getId);
        var p = auditMapper.selectPage(new Page<>(page, size), q);
        return new PageResult<>(p.getRecords(), p.getTotal(), page, size);
    }

    public void reviewAudit(Long adminId, Long id, boolean approved, String reason) {
        SysContentAudit a = auditMapper.selectById(id);
        if (a != null && "MESSAGE".equals(a.getBizType())) {
            reviewMessageAudit(adminId, a, approved, reason);
            return;
        }
        aiContentService.review(adminId, id, approved, reason);
        log(adminId, approved ? "AUDIT_APPROVE" : "AUDIT_REJECT", "AUDIT:" + id, approved ? "" : reason);
    }

    /** v1.4 私信审核：驳回即标记发送者为逃单嫌疑、通知会话双方并记日志 */
    private void reviewMessageAudit(Long adminId, SysContentAudit a, boolean approved, String reason) {
        String r = reason == null ? "" : reason.trim();
        a.setStatus(approved ? "PASS" : "REJECT");
        a.setReason(approved ? "" : truncate(r, 200));
        auditMapper.updateById(a);
        if (!approved) {
            LocalDateTime now = LocalDateTime.now();
            if (a.getUserId() != null && a.getUserId() > 0) {
                SysUser sender = userMapper.selectById(a.getUserId());
                if (sender != null) {
                    sender.setRiskFlag(1);
                    sender.setRiskReason(truncate("私信引流/私下交易：" + r, 255));
                    sender.setRiskAt(now);
                    userMapper.updateById(sender);
                }
            }
            notifyMessageParties(a, "私下交易风险提示",
                    "已标记逃单嫌疑，私下交易无维权凭据，平台不承担纠纷责任。");
        }
        log(adminId, approved ? "AUDIT_APPROVE" : "AUDIT_REJECT", "MESSAGE_AUDIT:" + a.getId(),
                approved ? "" : r);
    }

    private void notifyMessageParties(SysContentAudit a, String title, String content) {
        if (a.getBizId() == null || a.getBizId() <= 0) {
            return;
        }
        BizMessage msg = messageMapper.selectById(a.getBizId());
        if (msg == null || msg.getConversationId() == null) {
            return;
        }
        BizConversation conv = conversationMapper.selectById(msg.getConversationId());
        Set<Long> targets = new java.util.LinkedHashSet<>();
        if (conv != null) {
            if (conv.getBuyerId() != null) {
                targets.add(conv.getBuyerId());
            }
            if (conv.getSellerId() != null) {
                targets.add(conv.getSellerId());
            }
        }
        if (msg.getSenderId() != null) {
            targets.add(msg.getSenderId());
        }
        for (Long uid : targets) {
            noticeService.push(uid, "RISK", title, content, "MESSAGE", a.getBizId());
        }
    }

    // ------------------------------------------------------------------
    // v1.4 风控总览 / 风险用户 / 标记
    // ------------------------------------------------------------------

    public Map<String, Object> riskOverview() {
        long flaggedUsers = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getRiskFlag, 1));
        long frozenUsers = userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getStatus, "FROZEN"));
        long pendingAudits = auditMapper.selectCount(new LambdaQueryWrapper<SysContentAudit>()
                .eq(SysContentAudit::getStatus, "REVIEW"));
        long pendingMessageAudits = auditMapper.selectCount(new LambdaQueryWrapper<SysContentAudit>()
                .eq(SysContentAudit::getStatus, "REVIEW").eq(SysContentAudit::getBizType, "MESSAGE"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("flaggedUsers", flaggedUsers);
        m.put("frozenUsers", frozenUsers);
        m.put("pendingAudits", pendingAudits);
        m.put("pendingMessageAudits", pendingMessageAudits);
        return m;
    }

    public PageResult<Map<String, Object>> riskUsers(String keyword, Boolean onlyFlagged, long page, long size) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>()
                .eq(Boolean.TRUE.equals(onlyFlagged), SysUser::getRiskFlag, 1)
                .and(keyword != null && !keyword.isBlank(), w -> w
                        .like(SysUser::getNickname, keyword.trim()).or().like(SysUser::getPhone, keyword.trim()))
                .orderByDesc(SysUser::getId);
        Page<SysUser> p = userMapper.selectPage(new Page<>(page, size), q);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysUser u : p.getRecords()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("nickname", u.getNickname());
            row.put("phone", u.getPhone());
            row.put("role", u.getRole());
            row.put("schoolId", u.getSchoolId());
            row.put("creditScore", u.getCreditScore());
            row.put("status", u.getStatus());
            row.put("riskFlag", u.getRiskFlag() == null ? 0 : u.getRiskFlag());
            row.put("riskReason", u.getRiskReason());
            row.put("riskAt", u.getRiskAt());
            row.put("createdAt", u.getCreatedAt());
            rows.add(row);
        }
        return new PageResult<>(rows, p.getTotal(), page, size);
    }

    @Transactional
    public Map<String, Object> flagRiskUser(Long adminId, Long userId, boolean flagged, String reason,
                                            Boolean hideListings) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        String r = reason == null ? "" : reason.trim();
        if (flagged) {
            user.setRiskFlag(1);
            user.setRiskReason(truncate(r, 255));
            user.setRiskAt(now);
        } else {
            user.setRiskFlag(0);
            user.setRiskReason("");
            user.setRiskAt(null);
        }
        userMapper.updateById(user);
        int hidden = 0;
        if (flagged && Boolean.TRUE.equals(hideListings)) {
            hidden = listingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<BizListing>()
                    .eq(BizListing::getSellerId, userId)
                    .eq(BizListing::getStatus, "ON_SALE")
                    .set(BizListing::getStatus, "OFFLINE")
                    .set(BizListing::getRejectReason, "风控隐藏：涉嫌私下交易"));
        }
        log(adminId, flagged ? "RISK_FLAG" : "RISK_UNFLAG", "USER:" + userId,
                flagged ? (r + (hidden > 0 ? "（下架 " + hidden + " 件）" : "")) : "取消标记");
        if (flagged) {
            noticeService.push(userId, "RISK", "风险标记提醒",
                    "您的账号已被标记为逃单嫌疑" + (r.isEmpty() ? "" : "：" + r)
                            + "。请通过平台下单，私下交易无维权凭据。", "USER", userId);
        } else {
            noticeService.push(userId, "RISK", "风险解除提醒", "您的账号风险标记已解除。", "USER", userId);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", user.getId());
        m.put("nickname", user.getNickname());
        m.put("riskFlag", user.getRiskFlag());
        m.put("riskReason", user.getRiskReason());
        m.put("riskAt", user.getRiskAt());
        m.put("hiddenListings", hidden);
        return m;
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    public PageResult<SysUserBan> bans(String status, long page, long size) {
        var q = new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysUserBan>()
                .eq(status != null && !status.isBlank(), SysUserBan::getStatus, status)
                .orderByDesc(SysUserBan::getId);
        var p = banMapper.selectPage(new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, size), q);
        return new PageResult<>(p.getRecords(), p.getTotal(), page, size);
    }

    /** 封禁：写 sys_user_ban 留痕，并把账号置 FROZEN（登录被 AuthService 拒绝）。 */
    public void ban(Long adminId, Long userId, int days, String reason) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw com.textbook.loop.common.BizException.notFound("用户不存在");
        }
        if ("FROZEN".equals(user.getStatus())) {
            throw com.textbook.loop.common.BizException.conflict("该账号已被封禁");
        }
        LocalDateTime now = LocalDateTime.now();
        SysUserBan b = new SysUserBan();
        b.setUserId(userId);
        b.setOperatorId(adminId);
        b.setReason(reason == null ? "" : reason.trim());
        b.setDays(Math.max(0, days));
        b.setStartAt(now);
        b.setEndAt(days > 0 ? now.plusDays(days) : null);
        b.setStatus("ACTIVE");
        b.setCreatedAt(now);
        banMapper.insert(b);
        user.setStatus("FROZEN");
        userMapper.updateById(user);
        log(adminId, "USER_BAN", "USER:" + userId, b.getReason());
    }

    public void unban(Long adminId, Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw com.textbook.loop.common.BizException.notFound("用户不存在");
        }
        user.setStatus("NORMAL");
        userMapper.updateById(user);
        for (SysUserBan b : banMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysUserBan>()
                .eq(SysUserBan::getUserId, userId).eq(SysUserBan::getStatus, "ACTIVE"))) {
            b.setStatus("RELEASED");
            banMapper.updateById(b);
        }
        log(adminId, "USER_UNBAN", "USER:" + userId, "");
    }

    public PageResult<SysAdminLog> logs(String action, long page, long size) {
        var q = new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysAdminLog>()
                .eq(action != null && !action.isBlank(), SysAdminLog::getAction, action)
                .orderByDesc(SysAdminLog::getId);
        var p = adminLogMapper.selectPage(new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, size), q);
        return new PageResult<>(p.getRecords(), p.getTotal(), page, size);
    }
    private void log(Long adminId, String action, String target, String detail) {
        SysAdminLog log = new SysAdminLog();
        log.setAdminId(adminId);
        log.setAction(action);
        log.setTarget(target == null ? "" : target);
        log.setDetail(detail == null ? "" : detail);
        log.setIp("");
        log.setCreatedAt(LocalDateTime.now());
        adminLogMapper.insert(log);
    }
}

