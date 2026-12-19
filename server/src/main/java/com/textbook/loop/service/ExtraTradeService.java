package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.*;
import com.textbook.loop.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 商品照片（打磨清单第 4 条：封面 / 封底 / 出版日期页 / 随机四页正文）与买卖私信。
 */
@Service
public class ExtraTradeService {

    private final BizListingMapper listingMapper;
    private final BizListingPhotoMapper photoMapper;
    private final BizConversationMapper conversationMapper;
    private final BizMessageMapper messageMapper;
    private final SysUserMapper userMapper;
    private final BizOrdersMapper ordersMapper;
    private final SysContentAuditMapper auditMapper;
    private final NoticeService noticeService;
    private final TradeRiskService tradeRiskService;

    public ExtraTradeService(BizListingMapper listingMapper, BizListingPhotoMapper photoMapper,
                             BizConversationMapper conversationMapper, BizMessageMapper messageMapper,
                             SysUserMapper userMapper, BizOrdersMapper ordersMapper,
                             SysContentAuditMapper auditMapper, NoticeService noticeService,
                             TradeRiskService tradeRiskService) {
        this.listingMapper = listingMapper;
        this.photoMapper = photoMapper;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.userMapper = userMapper;
        this.ordersMapper = ordersMapper;
        this.auditMapper = auditMapper;
        this.noticeService = noticeService;
        this.tradeRiskService = tradeRiskService;
    }

    // ------------------------------------------------------------------ 照片

    /** 必传类型：COVER / BACK / PUBLISH_DATE / CONTENT1..4 至少各一张，缺哪类就提示哪类。 */
    private static final List<String> REQUIRED = List.of("COVER", "BACK", "PUBLISH_DATE");
    private static final Set<String> ALLOWED = Set.of("COVER", "BACK", "PUBLISH_DATE",
            "CONTENT1", "CONTENT2", "CONTENT3", "CONTENT4", "EXTRA");

    public record PhotoItem(String type, String url) {
    }

    @Transactional
    public Map<String, Object> savePhotos(Long ownerId, Long listingId, List<PhotoItem> photos) {
        BizListing listing = listingMapper.selectById(listingId);
        if (listing == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!listing.getSellerId().equals(ownerId)) {
            throw BizException.forbidden("只能操作自己的商品");
        }
        if (photos == null || photos.isEmpty()) {
            throw BizException.badRequest("请至少上传一张照片");
        }
        photoMapper.delete(new LambdaQueryWrapper<BizListingPhoto>().eq(BizListingPhoto::getListingId, listingId));

        int sort = 0;
        String cover = "";
        for (PhotoItem item : photos) {
            String type = item.type() == null ? "EXTRA" : item.type().toUpperCase();
            if (!ALLOWED.contains(type)) {
                throw BizException.badRequest("不支持的照片类型：" + type);
            }
            if (item.url() == null || item.url().isBlank()) {
                throw BizException.badRequest("照片地址不能为空");
            }
            BizListingPhoto photo = new BizListingPhoto();
            photo.setListingId(listingId);
            photo.setPhotoType(type);
            photo.setUrl(item.url().trim());
            photo.setSortNo(sort++);
            photoMapper.insert(photo);
            if ("COVER".equals(type) && cover.isEmpty()) {
                cover = item.url().trim();
            }
        }
        if (cover.isEmpty() && !photos.isEmpty()) {
            cover = photos.get(0).url();
        }
        listing.setCoverUrl(cover);
        listing.setImageCount(photos.size());
        listingMapper.updateById(listing);

        List<String> missing = REQUIRED.stream()
                .filter(t -> photos.stream().noneMatch(p -> t.equalsIgnoreCase(p.type())))
                .toList();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("count", photos.size());
        map.put("missing", missing);
        map.put("complete", missing.isEmpty());
        return map;
    }

    public List<BizListingPhoto> photosOf(Long listingId) {
        return photoMapper.selectList(new LambdaQueryWrapper<BizListingPhoto>()
                .eq(BizListingPhoto::getListingId, listingId)
                .orderByAsc(BizListingPhoto::getSortNo));
    }

    // ------------------------------------------------------------------ 私信

    /**
     * 打开（或创建）针对某商品的会话；同一买家同一商品只有一个会话。
     */
    @Transactional
    public BizConversation openConversation(Long buyerId, Long listingId) {
        BizListing listing = listingMapper.selectById(listingId);
        if (listing == null) {
            throw BizException.notFound("商品不存在");
        }
        if (listing.getSellerId().equals(buyerId)) {
            throw BizException.badRequest("不能与自己聊天，可先去商品详情页预览");
        }
        BizConversation conv = conversationMapper.selectOne(new LambdaQueryWrapper<BizConversation>()
                .eq(BizConversation::getListingId, listingId)
                .eq(BizConversation::getBuyerId, buyerId)
                .eq(BizConversation::getSellerId, listing.getSellerId())
                .last("limit 1"));
        if (conv == null) {
            conv = new BizConversation();
            conv.setListingId(listingId);
            conv.setBuyerId(buyerId);
            conv.setSellerId(listing.getSellerId());
            conv.setLastMessage("");
            conv.setLastAt(LocalDateTime.now());
            conv.setBuyerUnread(0);
            conv.setSellerUnread(0);
            conversationMapper.insert(conv);
        }
        return conv;
    }

