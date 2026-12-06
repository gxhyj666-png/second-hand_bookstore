package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.domain.BizWantDemand;
import com.textbook.loop.domain.BizWantReply;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizWantDemandMapper;
import com.textbook.loop.mapper.BizWantReplyMapper;
import com.textbook.loop.mapper.SysTextbookMapper;
import com.textbook.loop.mapper.SysUserMapper;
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
 * 求购需求：买家按「2 元/本」付费发布（mock 支付），卖家应征，买家选定后线下成交。
 * 与商户收书（biz_recycle_*）方向相反：这里是「买家要书、卖家有书」。
 */
@Service
public class WantService {

    private final BizWantDemandMapper demandMapper;
    private final BizWantReplyMapper replyMapper;
    private final SysUserMapper userMapper;
    private final SysTextbookMapper textbookMapper;
    private final PaymentService paymentService;
    private final IdentityService identityService;
    private final AppProps props;

    public WantService(BizWantDemandMapper demandMapper, BizWantReplyMapper replyMapper,
                       SysUserMapper userMapper, SysTextbookMapper textbookMapper,
                       PaymentService paymentService, IdentityService identityService, AppProps props) {
        this.demandMapper = demandMapper;
        this.replyMapper = replyMapper;
        this.userMapper = userMapper;
        this.textbookMapper = textbookMapper;
        this.paymentService = paymentService;
        this.identityService = identityService;
        this.props = props;
    }

    @Transactional
    public Map<String, Object> publish(Long userId, Long textbookId, String title, BigDecimal priceMin,
                                       BigDecimal priceMax, Integer quantity, String note, String channel) {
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
        BigDecimal fee = BigDecimal.valueOf(props.getWantPricePerCopy())
                .multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
        BizPayment pay = paymentService.chargeScene(userId, "WANT", fee, channel);
        if (!"PAID".equals(pay.getStatus())) {
            throw BizException.conflict("求购发布费未支付，请先完成支付");
        }
        SysUser user = userMapper.selectById(userId);
        BizWantDemand d = new BizWantDemand();
        d.setBuyerId(userId);
        d.setSchoolId(user == null || user.getSchoolId() == null ? 1L : user.getSchoolId());
        d.setTextbookId(textbookId == null ? 0L : textbookId);
        d.setTitle(title.trim());
        d.setPriceMin(min);
        d.setPriceMax(max);
        d.setQuantity(qty);
        d.setStatus("OPEN");
        d.setNote(note == null ? "" : note.trim());
        demandMapper.insert(d);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("demand", view(d, null));
        data.put("fee", fee);
        data.put("payNo", pay.getPayNo());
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
        if (!"OPEN".equals(d.getStatus())) {
            throw BizException.conflict("只有开放中的求购可以关闭");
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
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizWantDemand d : list) {
            rows.add(view(d, userId, users.get(d.getBuyerId()), books.get(d.getTextbookId()),
                    replyCounts.getOrDefault(d.getId(), 0L)));
        }
        return rows;
    }

    private Map<String, Object> view(BizWantDemand d, Long userId) {
        SysUser buyer = userMapper.selectById(d.getBuyerId());
        SysTextbook book = d.getTextbookId() != null && d.getTextbookId() > 0
                ? textbookMapper.selectById(d.getTextbookId()) : null;
        Long count = replyMapper.selectCount(new LambdaQueryWrapper<BizWantReply>()
                .eq(BizWantReply::getDemandId, d.getId()));
        return view(d, userId, buyer, book, count == null ? 0L : count);
    }

    private Map<String, Object> view(BizWantDemand d, Long userId, SysUser buyer, SysTextbook book, long replyCount) {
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
