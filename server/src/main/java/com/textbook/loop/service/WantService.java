package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.domain.BizWantDemand;
import com.textbook.loop.domain.BizWantImage;
import com.textbook.loop.domain.BizWantReply;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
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
 * <p>图片为选填项（最多 6 张），用于说明品相诉求或参考书影。</p>
 */
@Service
public class WantService {

    private static final int MAX_IMAGES = 6;

    private final BizWantDemandMapper demandMapper;
    private final BizWantReplyMapper replyMapper;
    private final BizWantImageMapper imageMapper;
    private final SysUserMapper userMapper;
    private final SysTextbookMapper textbookMapper;
    private final PaymentService paymentService;
    private final IdentityService identityService;
    private final AppProps props;

    public WantService(BizWantDemandMapper demandMapper, BizWantReplyMapper replyMapper,
                       BizWantImageMapper imageMapper, SysUserMapper userMapper,
                       SysTextbookMapper textbookMapper, PaymentService paymentService,
                       IdentityService identityService, AppProps props) {
        this.demandMapper = demandMapper;
        this.replyMapper = replyMapper;
        this.imageMapper = imageMapper;
        this.userMapper = userMapper;
        this.textbookMapper = textbookMapper;
        this.paymentService = paymentService;
        this.identityService = identityService;
        this.props = props;
    }

    /**
     * 发布求购：先创建待支付需求，再发起发布费支付。
     * 返回 {@code needPay=true} 时前端需要展示二维码，付完再轮询 {@link #payStatus}。
     */
    @Transactional
    public Map<String, Object> publish(Long userId, Long textbookId, String title, BigDecimal priceMin,
                                       BigDecimal priceMax, Integer quantity, String note,
                                       List<String> images, String channel) {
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
        List<String> pics = normalizeImages(images);

        SysUser user = userMapper.selectById(userId);
        BizWantDemand d = new BizWantDemand();
        d.setBuyerId(userId);
        d.setSchoolId(user == null || user.getSchoolId() == null ? 1L : user.getSchoolId());
        d.setTextbookId(textbookId == null ? 0L : textbookId);
        d.setTitle(title.trim());
        d.setPriceMin(min);
        d.setPriceMax(max);
        d.setQuantity(qty);
        d.setStatus("PENDING_PAY");
        d.setNote(note == null ? "" : note.trim());
        demandMapper.insert(d);
        saveImages(d.getId(), pics);

        BigDecimal fee = feeOf(qty);
        BizPayment pay = paymentService.chargeWant(userId, d.getId(), fee, channel);
        if ("PAID".equals(pay.getStatus())) {
            d.setStatus("OPEN");
            demandMapper.updateById(d);
        }
        Map<String, Object> data = payView(pay, fee, d);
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
    @Transactional
    public Map<String, Object> pay(Long userId, Long demandId, String channel) {
        BizWantDemand d = requireOwn(userId, demandId);
        if (!"PENDING_PAY".equals(d.getStatus())) {
            throw BizException.conflict("该求购已发布或已关闭，无需支付");
        }
        paymentService.closeWantPrepay(demandId);
        BigDecimal fee = feeOf(d.getQuantity());
        BizPayment p = paymentService.chargeWant(userId, demandId, fee, channel);
        if ("PAID".equals(p.getStatus())) {
            d.setStatus("OPEN");
            demandMapper.updateById(d);
        }
        Map<String, Object> data = payView(p, fee, d);
        data.put("demand", view(d, userId));
        return data;
    }

    public PageResult<Map<String, Object>> list(Long userId, Long schoolId, long page, long size) {
        LambdaQueryWrapper<BizWantDemand> q = new LambdaQueryWrapper<BizWantDemand>()
                .eq(BizWantDemand::getStatus, "OPEN")
                .eq(schoolId != null && schoolId > 0, BizWantDemand::getSchoolId, schoolId)
                .orderByDesc(BizWantDemand::getId);
        Page<BizWantDemand> p = demandMapper.selectPage(new Page<>(page, size), q);
        return new PageResult<>(views(p.getRecords(), userId), p.getTotal(), page, size);
    }

    public PageResult<Map<String, Object>> mine(Long userId, long page, long size) {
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

    @Transactional
    public BizWantReply reply(Long userId, Long demandId, BigDecimal price, String message) {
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
        return BigDecimal.valueOf(props.getWantPricePerCopy())
                .multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
    }

    /** 图片选填：去掉空值、限制 6 张、只接受上传接口返回的站内路径或 http 链接。 */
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
        if (out.size() > MAX_IMAGES) {
            throw BizException.badRequest("求购图片最多 " + MAX_IMAGES + " 张");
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

    /** 支付信息视图：二维码只在待支付时返回，前端据此决定是否弹层。 */
    private Map<String, Object> payView(BizPayment p, BigDecimal fee, BizWantDemand d) {
        Map<String, Object> data = new LinkedHashMap<>();
        boolean paid = p != null && "PAID".equals(p.getStatus());
        data.put("fee", fee);
        data.put("payNo", p == null ? "" : p.getPayNo());
        data.put("payStatus", p == null ? "" : p.getStatus());
        data.put("payChannel", p == null ? "" : p.getChannel());
        data.put("demandStatus", d == null ? "" : d.getStatus());
        data.put("needPay", d != null && "PENDING_PAY".equals(d.getStatus()) && !paid);
        if (!paid && p != null && p.getPayUrl() != null && !p.getPayUrl().isBlank()) {
            data.put("codeUrl", p.getPayUrl());
            data.put("qrImage", QrCodeUtil.pngBase64(p.getPayUrl(), 360));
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
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizWantDemand d : list) {
            rows.add(view(d, userId, users.get(d.getBuyerId()), books.get(d.getTextbookId()),
                    replyCounts.getOrDefault(d.getId(), 0L),
                    images.getOrDefault(d.getId(), List.of()), pays.get(d.getId())));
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
        m.put("bookCover", book == null ? "" : book.getCoverUrl());
        m.put("priceMin", d.getPriceMin());
        m.put("priceMax", d.getPriceMax());
        m.put("quantity", d.getQuantity());
        m.put("status", d.getStatus());
        m.put("note", d.getNote());
        m.put("images", images == null ? List.of() : images);
        m.put("fee", feeOf(d.getQuantity()));
        m.put("payNo", pay == null ? "" : pay.getPayNo());
        m.put("payStatus", pay == null ? "" : pay.getStatus());
        m.put("schoolId", d.getSchoolId());
        m.put("createdAt", d.getCreatedAt());
        m.put("buyerId", d.getBuyerId());
        m.put("buyerName", buyer == null ? "同学" : buyer.getNickname());
        m.put("replyCount", replyCount);
        m.put("mine", userId != null && userId.equals(d.getBuyerId()));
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
