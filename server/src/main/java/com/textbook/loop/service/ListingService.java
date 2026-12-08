package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.*;
import com.textbook.loop.dto.ListingDetailView;
import com.textbook.loop.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 商品发布、检索、收藏、埋点。
 */
@Service
public class ListingService {

    public static final List<String> CONDITIONS = List.of("NEW", "LIKE_NEW", "GOOD", "FAIR", "POOR");

    /** 发布强制要求：封面、封底、版权页 + 4 张内页，共 7 张（视频可选）。 */
    public static final int REQUIRED_IMAGES = 7;

    /** 刚发布但还没上架。新商品默认停在这里，由卖家人工确认后上架，避免写错价格/照片直接对外。 */
    public static final String STATUS_OFFLINE = "OFFLINE";
    public static final String STATUS_ON_SALE = "ON_SALE";

    private final BizListingMapper listingMapper;
    private final BizListingImageMapper imageMapper;
    private final BizFavoriteMapper favoriteMapper;
    private final BizTrackEventMapper trackMapper;
    private final SysTextbookMapper textbookMapper;
    private final SysCourseMapper courseMapper;
    private final SysUserMapper userMapper;

    private final AiContentService contentService;

    public ListingService(BizListingMapper listingMapper, BizListingImageMapper imageMapper,
                          BizFavoriteMapper favoriteMapper, BizTrackEventMapper trackMapper,
                          SysTextbookMapper textbookMapper, SysCourseMapper courseMapper,
                          SysUserMapper userMapper, AiContentService contentService) {
        this.listingMapper = listingMapper;
        this.imageMapper = imageMapper;
        this.favoriteMapper = favoriteMapper;
        this.trackMapper = trackMapper;
        this.textbookMapper = textbookMapper;
        this.courseMapper = courseMapper;
        this.userMapper = userMapper;
        this.contentService = contentService;
    }

    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, "", false, 1);
    }

    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, videoUrl, false, 1);
    }

    @Transactional
    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl,
                              boolean isSet, Integer volumeCount) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, videoUrl,
                isSet, volumeCount, null, null);
    }

    /**
     * @param titleOverride         用户手填/修正后的书名（识别结果与手上的书不符时），空则用教材库的书名
     * @param originalPriceOverride 用户手填的教材原价，空则用教材库定价
     */
    @Transactional
    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl,
                              boolean isSet, Integer volumeCount, String titleOverride, BigDecimal originalPriceOverride) {
        SysTextbook book = textbookMapper.selectById(textbookId);
        if (book == null) {
            throw BizException.notFound("教材不存在，请先选择教材");
        }
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.badRequest("售价必须大于 0");
        }
        if (condition == null || condition.isBlank() || !CONDITIONS.contains(condition)) {
            throw BizException.badRequest("品相取值不合法：" + condition);
        }
        // 照片是硬性要求：7 张（封面/封底/版权页/内页 1-4），少一张都不许发布；视频仍可选
        List<String> photoUrls = cleanImages(images);
        BizListing l = new BizListing();
        l.setSellerId(sellerId);
        // 所属学校：优先跟课程走（同一本教材在不同学校不同课），没选课程就落卖家所在学校
        l.setSchoolId(resolveSchoolId(sellerId, courseId));
        l.setTextbookId(textbookId);
        l.setCourseId(courseId);
        l.setTitle(titleOf(book, titleOverride));
        // AI 内容审查（规则版）：高危词直接拒绝，中危词留痕等人工复核
        String auditText = l.getTitle() + " " + (description == null ? "" : description);
        contentService.assertAllowed(auditText);
        l.setPrice(price);
        l.setOriginalPrice(originalPriceOverride != null ? originalPriceOverride : book.getPrice());
        l.setConditionLevel(condition);
        l.setDescription(description);
        l.setCoverUrl(photoUrls.isEmpty() ? book.getCoverUrl() : photoUrls.get(0));
        l.setVideoUrl(videoUrl == null ? "" : videoUrl.trim());
        l.setImageCount(photoUrls.size());
        // 套装：整套按一件商品交易（不拆卖），册数只在套装时有意义
        l.setIsSet(isSet ? 1 : 0);
        l.setVolumeCount(normalizeVolume(isSet, volumeCount));
        l.setDorm(dorm);
        // 默认未上架：卖家先在自己的「我的发布」里核对价格与照片，再手动上架才对外可见
        l.setStatus(STATUS_OFFLINE);
        l.setViewCount(0);
        l.setFavoriteCount(0);
        l.setPublishedAt(LocalDateTime.now());
        listingMapper.insert(l);
        contentService.audit("LISTING", l.getId(), sellerId, auditText);

        if (!photoUrls.isEmpty()) {
            int sort = 0;
            for (String url : photoUrls) {
                BizListingImage img = new BizListingImage();
                img.setListingId(l.getId());
                img.setUrl(url);
                img.setSortNo(sort++);
                img.setCreatedAt(LocalDateTime.now());
                imageMapper.insert(img);
            }
        }
        return l;
    }

    public PageResult<BizListing> search(Long currentUserId, Long textbookId, Long courseId, String keyword,
                                         String condition, String sort, long page, long size, Long sellerId) {
        return search(currentUserId, textbookId, courseId, keyword, condition, sort, sellerId, null, null, page, size);
    }

    public PageResult<BizListing> search(Long currentUserId, Long textbookId, Long courseId, String keyword,
                                         String condition, String sort, Long sellerId,
                                         BigDecimal minPrice, BigDecimal maxPrice, long page, long size) {
        return search(currentUserId, textbookId, courseId, keyword, condition, sort, sellerId,
                minPrice, maxPrice, null, page, size);
    }

    /**
     * 带价格区间与校区过滤的检索。校园二手教材成交价集中在 5–50 元，买家常按「10 元以下 / 20–30 元」粗筛；
     * 必须在 SQL 里 ge/le 过滤，不能捞回整页再在内存里筛（否则分页和 total 都会算错）。
     * schoolId 为空表示不限定校区（老调用方与平台侧查询保持全量）。
     */
    public PageResult<BizListing> search(Long currentUserId, Long textbookId, Long courseId, String keyword,
                                         String condition, String sort, Long sellerId,
                                         BigDecimal minPrice, BigDecimal maxPrice, Long schoolId,
                                         long page, long size) {
        LambdaQueryWrapper<BizListing> q = new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getStatus, "ON_SALE")
                .eq(schoolId != null && schoolId > 0, BizListing::getSchoolId, schoolId)
                .eq(textbookId != null, BizListing::getTextbookId, textbookId)
                .eq(courseId != null, BizListing::getCourseId, courseId)
                .eq(condition != null && !condition.isBlank(), BizListing::getConditionLevel, condition)
                .eq(sellerId != null, BizListing::getSellerId, sellerId)
                .ge(minPrice != null, BizListing::getPrice, minPrice)
                .le(maxPrice != null, BizListing::getPrice, maxPrice)
                .like(keyword != null && !keyword.isBlank(), BizListing::getTitle, keyword)
                .ne(currentUserId != null, BizListing::getSellerId, currentUserId);
        applySort(q, sort);
        return PageResult.of(listingMapper.selectPage(Page.of(page, size), q));
    }

    private void applySort(LambdaQueryWrapper<BizListing> q, String sort) {
        String s = sort == null ? "relevance" : sort;
        // 加急只影响「综合/最新/最热」；价格排序必须严格按价格，否则用户按价格比价会被置顶商品打断
        switch (s) {
            case "price_asc" -> q.orderByAsc(BizListing::getPrice);
            case "price_desc" -> q.orderByDesc(BizListing::getPrice);
            case "hot" -> {
                // 加急商品（boost_until 未过期）排最前；DESC 下 NULL 排最后，H2/MySQL 行为一致
                q.orderByDesc(BizListing::getBoostUntil);
                q.orderByDesc(BizListing::getViewCount);
            }
            case "newest" -> {
                q.orderByDesc(BizListing::getBoostUntil);
                q.orderByDesc(BizListing::getPublishedAt);
            }
            default -> {
                q.orderByDesc(BizListing::getBoostUntil);
                q.orderByDesc(BizListing::getPublishedAt);
            }
        }
        q.orderByDesc(BizListing::getId);
    }

    public PageResult<BizListing> mine(Long sellerId, String status, long page, long size) {
        return PageResult.of(listingMapper.selectPage(Page.of(page, size), new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getSellerId, sellerId)
                .eq(status != null && !status.isBlank(), BizListing::getStatus, status)
                .orderByDesc(BizListing::getId)));
    }

    @Transactional
    public ListingDetailView detail(Long id, Long currentUserId) {
        BizListing l = listingMapper.selectById(id);
        if (l == null) {
            throw BizException.notFound("商品不存在或已下架");
        }
        // 浏览量 +1（演示用，真实系统应异步/计数服务）
        l.setViewCount((l.getViewCount() == null ? 0 : l.getViewCount()) + 1);
        listingMapper.updateById(l);

        SysTextbook book = textbookMapper.selectById(l.getTextbookId());
        SysCourse course = l.getCourseId() == null ? null : courseMapper.selectById(l.getCourseId());
        SysUser seller = userMapper.selectById(l.getSellerId());
        List<BizListingImage> images = imageMapper.selectList(new LambdaQueryWrapper<BizListingImage>()
                .eq(BizListingImage::getListingId, id).orderByAsc(BizListingImage::getSortNo));
        boolean favored = currentUserId != null && favoriteMapper.selectCount(new LambdaQueryWrapper<BizFavorite>()
                .eq(BizFavorite::getUserId, currentUserId)
                .eq(BizFavorite::getListingId, id)) > 0;
        return new ListingDetailView(l, book, course, ListingDetailView.SellerView.of(seller), images, favored);
    }

    /** 只改价格/描述等文字字段（「我的发布」里的快捷改价走这里）。 */
    @Transactional
    public BizListing update(Long userId, Long id, BigDecimal price, String description, String dorm, String videoUrl) {
        return update(userId, id, null, null, price, null, description, dorm, null, videoUrl, null, null);
    }

    /** 发布页整表单保存的旧签名（未涉及套装字段时使用，套装状态保持原值）。 */
    @Transactional
    public BizListing update(Long userId, Long id, Long textbookId, Long courseId, BigDecimal price,
                             String condition, String description, String dorm,
                             List<String> images, String videoUrl) {
        return update(userId, id, textbookId, courseId, price, condition, description, dorm,
                images, videoUrl, null, null);
    }

    /**
     * 编辑商品。传了 images 视为「发布页整表单保存」：教材、课程、品相、照片都会被覆盖；
     * 不传 images 只更新出现的标量字段（旧调用方如快捷改价仍可用）。
     */
    @Transactional
    public BizListing update(Long userId, Long id, Long textbookId, Long courseId, BigDecimal price,
                             String condition, String description, String dorm,
                             List<String> images, String videoUrl, Boolean isSet, Integer volumeCount) {
        return update(userId, id, textbookId, courseId, price, condition, description, dorm,
                images, videoUrl, isSet, volumeCount, null, null);
    }

    /**
     * 编辑商品。传了 images 视为「发布页整表单保存」：教材、课程、品相、照片都会被覆盖；
     * 不传 images 只更新出现的标量字段（旧调用方如快捷改价仍可用）。
     *
     * @param titleOverride         用户手填/修正后的书名，空则沿用教材库的书名
     * @param originalPriceOverride 用户手填的教材原价，空则沿用教材库定价
     */
    @Transactional
    public BizListing update(Long userId, Long id, Long textbookId, Long courseId, BigDecimal price,
                             String condition, String description, String dorm,
                             List<String> images, String videoUrl, Boolean isSet, Integer volumeCount,
                             String titleOverride, BigDecimal originalPriceOverride) {
        BizListing l = owned(userId, id);
        if (!STATUS_ON_SALE.equals(l.getStatus()) && !STATUS_OFFLINE.equals(l.getStatus())) {
            throw BizException.conflict("交易中或已售出的商品不可编辑");
        }
        boolean full = images != null;
        if (textbookId != null && !textbookId.equals(l.getTextbookId())) {
            SysTextbook book = textbookMapper.selectById(textbookId);
            if (book == null) {
                throw BizException.notFound("教材不存在，请先选择教材");
            }
            l.setTextbookId(textbookId);
            l.setTitle(titleOf(book, null));
            l.setOriginalPrice(book.getPrice());
        }
        // 用户改过书名 / 原价（第三方库识别不准或教材库定价不对）时以用户填的为准
        if (titleOverride != null && !titleOverride.isBlank()) {
            l.setTitle(titleOverride.trim());
        }
        if (originalPriceOverride != null) {
            l.setOriginalPrice(originalPriceOverride);
        }
        if (full) {
            // 整表单保存时课程允许被清空（选「不指定课程」），所属学校跟着课程重算
            l.setCourseId(courseId);
            l.setSchoolId(resolveSchoolId(userId, courseId));
        }
        if (price != null) {
            if (price.compareTo(BigDecimal.ZERO) <= 0) {
                throw BizException.badRequest("售价必须大于 0");
            }
            l.setPrice(price);
        }
        if (condition != null) {
            if (condition.isBlank() || !CONDITIONS.contains(condition)) {
                throw BizException.badRequest("品相取值不合法：" + condition);
            }
            l.setConditionLevel(condition);
        }
        if (description != null) {
            l.setDescription(description);
        }
        if (dorm != null) {
            l.setDorm(dorm);
        }
        if (videoUrl != null) {
            l.setVideoUrl(videoUrl.trim());
        }
        if (isSet != null) {
            l.setIsSet(isSet ? 1 : 0);
            l.setVolumeCount(normalizeVolume(isSet, volumeCount));
        } else if (volumeCount != null && Integer.valueOf(1).equals(l.getIsSet())) {
            // 只传册数（如批量改价之外的局部保存）也要走同一套校验
            l.setVolumeCount(normalizeVolume(true, volumeCount));
        }
        contentService.checkOrReject("LISTING", l.getId(), userId, l.getTitle() + " " + l.getDescription());
        if (full) {
            replaceImages(l, images);
        }
        listingMapper.updateById(l);
        return l;
    }

    /** 商品标题：用户手填优先，否则「教材名 + 版次」。 */
    private static String titleOf(SysTextbook book, String override) {
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        return book.getTitle() + (book.getEdition() == null || book.getEdition().isBlank() ? "" : " " + book.getEdition());
    }

    /**
     * 套装册数归一化：单册固定 1 册；成套必须 2-50 册（缺册的套书允许正常上架，
     * 由卖家在描述里写清缺哪一册，所以这里不校验"是否齐全"）。
     */
    public static int normalizeVolume(boolean isSet, Integer volumeCount) {
        if (!isSet) {
            return 1;
        }
        int n = volumeCount == null ? 0 : volumeCount;
        if (n < 2 || n > 50) {
            throw BizException.badRequest("成套书请填写册数（2-50 册）");
        }
        return n;
    }

    /** 过滤空白地址并要求至少 {@link #REQUIRED_IMAGES} 张，否则抛 40000。 */
    private List<String> cleanImages(List<String> images) {
        List<String> urls = images == null ? List.of() : images.stream()
                .filter(url -> url != null && !url.isBlank())
                .toList();
        if (urls.size() < REQUIRED_IMAGES) {
            throw BizException.badRequest("请上传 " + REQUIRED_IMAGES
                    + " 张教材照片（封面、封底、版权页和 4 张内页），当前 " + urls.size() + " 张");
        }
        return urls;
    }

    /** 整组替换照片：先删旧行再按顺序插新行，封面取第一张。 */
    private void replaceImages(BizListing listing, List<String> images) {
        List<String> urls = cleanImages(images);
        imageMapper.delete(new LambdaQueryWrapper<BizListingImage>()
                .eq(BizListingImage::getListingId, listing.getId()));
        int sort = 0;
        for (String url : urls) {
            BizListingImage img = new BizListingImage();
            img.setListingId(listing.getId());
            img.setUrl(url);
            img.setSortNo(sort++);
            img.setCreatedAt(LocalDateTime.now());
            imageMapper.insert(img);
        }
        listing.setCoverUrl(urls.get(0));
        listing.setImageCount(urls.size());
    }

    @Transactional
    public void offline(Long userId, Long id) {
        BizListing l = owned(userId, id);
        if (!"ON_SALE".equals(l.getStatus())) {
            throw BizException.conflict("当前状态不可下架");
        }
        l.setStatus("OFFLINE");
        listingMapper.updateById(l);
    }

    /** 重新上架：只有已下架（含刚发布还没上架）的商品可以再上架。 */
    @Transactional
    public void online(Long userId, Long id) {
        BizListing l = owned(userId, id);
        if (!STATUS_OFFLINE.equals(l.getStatus())) {
            throw BizException.conflict("只有在已下架的商品才能重新上架");
        }
        l.setStatus(STATUS_ON_SALE);
        // 上架时间按本次上架算，否则「最新发布」排序会把刚上架的书压到列表底部
        l.setPublishedAt(LocalDateTime.now());
        listingMapper.updateById(l);
    }

    /** 商品归属学校：课程优先（课程自带 school_id），否则卖家资料里的学校，兜底 1（演示主校区）。 */
    private Long resolveSchoolId(Long sellerId, Long courseId) {
        if (courseId != null && courseId > 0) {
            SysCourse course = courseMapper.selectById(courseId);
            if (course != null && course.getSchoolId() != null && course.getSchoolId() > 0) {
                return course.getSchoolId();
            }
        }
        if (sellerId != null) {
            SysUser seller = userMapper.selectById(sellerId);
            if (seller != null && seller.getSchoolId() != null && seller.getSchoolId() > 0) {
                return seller.getSchoolId();
            }
        }
        return 1L;
    }

    private BizListing owned(Long userId, Long id) {
        BizListing l = listingMapper.selectById(id);
        if (l == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!l.getSellerId().equals(userId)) {
            throw BizException.forbidden("只能操作自己的商品");
        }
        return l;
    }

    @Transactional
    public boolean toggleFavorite(Long userId, Long listingId) {
        BizListing l = listingMapper.selectById(listingId);
        if (l == null) {
            throw BizException.notFound("商品不存在");
        }
        BizFavorite exist = favoriteMapper.selectOne(new LambdaQueryWrapper<BizFavorite>()
                .eq(BizFavorite::getUserId, userId)
                .eq(BizFavorite::getListingId, listingId)
                .last("limit 1"));
        int count = l.getFavoriteCount() == null ? 0 : l.getFavoriteCount();
        if (exist != null) {
            favoriteMapper.deleteById(exist.getId());
            l.setFavoriteCount(Math.max(0, count - 1));
            listingMapper.updateById(l);
            return false;
        }
        BizFavorite f = new BizFavorite();
        f.setUserId(userId);
        f.setListingId(listingId);
        f.setCreatedAt(LocalDateTime.now());
        favoriteMapper.insert(f);
        l.setFavoriteCount(count + 1);
        listingMapper.updateById(l);
        return true;
    }

    public List<BizListing> favorites(Long userId) {
        List<Long> ids = favoriteMapper.selectList(new LambdaQueryWrapper<BizFavorite>()
                        .eq(BizFavorite::getUserId, userId).orderByDesc(BizFavorite::getId).last("limit 100"))
                .stream().map(BizFavorite::getListingId).toList();
        return ids.isEmpty() ? List.of() : listingMapper.selectBatchIds(ids);
    }

    public void track(Long userId, String event, String refType, Long refId, String page, String sessionId) {
        BizTrackEvent e = new BizTrackEvent();
        e.setUserId(userId);
        e.setEvent(event);
        e.setRefType(refType);
        e.setRefId(refId);
        e.setPage(page);
        e.setSessionId(sessionId);
        e.setCreatedAt(LocalDateTime.now());
        trackMapper.insert(e);
    }
}

