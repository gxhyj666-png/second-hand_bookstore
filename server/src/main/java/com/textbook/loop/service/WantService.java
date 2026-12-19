package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.domain.BizWantDemand;
import com.textbook.loop.domain.BizWantImage;
import com.textbook.loop.domain.BizWantReply;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizWantDemandMapper;
import com.textbook.loop.mapper.BizWantImageMapper;
import com.textbook.loop.mapper.BizWantReplyMapper;
import com.textbook.loop.mapper.SysTextbookMapper;
import com.textbook.loop.mapper.SysUserMapper;
import com.textbook.loop.pay.QrCodeUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 求购需求：买家按「2 元/本」付费发布，卖家应征，买家选定后线下成交。
 *
 * <p>发布是两步：先落一条 {@code PENDING_PAY} 的需求并生成发布费流水，微信扫码付款到账后
 * 才由 {@link PaymentService#markPaid} 把需求转成 {@code OPEN} 出现在广场；
 * mock 通道则当场置为已支付。未支付的草稿不会被任何人看到，超时未付自动关闭。</p>
 *
 * <p>图片与视频为选填项，图片张数不限；另可填写 ISBN 与截止时间，到期自动关闭。</p>
 */
@Service
public class WantService {

    /** 默认有效期 7 天；最长 60 天。 */
    private static final int DEFAULT_EXPIRE_DAYS = 7;
    private static final int MAX_EXPIRE_DAYS = 60;

    private final BizWantDemandMapper demandMapper;
    private final BizWantReplyMapper replyMapper;
    private final BizWantImageMapper imageMapper;
    private final SysUserMapper userMapper;
    private final SysTextbookMapper textbookMapper;
    private final BizListingMapper listingMapper;
    private final PaymentService paymentService;
    private final IdentityService identityService;
    private final NoticeService noticeService;
    private final AppProps props;

    public WantService(BizWantDemandMapper demandMapper, BizWantReplyMapper replyMapper,
                       BizWantImageMapper imageMapper, SysUserMapper userMapper,
                       SysTextbookMapper textbookMapper, BizListingMapper listingMapper,
                       PaymentService paymentService, IdentityService identityService,
                       NoticeService noticeService, AppProps props) {
        this.demandMapper = demandMapper;
        this.replyMapper = replyMapper;
        this.imageMapper = imageMapper;
        this.userMapper = userMapper;
        this.textbookMapper = textbookMapper;
        this.listingMapper = listingMapper;
        this.paymentService = paymentService;
        this.identityService = identityService;
        this.noticeService = noticeService;
        this.props = props;
    }

    /**
     * 发布求购（兼容旧签名）：不带 ISBN/成色/视频/截止时间。
     */
    @Transactional
    public Map<String, Object> publish(Long userId, Long textbookId, String title, BigDecimal priceMin,
                                       BigDecimal priceMax, Integer quantity, String note,
                                       List<String> images, String channel) {
        return publish(userId, textbookId, null, title, priceMin, priceMax, quantity, null, note,
                null, null, images, channel);
    }

    /**
     * 发布求购：先创建待支付需求，再发起发布费支付。
     * 返回 {@code needPay=true} 时前端需要展示二维码或跳转收银台，付完再轮询 {@link #payStatus}。
     */
    @Transactional
    public Map<String, Object> publish(Long userId, Long textbookId, String isbn, String title,
                                       BigDecimal priceMin, BigDecimal priceMax, Integer quantity,
                                       String conditionLevel, String note, String videoUrl,
                                       LocalDateTime expireAt, List<String> images, String channel) {
        return publish(userId, textbookId, isbn, title, priceMin, priceMax, quantity, conditionLevel, note,
                videoUrl, expireAt, images, channel, "PC", null);
    }

    /** 同上（v1.4 默认免费发布，不加急）。 */
    @Transactional
    public Map<String, Object> publish(Long userId, Long textbookId, String isbn, String title,
                                       BigDecimal priceMin, BigDecimal priceMax, Integer quantity,
                                       String conditionLevel, String note, String videoUrl,
                                       LocalDateTime expireAt, List<String> images, String channel,
                                       String client, String clientIp) {
        return publish(userId, textbookId, isbn, title, priceMin, priceMax, quantity, conditionLevel, note,
                videoUrl, expireAt, images, channel, client, clientIp, false);
    }

    /**
     * 同上；{@code boost=true} 走加急置顶（按册收费、需支付，到账后 OPEN + boost_until），
     * 默认免费发布直接 OPEN、不调支付。
     */
    @Transactional
    public Map<String, Object> publish(Long userId, Long textbookId, String isbn, String title,
                                       BigDecimal priceMin, BigDecimal priceMax, Integer quantity,
                                       String conditionLevel, String note, String videoUrl,
                                       LocalDateTime expireAt, List<String> images, String channel,
                                       String client, String clientIp, boolean boost) {
        identityService.requireTradePermission(userId);
        if (title == null || title.isBlank()) {
            throw BizException.badRequest("请填写求购书名");
        }
        int qty = quantity == null ? 1 : quantity;
        if (qty < 1 || qty > 50) {
            throw BizException.badRequest("求购册数需在 1-50 之间");
        }
        BigDecimal min = priceMin == null ? BigDecimal.ZERO : priceMin;
        BigDecimal max = priceMax == null ? BigDecimal.ZERO : priceMax;
        if (min.signum() < 0 || max.signum() < 0) {
            throw BizException.badRequest("价格不能为负数");
        }
        if (max.signum() > 0 && min.signum() > 0 && min.compareTo(max) > 0) {
            throw BizException.badRequest("最低价不能高于最高价");
        }
        String cleanIsbn = normalizeIsbn(isbn);
        String condition = normalizeCondition(conditionLevel);
        String video = normalizeVideo(videoUrl);
        LocalDateTime expire = normalizeExpire(expireAt);
        List<String> pics = normalizeImages(images);

        SysUser user = userMapper.selectById(userId);
        BizWantDemand d = new BizWantDemand();
        d.setBuyerId(userId);
        d.setSchoolId(user == null || user.getSchoolId() == null ? 1L : user.getSchoolId());
        d.setTextbookId(textbookId == null ? 0L : textbookId);
        d.setIsbn(cleanIsbn);
        d.setTitle(title.trim());
        d.setPriceMin(min);
        d.setPriceMax(max);
        d.setQuantity(qty);
        d.setConditionLevel(condition);
        d.setVideoUrl(video);
        d.setNote(note == null ? "" : note.trim());
        d.setExpireAt(expire);
        d.setRemindAt(expire.minusHours(24));
        d.setReminded(0);
        if (!boost) {
            // v1.4：免费发布，直接 OPEN，不调支付
            d.setStatus("OPEN");
            demandMapper.insert(d);
            saveImages(d.getId(), pics);
            Map<String, Object> data = new LinkedHashMap<>(view(d, userId));
            data.put("demandStatus", "OPEN");
            data.put("needPay", false);
            data.put("demand", view(d, userId));
            return data;
        }
        if (channel == null || channel.isBlank()) {
            throw BizException.badRequest("加急发布请选择支付渠道");
        }
        d.setStatus("PENDING_PAY");
        demandMapper.insert(d);
        saveImages(d.getId(), pics);

        BigDecimal fee = feeOf(qty);
        BizPayment pay = paymentService.chargeWant(userId, d.getId(), fee, channel, client, clientIp);
        if ("PAID".equals(pay.getStatus())) {
            d.setStatus("OPEN");
            d.setBoostUntil(LocalDateTime.now().plusDays(props.getWantBoostDays()));
            demandMapper.updateById(d);
        }
        Map<String, Object> data = payView(pay, fee, d);
        data.put("boost", true);
        data.put("demand", view(d, userId));
        return data;
    }

    /** 待支付求购的二维码（base64 PNG）。 */
    public Map<String, Object> payQr(Long userId, Long demandId) {
        BizWantDemand d = requireOwn(userId, demandId);
        if (!"PENDING_PAY".equals(d.getStatus())) {
            throw BizException.conflict("该求购已发布，无需再次支付");
        }
        BizPayment p = paymentService.pendingByWant(demandId);
        if (p == null || p.getPayUrl() == null || p.getPayUrl().isBlank()) {
            throw BizException.conflict("支付二维码已过期，请点击「继续支付」重新发起");
        }
        return payView(p, p.getAmount(), d);
    }

    /** 发布费支付状态：顺带主动查单，回调丢失时也能把需求转成 OPEN。 */
    public Map<String, Object> payStatus(Long userId, Long demandId) {
        BizWantDemand d = requireOwn(userId, demandId);
        BizPayment p = paymentService.pendingByWant(demandId);
        if (p == null) {
            // 复用窗口外/已失效的单子也要看一眼，好把「二维码过期」如实告诉前端
            p = paymentService.latestWantPayments(List.of(demandId)).get(demandId);
        }
        if (p != null) {
            p = paymentService.queryAndSync(p.getPayNo());
        }
        BizWantDemand latest = demandMapper.selectById(demandId);
        BigDecimal fee = latest == null ? BigDecimal.ZERO : feeOf(latest.getQuantity());
        Map<String, Object> data = payView(p, fee, latest == null ? d : latest);
        data.put("demand", view(latest == null ? d : latest, userId));
        return data;
    }

    /** 重新发起发布费支付（二维码过期或中途退出后继续支付）。 */
    public Map<String, Object> pay(Long userId, Long demandId, String channel) {
        return pay(userId, demandId, channel, "PC", null);
    }

    /** 同上，携带客户端类型与 IP，决定出二维码还是跳转收银台。 */
    @Transactional
    public Map<String, Object> pay(Long userId, Long demandId, String channel, String client, String clientIp) {
        BizWantDemand d = requireOwn(userId, demandId);
        if (!"PENDING_PAY".equals(d.getStatus())) {
            throw BizException.conflict("该求购已发布或已关闭，无需支付");
        }
        paymentService.closeWantPrepay(demandId);
        BigDecimal fee = feeOf(d.getQuantity());
        BizPayment p = paymentService.chargeWant(userId, demandId, fee, channel, client, clientIp);
        if ("PAID".equals(p.getStatus())) {
            d.setStatus("OPEN");
            d.setBoostUntil(LocalDateTime.now().plusDays(props.getWantBoostDays()));
            demandMapper.updateById(d);
        }
        Map<String, Object> data = payView(p, fee, d);
        data.put("demand", view(d, userId));
        return data;
    }

    public PageResult<Map<String, Object>> list(Long userId, Long schoolId, long page, long size) {
        return list(userId, schoolId, null, null, page, size);
    }

    /** 求购广场：只展示已发布且未过期的需求；支持 ISBN 精准筛选与书名关键字。 */
    public PageResult<Map<String, Object>> list(Long userId, Long schoolId, String isbn, String keyword,
                                                long page, long size) {
        sweepExpired();
        String cleanIsbn = isbn == null || isbn.isBlank() ? null : isbn.replaceAll("[^0-9Xx]", "").toUpperCase();
        String kw = keyword == null ? null : keyword.trim();
        LambdaQueryWrapper<BizWantDemand> q = new LambdaQueryWrapper<BizWantDemand>()
                .eq(BizWantDemand::getStatus, "OPEN")
                .eq(schoolId != null && schoolId > 0, BizWantDemand::getSchoolId, schoolId)
                .eq(cleanIsbn != null && !cleanIsbn.isEmpty(), BizWantDemand::getIsbn, cleanIsbn)
                .like(kw != null && !kw.isEmpty(), BizWantDemand::getTitle, kw)
                .last("ORDER BY CASE WHEN boost_until IS NOT NULL AND boost_until > CURRENT_TIMESTAMP "
                        + "THEN 0 ELSE 1 END ASC, boost_until DESC, id DESC");
        Page<BizWantDemand> p = demandMapper.selectPage(new Page<>(page, size), q);
        return new PageResult<>(views(p.getRecords(), userId), p.getTotal(), page, size);
    }

    public PageResult<Map<String, Object>> mine(Long userId, long page, long size) {
        sweepExpired();
        Page<BizWantDemand> p = demandMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizWantDemand>()
                        .eq(BizWantDemand::getBuyerId, userId)
                        .orderByDesc(BizWantDemand::getId));
        return new PageResult<>(views(p.getRecords(), userId), p.getTotal(), page, size);
    }

    public void close(Long userId, Long demandId) {
        BizWantDemand d = requireOwn(userId, demandId);
        if (!"OPEN".equals(d.getStatus()) && !"PENDING_PAY".equals(d.getStatus())) {
            throw BizException.conflict("只有求购中或待支付的求购可以关闭");
        }
        if ("PENDING_PAY".equals(d.getStatus())) {
            // 未付款的草稿：顺手关掉微信预支付单，避免用户对着已关闭的求购付款
            paymentService.closeWantPrepay(d.getId());
        }
        d.setStatus("CLOSED");
        demandMapper.updateById(d);
    }

    /**
     * 自动匹配：返回当前卖家「在售且与该求购匹配」的商品。
     * 匹配规则是先 ISBN（求购入参优先，其次教材 ISBN），没有 ISBN 时按书名包含匹配。
     * 前端只有在 matches 非空时才显示「我能卖」。
     */
    public Map<String, Object> matches(Long userId, Long demandId) {
        BizWantDemand d = demandMapper.selectById(demandId);
        if (d == null) {
            throw BizException.notFound("求购需求不存在");
        }
        List<BizListing> hits = matchingListings(userId, d);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("demand", view(d, userId));
        m.put("matches", listingViews(hits));
        m.put("canReply", !hits.isEmpty());
        m.put("matchBy", d.getIsbn() == null || d.getIsbn().isBlank() ? "TITLE" : "ISBN");
        return m;
    }

    /** 卖家在售、且与该求购匹配的商品列表。 */
    public List<BizListing> matchingListings(Long sellerId, BizWantDemand d) {
        List<BizListing> mine = listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getSellerId, sellerId)
                .eq(BizListing::getStatus, ListingService.STATUS_ON_SALE)
                .orderByDesc(BizListing::getId));
        if (mine.isEmpty()) {
            return List.of();
        }
        Set<Long> bookIds = mine.stream().map(BizListing::getTextbookId)
                .filter(id -> id != null && id > 0).collect(Collectors.toSet());
        Map<Long, SysTextbook> books = bookIds.isEmpty() ? Map.of()
                : textbookMapper.selectBatchIds(bookIds).stream()
                .collect(Collectors.toMap(SysTextbook::getId, x -> x));
        return matchFrom(mine, books, d);
    }

    /** 纯内存匹配：先 ISBN，没有 ISBN 再按书名包含（列表页批量算匹配数也走这里，避免 N+1） */
    private List<BizListing> matchFrom(List<BizListing> mine, Map<Long, SysTextbook> books, BizWantDemand d) {
        String demandIsbn = d.getIsbn() == null ? "" : d.getIsbn().trim();
        String title = d.getTitle() == null ? "" : d.getTitle().trim();
        List<BizListing> out = new ArrayList<>();
        for (BizListing l : mine) {
            SysTextbook b = books.get(l.getTextbookId());
            String listingIsbn = b == null || b.getIsbn13() == null ? "" : b.getIsbn13().trim();
            if (!demandIsbn.isEmpty()) {
                if (demandIsbn.equalsIgnoreCase(listingIsbn)) {
                    out.add(l);
                }
                continue;
            }
            String bookTitle = b == null || b.getTitle() == null ? "" : b.getTitle();
            if ((!title.isEmpty() && (l.getTitle() != null && l.getTitle().contains(title)))
                    || (!title.isEmpty() && bookTitle.contains(title))) {
                out.add(l);
            }
        }
        return out;
    }

    @Transactional
    public BizWantReply reply(Long userId, Long demandId, BigDecimal price, String message) {
        return reply(userId, demandId, null, price, message);
    }

    @Transactional
    public BizWantReply reply(Long userId, Long demandId, Long listingId, BigDecimal price, String message) {
        identityService.requireTradePermission(userId);
        BizWantDemand d = demandMapper.selectById(demandId);
        if (d == null) {
            throw BizException.notFound("求购需求不存在");
        }
        if (!"OPEN".equals(d.getStatus())) {
            throw BizException.conflict("该求购已结束，不能再应征");
        }
        if (d.getBuyerId().equals(userId)) {
            throw BizException.badRequest("不能应征自己的求购");
        }
        List<BizListing> hits = matchingListings(userId, d);
        if (hits.isEmpty()) {
            throw BizException.conflict("你还没有与该求购匹配的在售教材，请先上架再应征");
        }
        if (listingId != null && hits.stream().noneMatch(l -> l.getId().equals(listingId))) {
            throw BizException.badRequest("所选教材与这条求购不匹配");
        }
        Long exists = replyMapper.selectCount(new LambdaQueryWrapper<BizWantReply>()
                .eq(BizWantReply::getDemandId, demandId).eq(BizWantReply::getSellerId, userId));
        if (exists != null && exists > 0) {
            throw BizException.conflict("你已经应征过这条求购");
        }
        BizWantReply r = new BizWantReply();
        r.setDemandId(demandId);
        r.setSellerId(userId);
        r.setPrice(price == null ? BigDecimal.ZERO : price);
        r.setMessage(message == null ? "" : message.trim());
        r.setStatus("PENDING");
        r.setCreatedAt(LocalDateTime.now());
        try {
            replyMapper.insert(r);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw BizException.conflict("你已经应征过这条求购");
        }
        return r;
    }

    public List<Map<String, Object>> replies(Long userId, Long demandId) {
        BizWantDemand d = demandMapper.selectById(demandId);
        if (d == null) {
            throw BizException.notFound("求购需求不存在");
        }
        boolean owner = d.getBuyerId().equals(userId);
        List<BizWantReply> list = replyMapper.selectList(new LambdaQueryWrapper<BizWantReply>()
                .eq(BizWantReply::getDemandId, demandId)
                .eq(!owner, BizWantReply::getSellerId, userId)
                .orderByDesc(BizWantReply::getId));
        return replyViews(list);
    }

    @Transactional
    public Map<String, Object> accept(Long userId, Long replyId) {
        BizWantReply r = replyMapper.selectById(replyId);
        if (r == null) {
            throw BizException.notFound("应征记录不存在");
        }
        BizWantDemand d = requireOwn(userId, r.getDemandId());
        if (!"OPEN".equals(d.getStatus())) {
            throw BizException.conflict("该求购已结束");
        }
        if (!"PENDING".equals(r.getStatus())) {
            throw BizException.conflict("该应征已处理");
        }
        r.setStatus("ACCEPTED");
        replyMapper.updateById(r);
        // 其他应征统一置为未选中，避免买家再点
        for (BizWantReply other : replyMapper.selectList(new LambdaQueryWrapper<BizWantReply>()
                .eq(BizWantReply::getDemandId, d.getId()).ne(BizWantReply::getId, r.getId()))) {
            other.setStatus("REJECTED");
            replyMapper.updateById(other);
        }
        d.setStatus("MATCHED");
        demandMapper.updateById(d);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("demand", view(d, userId));
        data.put("reply", replyViews(List.of(r)).get(0));
        return data;
    }

    public void reject(Long userId, Long replyId) {
        BizWantReply r = replyMapper.selectById(replyId);
        if (r == null) {
            throw BizException.notFound("应征记录不存在");
        }
        requireOwn(userId, r.getDemandId());
        if (!"PENDING".equals(r.getStatus())) {
            throw BizException.conflict("该应征已处理");
        }
        r.setStatus("REJECTED");
        replyMapper.updateById(r);
    }

    public PageResult<Map<String, Object>> myReplies(Long userId, long page, long size) {
        Page<BizWantReply> p = replyMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizWantReply>()
                        .eq(BizWantReply::getSellerId, userId)
                        .orderByDesc(BizWantReply::getId));
        List<Map<String, Object>> rows = replyViews(p.getRecords());
        // 补上需求标题，卖家要能看出应征的是哪本书
        Set<Long> ids = p.getRecords().stream().map(BizWantReply::getDemandId).collect(Collectors.toSet());
        Map<Long, BizWantDemand> dm = ids.isEmpty() ? Map.of()
                : demandMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(BizWantDemand::getId, x -> x));
        for (Map<String, Object> row : rows) {
            BizWantDemand d = dm.get(((Number) row.get("demandId")).longValue());
            row.put("demandTitle", d == null ? "" : d.getTitle());
            row.put("demandStatus", d == null ? "" : d.getStatus());
        }
        return new PageResult<>(rows, p.getTotal(), page, size);
    }

    // ------------------------------------------------------------------ 内部

    /**
     * 到期处理：把过期的 OPEN 需求置 CLOSED 并通知买家；对「24 小时内到期」的未提醒需求
     * 发一次提醒。定时任务与列表/详情接口都会调用，保证即使定时器没跑也不会展示过期求购。
     */
    @Transactional
    public void sweepExpired() {
        LocalDateTime now = LocalDateTime.now();
        List<BizWantDemand> expired = demandMapper.selectList(new LambdaQueryWrapper<BizWantDemand>()
                .eq(BizWantDemand::getStatus, "OPEN")
                .isNotNull(BizWantDemand::getExpireAt)
                .lt(BizWantDemand::getExpireAt, now));
        for (BizWantDemand d : expired) {
            d.setStatus("CLOSED");
            demandMapper.updateById(d);
            noticeService.push(d.getBuyerId(), "WANT", "求购已到期",
                    "你的求购《" + d.getTitle() + "》已到期自动关闭，可一键重新发布。", "WANT", d.getId());
        }
        List<BizWantDemand> due = demandMapper.selectList(new LambdaQueryWrapper<BizWantDemand>()
                .eq(BizWantDemand::getStatus, "OPEN")
                .eq(BizWantDemand::getReminded, 0)
                .isNotNull(BizWantDemand::getRemindAt)
                .le(BizWantDemand::getRemindAt, now));
        for (BizWantDemand d : due) {
            d.setReminded(1);
            demandMapper.updateById(d);
            noticeService.push(d.getBuyerId(), "WANT", "求购即将到期",
                    "你的求购《" + d.getTitle() + "》将在 24 小时内到期，到期后自动关闭。", "WANT", d.getId());
        }
    }

    /** 列表卡片里的在售商品（匹配结果、我的应征用）。 */
    private List<Map<String, Object>> listingViews(List<BizListing> list) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizListing l : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("title", l.getTitle());
            m.put("price", l.getPrice());
            m.put("coverUrl", l.getCoverUrl());
            m.put("condition", l.getConditionLevel());
            m.put("status", l.getStatus());
            m.put("textbookId", l.getTextbookId());
            rows.add(m);
        }
        return rows;
    }

    private String normalizeIsbn(String isbn) {
        if (isbn == null || isbn.isBlank()) {
            return "";
        }
        String clean = isbn.replaceAll("[^0-9Xx]", "").toUpperCase();
        if (clean.length() != 10 && clean.length() != 13) {
            throw BizException.badRequest("ISBN 应为 10 位或 13 位");
        }
        return clean;
    }

    private String normalizeCondition(String condition) {
        if (condition == null || condition.isBlank()) {
            return "GOOD";
        }
        String c = condition.trim().toUpperCase();
        if (!ListingService.CONDITIONS.contains(c)) {
            throw BizException.badRequest("成色取值不合法：" + condition);
        }
        return c;
    }

    private String normalizeVideo(String videoUrl) {
        if (videoUrl == null || videoUrl.isBlank()) {
            return "";
        }
        String url = videoUrl.trim();
        if (url.length() > 255) {
            throw BizException.badRequest("视频地址过长，请重新上传");
        }
        if (!url.startsWith("/") && !url.startsWith("http://") && !url.startsWith("https://")) {
            throw BizException.badRequest("视频地址不合法：" + url);
        }
        return url;
    }

    /** 截止时间：默认 7 天后；允许 1 小时到 60 天之间。 */
    private LocalDateTime normalizeExpire(LocalDateTime expireAt) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expire = expireAt == null ? now.plusDays(DEFAULT_EXPIRE_DAYS) : expireAt;
        if (expire.isBefore(now.plusHours(1))) {
            throw BizException.badRequest("截止时间至少要在 1 小时之后");
        }
        if (expire.isAfter(now.plusDays(MAX_EXPIRE_DAYS))) {
            throw BizException.badRequest("截止时间最长为 " + MAX_EXPIRE_DAYS + " 天");
        }
        return expire;
    }

    private BizWantDemand requireOwn(Long userId, Long demandId) {
        BizWantDemand d = demandMapper.selectById(demandId);
        if (d == null) {
            throw BizException.notFound("求购需求不存在");
        }
        if (!d.getBuyerId().equals(userId)) {
            throw BizException.forbidden("只能操作自己发布的求购");
        }
        return d;
    }

    private BigDecimal feeOf(Integer quantity) {
        int qty = quantity == null || quantity < 1 ? 1 : quantity;
        // v1.4：加急置顶按 app.want-boost-price × 册数计费；旧 want-price-per-copy 仅保留兼容不再使用
        return BigDecimal.valueOf(props.getWantBoostPrice())
                .multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
    }

    /** 图片选填、张数不限（只去重）：只接受上传接口返回的站内路径或 http 链接。 */
    private List<String> normalizeImages(List<String> images) {
        if (images == null || images.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String raw : images) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String url = raw.trim();
            if (url.length() > 255) {
                throw BizException.badRequest("图片地址过长，请重新上传");
            }
            if (!url.startsWith("/") && !url.startsWith("http://") && !url.startsWith("https://")) {
                throw BizException.badRequest("图片地址不合法：" + url);
            }
            if (!out.contains(url)) {
                out.add(url);
            }
        }
        return out;
    }

    private void saveImages(Long demandId, List<String> pics) {
        for (int i = 0; i < pics.size(); i++) {
            BizWantImage img = new BizWantImage();
            img.setDemandId(demandId);
            img.setUrl(pics.get(i));
            img.setSortNo(i);
            imageMapper.insert(img);
        }
    }

    private List<String> imagesOf(Long demandId) {
        return imageMapper.selectList(new LambdaQueryWrapper<BizWantImage>()
                        .eq(BizWantImage::getDemandId, demandId)
                        .orderByAsc(BizWantImage::getSortNo))
                .stream().map(BizWantImage::getUrl).collect(Collectors.toList());
    }

    /** 支付信息视图：native 出二维码，h5 / alipay_wap 出可跳转的收银台链接。 */
    private Map<String, Object> payView(BizPayment p, BigDecimal fee, BizWantDemand d) {
        Map<String, Object> data = new LinkedHashMap<>();
        boolean paid = p != null && "PAID".equals(p.getStatus());
        String mode = p == null ? "" : paymentService.payMode(p);
        data.put("fee", fee);
        data.put("payNo", p == null ? "" : p.getPayNo());
        data.put("payStatus", p == null ? "" : p.getStatus());
        data.put("payChannel", p == null ? "" : p.getChannel());
        data.put("demandStatus", d == null ? "" : d.getStatus());
        data.put("payMode", mode);
        data.put("redirectUrl", p == null ? "" : paymentService.redirectUrl(p));
        data.put("needPay", d != null && "PENDING_PAY".equals(d.getStatus()) && !paid);
        if (!paid && p != null && p.getPayUrl() != null && !p.getPayUrl().isBlank()) {
            data.put("codeUrl", p.getPayUrl());
            if ("native".equals(mode)) {
                data.put("qrImage", QrCodeUtil.pngBase64(p.getPayUrl(), 360));
            }
        }
        return data;
    }

    private List<Map<String, Object>> views(List<BizWantDemand> list, Long userId) {
        if (list.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> buyerIds = list.stream().map(BizWantDemand::getBuyerId).collect(Collectors.toSet());
        Map<Long, SysUser> users = userMapper.selectBatchIds(buyerIds).stream()
                .collect(Collectors.toMap(SysUser::getId, x -> x));
        Set<Long> textbookIds = list.stream().map(BizWantDemand::getTextbookId)
                .filter(id -> id != null && id > 0).collect(Collectors.toSet());
        Map<Long, SysTextbook> books = textbookIds.isEmpty() ? Map.of()
                : textbookMapper.selectBatchIds(textbookIds).stream()
                .collect(Collectors.toMap(SysTextbook::getId, x -> x));
        Map<Long, Long> replyCounts = new LinkedHashMap<>();
        for (BizWantReply r : replyMapper.selectList(new LambdaQueryWrapper<BizWantReply>()
                .in(BizWantReply::getDemandId, list.stream().map(BizWantDemand::getId).collect(Collectors.toSet())))) {
            replyCounts.merge(r.getDemandId(), 1L, Long::sum);
        }
        Set<Long> demandIds = list.stream().map(BizWantDemand::getId).collect(Collectors.toSet());
        Map<Long, List<String>> images = new LinkedHashMap<>();
        for (BizWantImage img : imageMapper.selectList(new LambdaQueryWrapper<BizWantImage>()
                .in(BizWantImage::getDemandId, demandIds)
                .orderByAsc(BizWantImage::getSortNo))) {
            images.computeIfAbsent(img.getDemandId(), k -> new ArrayList<>()).add(img.getUrl());
        }
        Map<Long, BizPayment> pays = paymentService.latestWantPayments(demandIds);
        // 浏览者自己的在售商品一次取回，用于给每条求购算「我能卖」的匹配数（避免逐条查询）
        List<BizListing> myListings = new ArrayList<>();
        Map<Long, SysTextbook> myBooks = Map.of();
        if (userId != null) {
            myListings = listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                    .eq(BizListing::getSellerId, userId)
                    .eq(BizListing::getStatus, ListingService.STATUS_ON_SALE));
            Set<Long> myBookIds = myListings.stream().map(BizListing::getTextbookId)
                    .filter(id -> id != null && id > 0).collect(Collectors.toSet());
            myBooks = myBookIds.isEmpty() ? Map.of()
                    : textbookMapper.selectBatchIds(myBookIds).stream()
                    .collect(Collectors.toMap(SysTextbook::getId, x -> x));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizWantDemand d : list) {
            Map<String, Object> row = view(d, userId, users.get(d.getBuyerId()), books.get(d.getTextbookId()),
                    replyCounts.getOrDefault(d.getId(), 0L),
                    images.getOrDefault(d.getId(), List.of()), pays.get(d.getId()));
            int myMatchCount = 0;
            if (userId != null && !userId.equals(d.getBuyerId()) && !myListings.isEmpty()) {
                myMatchCount = matchFrom(myListings, myBooks, d).size();
            }
            row.put("myMatchCount", myMatchCount);
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> view(BizWantDemand d, Long userId) {
        SysUser buyer = userMapper.selectById(d.getBuyerId());
        SysTextbook book = d.getTextbookId() != null && d.getTextbookId() > 0
                ? textbookMapper.selectById(d.getTextbookId()) : null;
        Long count = replyMapper.selectCount(new LambdaQueryWrapper<BizWantReply>()
                .eq(BizWantReply::getDemandId, d.getId()));
        return view(d, userId, buyer, book, count == null ? 0L : count,
                imagesOf(d.getId()), paymentService.latestWantPayments(List.of(d.getId())).get(d.getId()));
    }

    private Map<String, Object> view(BizWantDemand d, Long userId, SysUser buyer, SysTextbook book,
                                     long replyCount, List<String> images, BizPayment pay) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("title", d.getTitle());
        m.put("textbookId", d.getTextbookId());
        m.put("isbn", d.getIsbn() == null ? "" : d.getIsbn());
        m.put("bookCover", book == null ? "" : book.getCoverUrl());
        m.put("priceMin", d.getPriceMin());
        m.put("priceMax", d.getPriceMax());
        m.put("quantity", d.getQuantity());
        m.put("conditionLevel", d.getConditionLevel());
        m.put("videoUrl", d.getVideoUrl() == null ? "" : d.getVideoUrl());
        m.put("status", d.getStatus());
        m.put("note", d.getNote());
        m.put("expireAt", d.getExpireAt());
        m.put("expired", d.getExpireAt() != null && d.getExpireAt().isBefore(LocalDateTime.now()));
        m.put("images", images == null ? List.of() : images);
        m.put("fee", feeOf(d.getQuantity()));
        LocalDateTime now = LocalDateTime.now();
        boolean boosted = "OPEN".equals(d.getStatus()) && d.getBoostUntil() != null
                && d.getBoostUntil().isAfter(now);
        m.put("boosted", boosted);
        m.put("boostUntil", d.getBoostUntil());
        m.put("boostPrice", props.getWantBoostPrice());
        m.put("payNo", pay == null ? "" : pay.getPayNo());
        m.put("payStatus", pay == null ? "" : pay.getStatus());
        m.put("schoolId", d.getSchoolId());
        m.put("createdAt", d.getCreatedAt());
        m.put("buyerId", d.getBuyerId());
        m.put("buyerName", buyer == null ? "同学" : buyer.getNickname());
        m.put("replyCount", replyCount);
        m.put("mine", userId != null && userId.equals(d.getBuyerId()));
        m.put("myMatchCount", userId != null && !userId.equals(d.getBuyerId())
                ? matchingListings(userId, d).size() : 0);
        return m;
    }

    private List<Map<String, Object>> replyViews(List<BizWantReply> list) {
        if (list.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> sellerIds = list.stream().map(BizWantReply::getSellerId).collect(Collectors.toSet());
        Map<Long, SysUser> users = userMapper.selectBatchIds(sellerIds).stream()
                .collect(Collectors.toMap(SysUser::getId, x -> x));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizWantReply r : list) {
            SysUser u = users.get(r.getSellerId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("demandId", r.getDemandId());
            m.put("sellerId", r.getSellerId());
            m.put("sellerName", u == null ? "同学" : u.getNickname());
            m.put("sellerPhone", mask(u == null ? "" : u.getPhone()));
            m.put("price", r.getPrice());
            m.put("message", r.getMessage());
            m.put("status", r.getStatus());
            m.put("createdAt", r.getCreatedAt());
            rows.add(m);
        }
        return rows;
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone == null ? "" : phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
