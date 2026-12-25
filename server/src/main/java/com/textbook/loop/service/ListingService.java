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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品发布、检索、收藏、埋点。
 */
@Service
public class ListingService {

    public static final List<String> CONDITIONS = List.of("NEW", "LIKE_NEW", "GOOD", "FAIR", "POOR");

    /** 发布底线：至少 1 张教材照片；7 张（封面、封底、版权页 + 4 张内页）只是建议，视频可选。 */
    public static final int REQUIRED_IMAGES = 1;

    /** 建议上传的照片张数（前端提示与文案用，不再作为硬性校验）。 */
    public static final int SUGGESTED_IMAGES = 7;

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
    private final SysSchoolMapper schoolMapper;
    private final SysCourseTextbookMapper mappingMapper;
    private final SysCourseGradeMapper courseGradeMapper;

    private final AiContentService contentService;

    public ListingService(BizListingMapper listingMapper, BizListingImageMapper imageMapper,
                          BizFavoriteMapper favoriteMapper, BizTrackEventMapper trackMapper,
                          SysTextbookMapper textbookMapper, SysCourseMapper courseMapper,
                          SysUserMapper userMapper, SysSchoolMapper schoolMapper,
                          SysCourseTextbookMapper mappingMapper, SysCourseGradeMapper courseGradeMapper,
                          AiContentService contentService) {
        this.listingMapper = listingMapper;
        this.imageMapper = imageMapper;
        this.favoriteMapper = favoriteMapper;
        this.trackMapper = trackMapper;
        this.textbookMapper = textbookMapper;
        this.courseMapper = courseMapper;
        this.userMapper = userMapper;
        this.schoolMapper = schoolMapper;
        this.mappingMapper = mappingMapper;
        this.courseGradeMapper = courseGradeMapper;
        this.contentService = contentService;
    }

    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, "", false, 1,
                null, null, LEGACY_PICKUP_PLACE, legacyPickupTime());
    }

    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, videoUrl, false, 1,
                null, null, LEGACY_PICKUP_PLACE, legacyPickupTime());
    }

    @Transactional
    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl,
                              boolean isSet, Integer volumeCount) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, videoUrl,
                isSet, volumeCount, null, null, LEGACY_PICKUP_PLACE, legacyPickupTime());
    }

    /** 兼容旧调用方（内部批量上架、单元测试）的签名：取书地点时间给默认值。对外接口走 14 参重载强校验。 */
    @Transactional
    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl,
                              boolean isSet, Integer volumeCount, String titleOverride, BigDecimal originalPriceOverride) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, videoUrl,
                isSet, volumeCount, titleOverride, originalPriceOverride, LEGACY_PICKUP_PLACE, legacyPickupTime());
    }

    /**
     * @param titleOverride         用户手填/修正后的书名（识别结果与手上的书不符时），空则用教材库的书名
     * @param originalPriceOverride 用户手填的教材原价，空则用教材库定价
     * @param pickupPlace           取书地点（需求要求上架时必填）
     * @param pickupTime            取书时间（需求要求上架时必填）
     */
    @Transactional
    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl,
                              boolean isSet, Integer volumeCount, String titleOverride, BigDecimal originalPriceOverride,
                              String pickupPlace, LocalDateTime pickupTime) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, videoUrl,
                isSet, volumeCount, titleOverride, originalPriceOverride, pickupPlace, pickupTime,
                null, null, null, null, null, null);
    }

    /** 发布（另带选填书籍信息：副标题/版次/出版日期/ISBN-10/分类/内容简介，来自 ISBN 识别结果可手改）。 */
    @Transactional
    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl,
                              boolean isSet, Integer volumeCount, String titleOverride, BigDecimal originalPriceOverride,
                              String pickupPlace, LocalDateTime pickupTime,
                              String bookSubtitle, String bookEdition, String bookPubDate,
                              String bookIsbn10, String bookCategory, String bookGist) {
        return publish(sellerId, textbookId, courseId, price, condition, description, dorm, images, videoUrl,
                isSet, volumeCount, titleOverride, originalPriceOverride, pickupPlace, pickupTime,
                bookSubtitle, bookEdition, bookPubDate, bookIsbn10, bookCategory, bookGist, null);
    }

    /**
     * v1.6：发布不再强制先落教材库。textbookId 为空/0 时按 ISBN（isbn13）或书名匹配教材表，
     * 匹配不上也允许发布（textbookId 记 0）；匹配上的仍挂在教材上。显式传入不存在的 textbookId 仍 40400。
     */
    @Transactional
    public BizListing publish(Long sellerId, Long textbookId, Long courseId, BigDecimal price, String condition,
                              String description, String dorm, List<String> images, String videoUrl,
                              boolean isSet, Integer volumeCount, String titleOverride, BigDecimal originalPriceOverride,
                              String pickupPlace, LocalDateTime pickupTime,
                              String bookSubtitle, String bookEdition, String bookPubDate,
                              String bookIsbn10, String bookCategory, String bookGist, String isbn13) {
        SysTextbook book;
        if (textbookId != null && textbookId > 0) {
            book = textbookMapper.selectById(textbookId);
            if (book == null) {
                throw BizException.notFound("教材不存在，请先选择教材");
            }
        } else {
            book = matchTextbook(isbn13, titleOverride);
        }
        long resolvedTextbookId = book == null ? 0L : book.getId();
        String resolvedTitle = titleOf(book, titleOverride);
        if (resolvedTitle.isEmpty()) {
            throw BizException.badRequest("请填写书名");
        }
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.badRequest("售价必须大于 0");
        }
        if (condition == null || condition.isBlank() || !CONDITIONS.contains(condition)) {
            throw BizException.badRequest("品相取值不合法：" + condition);
        }
        // 照片底线是 1 张：7 张（封面/封底/版权页/内页 1-4）只作建议，不强制；视频仍可选
        List<String> photoUrls = cleanImages(images);
        BizListing l = new BizListing();
        l.setSellerId(sellerId);
        // 商户账号在个体端发布的商品同样归到商铺名下，否则商户端按 merchant_id 查不到该商品/订单、无法核销
        l.setMerchantId(merchantIdOf(sellerId));
        // 所属学校：优先跟课程走（同一本教材在不同学校不同课），没选课程就落卖家所在学校
        l.setSchoolId(resolveSchoolId(sellerId, courseId));
        l.setTextbookId(resolvedTextbookId);
        l.setCourseId(courseId);
        l.setTitle(resolvedTitle);
        // AI 内容审查（规则版）：高危词直接拒绝，中危词留痕等人工复核
        String auditText = l.getTitle() + " " + (description == null ? "" : description);
        contentService.assertAllowed(auditText);
        l.setPrice(price);
        l.setOriginalPrice(originalPriceOverride != null ? originalPriceOverride
                : (book == null ? null : book.getPrice()));
        l.setConditionLevel(condition);
        l.setDescription(description);
        l.setCoverUrl(photoUrls.isEmpty() ? (book == null ? "" : book.getCoverUrl()) : photoUrls.get(0));
        l.setVideoUrl(videoUrl == null ? "" : videoUrl.trim());
        l.setImageCount(photoUrls.size());
        // 套装：整套按一件商品交易（不拆卖），册数只在套装时有意义
        l.setIsSet(isSet ? 1 : 0);
        l.setVolumeCount(normalizeVolume(isSet, volumeCount));
        l.setDorm(dorm);
        // 书籍补充信息全部选填：不填就落空串，不阻塞发布
        l.setBookSubtitle(normalizeText(bookSubtitle));
        l.setBookEdition(normalizeText(bookEdition));
        l.setBookPubDate(normalizeText(bookPubDate));
        l.setBookIsbn10(normalizeText(bookIsbn10));
        l.setBookCategory(normalizeText(bookCategory));
        l.setBookGist(normalizeText(bookGist));
        // 取书地点与时间是需求里的硬性字段：上架时就要写清去哪儿取、什么时候取
        l.setPickupPlace(requirePickupPlace(pickupPlace));
        l.setPickupTime(requirePickupTime(pickupTime));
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

    /** 兼容旧调用方的签名：不带检索范围（等价于本校）。 */
    public PageResult<BizListing> search(Long currentUserId, Long textbookId, Long courseId, String keyword,
                                         String condition, String sort, Long sellerId,
                                         BigDecimal minPrice, BigDecimal maxPrice, Long schoolId,
                                         long page, long size) {
        return search(currentUserId, textbookId, courseId, keyword, condition, sort, sellerId,
                minPrice, maxPrice, schoolId, null, page, size);
    }

    /**
     * 带价格区间与校区过滤的检索。校园二手教材成交价集中在 5–50 元，买家常按「10 元以下 / 20–30 元」粗筛；
     * 必须在 SQL 里 ge/le 过滤，不能捞回整页再在内存里筛（否则分页和 total 都会算错）。
     * schoolId 为空表示不限定校区（老调用方与平台侧查询保持全量）。
     */
    public PageResult<BizListing> search(Long currentUserId, Long textbookId, Long courseId, String keyword,
                                         String condition, String sort, Long sellerId,
                                         BigDecimal minPrice, BigDecimal maxPrice, Long schoolId,
                                         String scope, long page, long size) {
        return search(currentUserId, textbookId, courseId, keyword, condition, sort, sellerId,
                minPrice, maxPrice, schoolId, scope, null, null, page, size);
    }

    /**
     * v1.4 带经纬度的检索：新增 sort=distance（按用户位置到商品所属学校的 Haversine 距离升序，
     * 无坐标或无经纬度参数时退回默认排序）、sort=condition（成色 NEW→POOR）、sort=oldest（最早上架）。
     * distance 在 Java 内排序并手动分页（与 SchoolService 口径一致，不写 SQL 日期/距离函数）。
     */
    public PageResult<BizListing> search(Long currentUserId, Long textbookId, Long courseId, String keyword,
                                         String condition, String sort, Long sellerId,
                                         BigDecimal minPrice, BigDecimal maxPrice, Long schoolId,
                                         String scope, Double lat, Double lng, long page, long size) {
        return search(currentUserId, textbookId, courseId, keyword, condition, sort, sellerId,
                minPrice, maxPrice, schoolId, scope, lat, lng, null, null, null, page, size);
    }

    /**
     * v1.6 逐级找书检索：在原有条件上再按学院 / 专业 / 年级过滤；
     * 课程范围包含「直接挂该课程」与「未挂课程但教材属于该课程绑定教材」的在售商品。
     */
    public PageResult<BizListing> search(Long currentUserId, Long textbookId, Long courseId, String keyword,
                                         String condition, String sort, Long sellerId,
                                         BigDecimal minPrice, BigDecimal maxPrice, Long schoolId,
                                         String scope, Double lat, Double lng, Long collegeId, Long majorId,
                                         Long gradeId, long page, long size) {
        List<Long> scopeSchoolIds = resolveScopeSchoolIds(schoolId, scope);
        LambdaQueryWrapper<BizListing> q = new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getStatus, "ON_SALE")
                .eq(scopeSchoolIds == null && schoolId != null && schoolId > 0, BizListing::getSchoolId, schoolId)
                .in(scopeSchoolIds != null && !scopeSchoolIds.isEmpty(), BizListing::getSchoolId, scopeSchoolIds)
                .eq(textbookId != null, BizListing::getTextbookId, textbookId)
                .eq(condition != null && !condition.isBlank(), BizListing::getConditionLevel, condition)
                .eq(sellerId != null, BizListing::getSellerId, sellerId)
                .ge(minPrice != null, BizListing::getPrice, minPrice)
                .le(maxPrice != null, BizListing::getPrice, maxPrice)
                .like(keyword != null && !keyword.isBlank(), BizListing::getTitle, keyword)
                .ne(currentUserId != null, BizListing::getSellerId, currentUserId);
        if (courseId != null && courseId > 0) {
            List<Long> boundBookIds = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                            .eq(SysCourseTextbook::getCourseId, courseId))
                    .stream().map(SysCourseTextbook::getTextbookId).distinct().toList();
            if (boundBookIds.isEmpty()) {
                q.eq(BizListing::getCourseId, courseId);
            } else {
                q.and(w -> w.eq(BizListing::getCourseId, courseId)
                        .or(x -> x.eq(BizListing::getCourseId, 0L)
                                .in(BizListing::getTextbookId, boundBookIds)));
            }
        } else if (courseId != null) {
            q.eq(BizListing::getCourseId, courseId);
        }
        if ((collegeId != null && collegeId > 0) || (majorId != null && majorId > 0)
                || (gradeId != null && gradeId > 0)) {
            LambdaQueryWrapper<SysCourse> cq = new LambdaQueryWrapper<SysCourse>();
            if (collegeId != null && collegeId > 0) {
                cq.eq(SysCourse::getCollegeId, collegeId);
            }
            if (majorId != null && majorId > 0) {
                cq.eq(SysCourse::getMajorId, majorId);
            }
            if (schoolId != null && schoolId > 0) {
                cq.eq(SysCourse::getSchoolId, schoolId);
            }
            if (gradeId != null && gradeId > 0) {
                List<Long> gCourseIds = courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                                .eq(SysCourseGrade::getGradeId, gradeId))
                        .stream().map(SysCourseGrade::getCourseId).toList();
                if (gCourseIds.isEmpty()) {
                    return new PageResult<>(List.of(), 0, Math.max(1, page), Math.min(Math.max(1, size), 50));
                }
                cq.in(SysCourse::getId, gCourseIds);
            }
            List<Long> dirCourseIds = courseMapper.selectList(cq).stream().map(SysCourse::getId).toList();
            if (dirCourseIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, Math.max(1, page), Math.min(Math.max(1, size), 50));
            }
            List<Long> dirBookIds = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                            .in(SysCourseTextbook::getCourseId, dirCourseIds))
                    .stream().map(SysCourseTextbook::getTextbookId).distinct().toList();
            q.and(w -> {
                w.in(BizListing::getCourseId, dirCourseIds);
                if (!dirBookIds.isEmpty()) {
                    w.or(x -> x.eq(BizListing::getCourseId, 0L).in(BizListing::getTextbookId, dirBookIds));
                }
            });
        }
        String s = sort == null ? "relevance" : sort.trim().toLowerCase();
        boolean distanceSort = "distance".equals(s) && lat != null && lng != null
                && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;
        if (distanceSort) {
            List<BizListing> all = listingMapper.selectList(q);
            Map<Long, double[]> coords = schoolCoords(all, schoolId);
            boolean anyCoord = all.stream().anyMatch(l -> coordOf(coords, l.getSchoolId(), schoolId) != null);
            if (!anyCoord) {
                // 无任何学校坐标时退回默认排序（加急优先 → 最新 → id 倒序），同样手动分页
                all.sort((a, b) -> {
                    LocalDateTime ba = a.getBoostUntil();
                    LocalDateTime bb = b.getBoostUntil();
                    if (ba != null && bb == null) {
                        return -1;
                    }
                    if (ba == null && bb != null) {
                        return 1;
                    }
                    if (ba != null && bb != null && !ba.equals(bb)) {
                        return bb.compareTo(ba);
                    }
                    LocalDateTime pa = a.getPublishedAt();
                    LocalDateTime pb = b.getPublishedAt();
                    if (pa != null && pb != null && !pa.equals(pb)) {
                        return pb.compareTo(pa);
                    }
                    long ia = a.getId() == null ? 0 : a.getId();
                    long ib = b.getId() == null ? 0 : b.getId();
                    return Long.compare(ib, ia);
                });
                int p = (int) Math.max(1, page);
                int sz = (int) Math.max(1, Math.min(size, 50));
                int total = all.size();
                int from = (int) Math.min((long) (p - 1) * sz, total);
                int to = (int) Math.min((long) from + sz, total);
                List<BizListing> records = from >= to ? new ArrayList<>() : new ArrayList<>(all.subList(from, to));
                return new PageResult<>(records, total, p, sz);
            }
            double userLat = lat;
            double userLng = lng;
            all.sort((a, b) -> {
                double da = distanceTo(userLat, userLng, coordOf(coords, a.getSchoolId(), schoolId));
                double db = distanceTo(userLat, userLng, coordOf(coords, b.getSchoolId(), schoolId));
                int c = Double.compare(da, db);
                if (c != 0) {
                    return c;
                }
                // 同距离时加急优先，再按最新
                LocalDateTime ba = a.getBoostUntil();
                LocalDateTime bb = b.getBoostUntil();
                if (ba != null && bb == null) {
                    return -1;
                }
                if (ba == null && bb != null) {
                    return 1;
                }
                if (ba != null && bb != null && !ba.equals(bb)) {
                    return bb.compareTo(ba);
                }
                long ia = a.getId() == null ? 0 : a.getId();
                long ib = b.getId() == null ? 0 : b.getId();
                return Long.compare(ib, ia);
            });
            int p = (int) Math.max(1, page);
            int sz = (int) Math.max(1, size);
            int total = all.size();
            int from = (int) Math.min((long) (p - 1) * sz, total);
            int to = (int) Math.min((long) from + sz, total);
            List<BizListing> records = from >= to ? new ArrayList<>() : new ArrayList<>(all.subList(from, to));
            return new PageResult<>(records, total, p, sz);
        }
        applySort(q, sort);
        return PageResult.of(listingMapper.selectPage(Page.of(page, size), q));
    }

    private Map<Long, double[]> schoolCoords(List<BizListing> all, Long schoolId) {
        Set<Long> ids = new LinkedHashSet<>();
        for (BizListing l : all) {
            if (l.getSchoolId() != null) {
                ids.add(l.getSchoolId());
            }
        }
        if (schoolId != null && schoolId > 0) {
            ids.add(schoolId);
        }
        Map<Long, double[]> map = new HashMap<>();
        if (!ids.isEmpty()) {
            for (SysSchool sc : schoolMapper.selectBatchIds(ids)) {
                if (sc.getLatitude() != null && sc.getLongitude() != null) {
                    map.put(sc.getId(), new double[]{sc.getLatitude().doubleValue(), sc.getLongitude().doubleValue()});
                }
            }
        }
        return map;
    }

    private static double[] coordOf(Map<Long, double[]> coords, Long listingSchoolId, Long currentSchoolId) {
        double[] c = listingSchoolId == null ? null : coords.get(listingSchoolId);
        if (c == null && currentSchoolId != null) {
            c = coords.get(currentSchoolId);
        }
        return c;
    }

    private static double distanceTo(double lat, double lng, double[] target) {
        if (target == null) {
            return Double.MAX_VALUE;
        }
        return SchoolService.distanceKm(lat, lng, target[0], target[1]);
    }

    private void applySort(LambdaQueryWrapper<BizListing> q, String sort) {
        String s = sort == null ? "relevance" : sort.trim().toLowerCase();
        // 加急只影响「综合/最新/最热」；价格/成色/时间/距离排序必须严格
        switch (s) {
            case "price_asc" -> q.orderByAsc(BizListing::getPrice);
            case "price_desc" -> q.orderByDesc(BizListing::getPrice);
            case "oldest" -> {
                q.orderByAsc(BizListing::getPublishedAt);
                q.orderByAsc(BizListing::getId);
                return;
            }
            case "condition" -> {
                // 成色新→旧：NEW→LIKE_NEW→GOOD→FAIR→POOR（SQL CASE，H2/MySQL 通用）
                q.last("ORDER BY CASE condition_level WHEN 'NEW' THEN 1 WHEN 'LIKE_NEW' THEN 2"
                        + " WHEN 'GOOD' THEN 3 WHEN 'FAIR' THEN 4 WHEN 'POOR' THEN 5 ELSE 6 END ASC, id DESC");
                return;
            }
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

        SysTextbook book = l.getTextbookId() == null || l.getTextbookId() <= 0
                ? null : textbookMapper.selectById(l.getTextbookId());
        SysCourse course = l.getCourseId() == null || l.getCourseId() <= 0
                ? null : courseMapper.selectById(l.getCourseId());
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
        return update(userId, id, null, null, price, null, description, dorm, null, videoUrl, null, null,
                null, null, null, null);
    }

    /** 发布页整表单保存的旧签名（未涉及套装字段时使用，套装状态保持原值）。 */
    @Transactional
    public BizListing update(Long userId, Long id, Long textbookId, Long courseId, BigDecimal price,
                             String condition, String description, String dorm,
                             List<String> images, String videoUrl) {
        return update(userId, id, textbookId, courseId, price, condition, description, dorm,
                images, videoUrl, null, null, null, null, LEGACY_PICKUP_PLACE, legacyPickupTime());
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
                images, videoUrl, isSet, volumeCount, null, null, LEGACY_PICKUP_PLACE, legacyPickupTime());
    }

    /** 兼容旧调用方（未带取书地点时间）的签名。 */
    @Transactional
    public BizListing update(Long userId, Long id, Long textbookId, Long courseId, BigDecimal price,
                             String condition, String description, String dorm,
                             List<String> images, String videoUrl, Boolean isSet, Integer volumeCount,
                             String titleOverride, BigDecimal originalPriceOverride) {
        return update(userId, id, textbookId, courseId, price, condition, description, dorm,
                images, videoUrl, isSet, volumeCount, titleOverride, originalPriceOverride, null, null);
    }

    /**
     * 编辑商品。传了 images 视为「发布页整表单保存」：教材、课程、品相、照片都会被覆盖；
     * 不传 images 只更新出现的标量字段（旧调用方如快捷改价仍可用）。
     *
     * @param titleOverride         用户手填/修正后的书名，空则沿用教材库的书名
     * @param originalPriceOverride 用户手填的教材原价，空则沿用教材库定价
     * @param pickupPlace           取书地点（整表单保存时必填）
     * @param pickupTime            取书时间（整表单保存时必填）
     */
    @Transactional
    public BizListing update(Long userId, Long id, Long textbookId, Long courseId, BigDecimal price,
                             String condition, String description, String dorm,
                             List<String> images, String videoUrl, Boolean isSet, Integer volumeCount,
                             String titleOverride, BigDecimal originalPriceOverride,
                             String pickupPlace, LocalDateTime pickupTime) {
        return update(userId, id, textbookId, courseId, price, condition, description, dorm,
                images, videoUrl, isSet, volumeCount, titleOverride, originalPriceOverride,
                pickupPlace, pickupTime, null, null, null, null, null, null);
    }

    /** 编辑商品（另带选填书籍信息：副标题/版次/出版日期/ISBN-10/分类/内容简介）。 */
    @Transactional
    public BizListing update(Long userId, Long id, Long textbookId, Long courseId, BigDecimal price,
                             String condition, String description, String dorm,
                             List<String> images, String videoUrl, Boolean isSet, Integer volumeCount,
                             String titleOverride, BigDecimal originalPriceOverride,
                             String pickupPlace, LocalDateTime pickupTime,
                             String bookSubtitle, String bookEdition, String bookPubDate,
                             String bookIsbn10, String bookCategory, String bookGist) {
        BizListing l = owned(userId, id);
        if (!STATUS_ON_SALE.equals(l.getStatus()) && !STATUS_OFFLINE.equals(l.getStatus())) {
            throw BizException.conflict("交易中或已售出的商品不可编辑");
        }
        // 历史数据：商户账号曾在个体端发布但 merchant_id 为 0，编辑时顺手补齐归属
        if (l.getMerchantId() == null || l.getMerchantId() <= 0) {
            l.setMerchantId(merchantIdOf(userId));
        }
        boolean full = images != null;
        if (textbookId != null && textbookId > 0 && !textbookId.equals(l.getTextbookId())) {
            SysTextbook book = textbookMapper.selectById(textbookId);
            if (book == null) {
                throw BizException.notFound("教材不存在，请先选择教材");
            }
            l.setTextbookId(textbookId);
            l.setTitle(titleOf(book, null));
            l.setOriginalPrice(book.getPrice());
        } else if (textbookId != null && textbookId <= 0 && l.getTextbookId() != null
                && l.getTextbookId() > 0) {
            // v1.6：允许把商品改为「未匹配教材库」的书，保留用户填的书名与原价
            l.setTextbookId(0L);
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
        // 选填书籍信息：传了就覆盖（空串表示清空），没传（null，如快捷改价）保持原值
        if (bookSubtitle != null) {
            l.setBookSubtitle(bookSubtitle.trim());
        }
        if (bookEdition != null) {
            l.setBookEdition(bookEdition.trim());
        }
        if (bookPubDate != null) {
            l.setBookPubDate(bookPubDate.trim());
        }
        if (bookIsbn10 != null) {
            l.setBookIsbn10(bookIsbn10.trim());
        }
        if (bookCategory != null) {
            l.setBookCategory(bookCategory.trim());
        }
        if (bookGist != null) {
            l.setBookGist(bookGist.trim());
        }
        // 整表单保存（images != null）时取书地点与时间同样必填，避免编辑把硬性字段清掉
        if (full) {
            l.setPickupPlace(requirePickupPlace(pickupPlace));
            l.setPickupTime(requirePickupTime(pickupTime));
        } else {
            if (pickupPlace != null) {
                l.setPickupPlace(requirePickupPlace(pickupPlace));
            }
            if (pickupTime != null) {
                l.setPickupTime(requirePickupTime(pickupTime));
            }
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

    /** 旧调用方（批量上架/单元测试）用的默认取书地点；对外接口必须由用户填写。 */
    public static final String LEGACY_PICKUP_PLACE = "校内约定见面";

    static LocalDateTime legacyPickupTime() {
        return LocalDateTime.now().plusDays(1).withNano(0);
    }

    public static String requirePickupPlace(String place) {
        if (place == null || place.isBlank()) {
            throw BizException.badRequest("请填写取书地点（如 图书馆一楼大厅）");
        }
        String p = place.trim();
        if (p.length() > 128) {
            throw BizException.badRequest("取书地点过长（最多 128 个字）");
        }
        return p;
    }

    public static LocalDateTime requirePickupTime(LocalDateTime time) {
        if (time == null) {
            throw BizException.badRequest("请选择取书时间");
        }
        if (time.isBefore(LocalDateTime.now().minusMinutes(5))) {
            throw BizException.badRequest("取书时间不能早于当前时间");
        }
        return time.withNano(0);
    }

    /**
     * 检索范围：本校 / 全市 / 全省 / 全国。需求要求默认只看本校，允许主动放开。
     * 返回 null 表示不按学校过滤（全国）；返回空列表表示当前学校查不到同城/同省学校（退回本校）。
     */
    private List<Long> resolveScopeSchoolIds(Long schoolId, String scope) {
        if (schoolId == null || schoolId <= 0 || scope == null || scope.isBlank()) {
            return null;
        }
        String s = scope.trim().toLowerCase();
        if ("nation".equals(s) || "all".equals(s) || "全国".equals(s)) {
            return null;
        }
        SysSchool self = schoolMapper.selectById(schoolId);
        if (self == null) {
            return null;
        }
        if ("school".equals(s) || "本校".equals(s)) {
            return List.of(schoolId);
        }
        boolean district = "district".equals(s) || "本区".equals(s);
        boolean city = "city".equals(s) || "全市".equals(s);
        boolean province = "province".equals(s) || "全省".equals(s);
        if (!city && !province && !district) {
            return List.of(schoolId);
        }
        LambdaQueryWrapper<SysSchool> q = new LambdaQueryWrapper<SysSchool>()
                .eq(SysSchool::getStatus, "ENABLED");
        if (district) {
            if (self.getDistrict() == null || self.getDistrict().isBlank()) {
                return List.of(schoolId);
            }
            q.eq(SysSchool::getProvince, self.getProvince())
                    .eq(SysSchool::getCity, self.getCity())
                    .eq(SysSchool::getDistrict, self.getDistrict());
        } else if (city) {
            q.eq(SysSchool::getCity, self.getCity());
        } else {
            q.eq(SysSchool::getProvince, self.getProvince());
        }
        List<Long> ids = schoolMapper.selectList(q).stream().map(SysSchool::getId).toList();
        return ids.isEmpty() ? List.of(schoolId) : ids;
    }

    /** 卖家若已是商户，返回其商铺 ID；否则 0（个人卖家）。 */
    private Long merchantIdOf(Long sellerId) {
        SysUser seller = userMapper.selectById(sellerId);
        if (seller == null || seller.getMerchantId() == null || seller.getMerchantId() <= 0) {
            return 0L;
        }
        return seller.getMerchantId();
    }

    /** 商品标题：用户手填优先，否则「教材名 + 版次」；未匹配教材且没填书名时返回空串（由发布处报错）。 */
    private static String titleOf(SysTextbook book, String override) {
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        if (book == null) {
            return "";
        }
        return book.getTitle() + (book.getEdition() == null || book.getEdition().isBlank() ? "" : " " + book.getEdition());
    }

    /** v1.6 发布匹配教材表：先按 ISBN-13，再按书名精确匹配；都匹配不上返回 null（允许作为非教材书发布）。 */
    private SysTextbook matchTextbook(String isbn13, String title) {
        String isbn = normalizeIsbn13(isbn13);
        if (!isbn.isEmpty()) {
            SysTextbook b = textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                    .eq(SysTextbook::getIsbn13, isbn).last("limit 1"));
            if (b != null) {
                return b;
            }
        }
        String t = title == null ? "" : title.trim();
        if (!t.isEmpty()) {
            if (t.length() > 160) {
                t = t.substring(0, 160);
            }
            return textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                    .eq(SysTextbook::getTitle, t).orderByAsc(SysTextbook::getId).last("limit 1"));
        }
        return null;
    }

    private static String normalizeIsbn13(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replace("-", "").replace(" ", "").trim();
        return s.length() == 13 ? s : "";
    }

    /** 选填文本归一：null → 空串，其余去首尾空白。 */
    private static String normalizeText(String text) {
        return text == null ? "" : text.trim();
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
            throw BizException.badRequest("请至少上传 " + REQUIRED_IMAGES
                    + " 张教材照片（建议 " + SUGGESTED_IMAGES
                    + " 张：封面、封底、版权页 + 4 张内页），当前 " + urls.size() + " 张");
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