    /**
     * 从订单打开与对方的会话：买家点了找卖家，卖家点了找买家。
     * 会话仍是「该商品 + 该买家 + 该卖家」这一条，所以买卖双方看到的是同一个聊天窗口。
     */
    @Transactional
    public BizConversation openConversationByOrder(Long userId, String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            throw BizException.badRequest("请传入订单号");
        }
        BizOrders order = ordersMapper.selectOne(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getOrderNo, orderNo.trim())
                .last("limit 1"));
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getBuyerId().equals(userId) && !order.getSellerId().equals(userId)) {
            throw BizException.forbidden("无权查看该订单");
        }
        BizConversation conv = conversationMapper.selectOne(new LambdaQueryWrapper<BizConversation>()
                .eq(BizConversation::getListingId, order.getListingId())
                .eq(BizConversation::getBuyerId, order.getBuyerId())
                .eq(BizConversation::getSellerId, order.getSellerId())
                .last("limit 1"));
        if (conv == null) {
            conv = new BizConversation();
            conv.setListingId(order.getListingId());
            conv.setBuyerId(order.getBuyerId());
            conv.setSellerId(order.getSellerId());
            conv.setLastMessage("");
            conv.setLastAt(LocalDateTime.now());
            conv.setBuyerUnread(0);
            conv.setSellerUnread(0);
            conversationMapper.insert(conv);
        }
        return conv;
    }

    public PageResult<Map<String, Object>> conversations(Long userId, long page, long size) {
        Page<BizConversation> p = conversationMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizConversation>()
                        .and(w -> w.eq(BizConversation::getBuyerId, userId).or().eq(BizConversation::getSellerId, userId))
                        .orderByDesc(BizConversation::getLastAt));
        List<BizConversation> records = p.getRecords();

        // 一次批量取回书名/封面与对方昵称：原来在循环里逐个 selectById，20 条会话就是 40 次查询
        Set<Long> listingIds = new HashSet<>();
        Set<Long> otherIds = new HashSet<>();
        for (BizConversation conv : records) {
            if (conv.getListingId() != null) {
                listingIds.add(conv.getListingId());
            }
            otherIds.add(conv.getBuyerId().equals(userId) ? conv.getSellerId() : conv.getBuyerId());
        }
        Map<Long, BizListing> listingMap = new HashMap<>();
        if (!listingIds.isEmpty()) {
            for (BizListing l : listingMapper.selectBatchIds(listingIds)) {
                listingMap.put(l.getId(), l);
            }
        }
        Map<Long, SysUser> userMap = new HashMap<>();
        if (!otherIds.isEmpty()) {
            for (SysUser u : userMapper.selectBatchIds(otherIds)) {
                userMap.put(u.getId(), u);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizConversation conv : records) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("conversation", conv);
            BizListing listing = listingMap.get(conv.getListingId());
            row.put("listingTitle", listing == null ? "" : listing.getTitle());
            row.put("listingCover", listing == null ? "" : listing.getCoverUrl());
            Long other = conv.getBuyerId().equals(userId) ? conv.getSellerId() : conv.getBuyerId();
            SysUser otherUser = userMap.get(other);
            row.put("otherName", otherUser == null ? "" : otherUser.getNickname());
            row.put("unread", conv.getBuyerId().equals(userId) ? conv.getBuyerUnread() : conv.getSellerUnread());
            rows.add(row);
        }
        return new PageResult<>(rows, p.getTotal(), page, size);
    }

    /** 私信未读合计：我作为买家收到的 + 我作为卖家收到的，供底部「消息」角标使用。 */
    public long unreadCount(Long userId) {
        return sumUnread("buyer_unread", "buyer_id", userId) + sumUnread("seller_unread", "seller_id", userId);
    }

    private long sumUnread(String column, String userColumn, Long userId) {
        List<Object> rows = conversationMapper.selectObjs(new QueryWrapper<BizConversation>()
                .select("COALESCE(SUM(" + column + "), 0)")
                .eq(userColumn, userId));
        Object v = rows.isEmpty() ? null : rows.get(0);
        return v instanceof Number n ? n.longValue() : 0L;
    }

    private Long extractRef(String extra) {
        if (extra == null || extra.isBlank()) {
            return 0L;
        }
        try {
            return Long.valueOf(extra.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private BizConversation requireParticipant(Long userId, Long conversationId) {
        BizConversation conv = conversationMapper.selectById(conversationId);
        if (conv == null) {
            throw BizException.notFound("会话不存在");
        }
        if (!conv.getBuyerId().equals(userId) && !conv.getSellerId().equals(userId)) {
            throw BizException.forbidden("无权访问该会话");
        }
        return conv;
    }

    /** 允许通过接口发送的消息类型：文本 + 约见/退款/签到 + 商品/订单信息卡。 */
    private static final Set<String> MESSAGE_TYPES = Set.of("TEXT", "LISTING_CARD", "ORDER_CARD",
            "MEET_CARD", "REFUND_CARD", "SIGN_CARD");

    /**
     * 会话里是否已经发过某条商品/订单信息卡：没发过时前端才会弹「把信息发给卖家」。
     * 商品卡 refId 用 listingId，订单卡用 orderId，与发送时的 extra 一致。
     */
    public boolean cardSent(Long userId, Long conversationId, String type, Long refId) {
        requireParticipant(userId, conversationId);
        String t = type == null ? "" : type.trim().toUpperCase();
        if (!"LISTING_CARD".equals(t) && !"ORDER_CARD".equals(t)) {
            throw BizException.badRequest("只能查询商品或订单信息卡");
        }
        if (refId == null || refId <= 0) {
            throw BizException.badRequest("缺少关联信息");
        }
        Long count = messageMapper.selectCount(new LambdaQueryWrapper<BizMessage>()
                .eq(BizMessage::getConversationId, conversationId)
                .eq(BizMessage::getMsgType, t)
                .eq(BizMessage::getRefId, refId));
        return count != null && count > 0;
    }

    public List<BizMessage> messages(Long userId, Long conversationId, Long afterId) {
        BizConversation conv = requireParticipant(userId, conversationId);
        List<BizMessage> list = messageMapper.selectList(new LambdaQueryWrapper<BizMessage>()
                .eq(BizMessage::getConversationId, conversationId)
                .gt(afterId != null && afterId > 0, BizMessage::getId, afterId)
                .orderByAsc(BizMessage::getId));
        // 打开会话即清自己的未读
        if (conv.getBuyerId().equals(userId)) {
            conv.setBuyerUnread(0);
        } else {
            conv.setSellerUnread(0);
        }
        conversationMapper.updateById(conv);
        return list;
    }

    @Transactional
    public BizMessage send(Long userId, Long conversationId, String type, String content, String extra) {
        BizConversation conv = requireParticipant(userId, conversationId);
        if (content == null || content.isBlank()) {
            throw BizException.badRequest("消息内容不能为空");
        }
        String t = (type == null || type.isBlank()) ? "TEXT" : type.trim().toUpperCase();
        if (!MESSAGE_TYPES.contains(t)) {
            throw BizException.badRequest("不支持的消息类型：" + type);
        }
        String original = content.trim();
        String stored = original;
        String riskLevel = TradeRiskService.LEVEL_LOW;
        String riskType = "";
        String riskReason = null;
        if ("TEXT".equals(t)) {
            TradeRiskService.RiskResult rr = tradeRiskService.analyze(original);
            stored = rr.content;
            riskLevel = rr.riskLevel;
            riskType = rr.riskType == null ? "" : rr.riskType;
            riskReason = rr.reason;
        }
        BizMessage msg = new BizMessage();
        msg.setConversationId(conversationId);
        msg.setSenderId(userId);
        msg.setMsgType(t);
        msg.setContent(stored);
        msg.setRefId(extractRef(extra));
        msg.setRiskLevel(riskLevel);
        msg.setRiskType(riskType);
        msg.setReadFlag(0);
        messageMapper.insert(msg);

        if (!TradeRiskService.LEVEL_LOW.equals(riskLevel)) {
            // 人工复核层：HIGH/MID 写审计（脱敏前原文 ≤500 字）
            SysContentAudit audit = new SysContentAudit();
            audit.setBizType("MESSAGE");
            audit.setBizId(msg.getId());
            audit.setUserId(userId);
            audit.setContent(original.length() > 500 ? original.substring(0, 500) : original);
            audit.setRiskLevel(riskLevel);
            audit.setReason("私信风控触发：" + riskType + (riskReason == null ? "" : "（" + riskReason + "）"));
            audit.setStatus("REVIEW");
            auditMapper.insert(audit);
            // 交易安全提醒：会话双方各通知一次
            String notice = "检测到消息包含联系方式或私下交易引导，已对联系方式做脱敏处理，请通过平台下单，私下交易无维权凭据。";
            Set<Long> targets = new LinkedHashSet<>();
            targets.add(conv.getBuyerId());
            targets.add(conv.getSellerId());
            for (Long uid : targets) {
                if (uid != null) {
                    noticeService.push(uid, "RISK", "交易安全提醒", notice, "MESSAGE", msg.getId());
                }
            }
        }

        conv.setLastMessage(stored);
        conv.setLastAt(LocalDateTime.now());
        if (conv.getBuyerId().equals(userId)) {
            conv.setSellerUnread((conv.getSellerUnread() == null ? 0 : conv.getSellerUnread()) + 1);
        } else {
            conv.setBuyerUnread((conv.getBuyerUnread() == null ? 0 : conv.getBuyerUnread()) + 1);
        }
        conversationMapper.updateById(conv);
        return msg;
    }
}

