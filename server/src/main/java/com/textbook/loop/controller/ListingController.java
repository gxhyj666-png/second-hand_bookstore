package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.dto.ListingDetailView;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.ListingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 商品发布、检索、收藏、埋点。
 */
@RestController
@RequestMapping("/v1")
public class ListingController {

    private final ListingService listingService;

    public ListingController(ListingService listingService) {
        this.listingService = listingService;
    }

    public record PublishReq(Long textbookId, Long courseId, BigDecimal price, String condition,
                             String description, String dorm, List<String> images, String videoUrl,
                             Boolean isSet, Integer volumeCount, String title, BigDecimal originalPrice,
                             String pickupPlace, java.time.LocalDateTime pickupTime,
                             String bookSubtitle, String bookEdition, String bookPubDate,
                             String bookIsbn10, String bookCategory, String bookGist, String isbn13) {
    }

    public record UpdateReq(Long textbookId, Long courseId, BigDecimal price, String condition,
                            String description, String dorm, List<String> images, String videoUrl,
                            Boolean isSet, Integer volumeCount, String title, BigDecimal originalPrice,
                            String pickupPlace, java.time.LocalDateTime pickupTime,
                            String bookSubtitle, String bookEdition, String bookPubDate,
                            String bookIsbn10, String bookCategory, String bookGist) {
    }

    public record TrackReq(String event, String refType, Long refId, String page, String sessionId) {
    }

    @PostMapping("/listings")
    public ApiResponse<BizListing> publish(@RequestBody PublishReq req) {
        return ApiResponse.ok(listingService.publish(UserContext.requireUserId(), req.textbookId(), req.courseId(),
                req.price(), req.condition(), req.description(), req.dorm(), req.images(), req.videoUrl(),
                Boolean.TRUE.equals(req.isSet()), req.volumeCount(), req.title(), req.originalPrice(),
                req.pickupPlace(), req.pickupTime(), req.bookSubtitle(), req.bookEdition(), req.bookPubDate(),
                req.bookIsbn10(), req.bookCategory(), req.bookGist(), req.isbn13()));
    }

    @GetMapping("/listings")
    public ApiResponse<PageResult<BizListing>> search(@RequestParam(required = false) Long textbookId,
                                                      @RequestParam(required = false) Long courseId,
                                                      @RequestParam(required = false) String keyword,
                                                      @RequestParam(required = false) String condition,
                                                      @RequestParam(required = false) String sort,
                                                      @RequestParam(defaultValue = "1") long page,
                                                      @RequestParam(defaultValue = "20") long size,
                                                      @RequestParam(required = false) Long sellerId,
                                                      @RequestParam(required = false) BigDecimal minPrice,
                                                      @RequestParam(required = false) BigDecimal maxPrice,
                                                      @RequestParam(required = false) Long schoolId,
                                                      @RequestParam(required = false) String scope,
                                                      @RequestParam(required = false) Double lat,
                                                      @RequestParam(required = false) Double lng,
                                                      @RequestParam(required = false) Long collegeId,
                                                      @RequestParam(required = false) Long majorId,
                                                      @RequestParam(required = false) Long gradeId) {
        return ApiResponse.ok(listingService.search(UserContext.currentUserIdOrNull(), textbookId, courseId,
                keyword, condition, sort, sellerId, minPrice, maxPrice, schoolId, scope, lat, lng,
                collegeId, majorId, gradeId, page, size));
    }

    @GetMapping("/listings/mine")
    public ApiResponse<PageResult<BizListing>> mine(@RequestParam(required = false) String status,
                                                    @RequestParam(defaultValue = "1") long page,
                                                    @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(listingService.mine(UserContext.requireUserId(), status, page, size));
    }

    @GetMapping("/listings/{id}")
    public ApiResponse<ListingDetailView> detail(@PathVariable Long id) {
        return ApiResponse.ok(listingService.detail(id, UserContext.currentUserIdOrNull()));
    }

    /** 保存编辑：带 images 视为整表单保存（教材/课程/品相/照片都覆盖），不带只改传入的标量字段。 */
    @PutMapping("/listings/{id}")
    public ApiResponse<BizListing> update(@PathVariable Long id, @RequestBody UpdateReq req) {
        return ApiResponse.ok(listingService.update(UserContext.requireUserId(), id, req.textbookId(),
                req.courseId(), req.price(), req.condition(), req.description(), req.dorm(),
                req.images(), req.videoUrl(), req.isSet(), req.volumeCount(), req.title(), req.originalPrice(),
                req.pickupPlace(), req.pickupTime(), req.bookSubtitle(), req.bookEdition(), req.bookPubDate(),
                req.bookIsbn10(), req.bookCategory(), req.bookGist()));
    }

    @PostMapping("/listings/{id}/offline")
    public ApiResponse<Void> offline(@PathVariable Long id) {
        listingService.offline(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/listings/{id}/favorite")
    public ApiResponse<Map<String, Object>> favorite(@PathVariable Long id) {
        boolean favored = listingService.toggleFavorite(UserContext.requireUserId(), id);
        return ApiResponse.ok(Map.of("favored", favored));
    }

    /** 重新上架（个人中心「我的发布」对已下架商品操作） */
    @PostMapping("/listings/{id}/online")
    public ApiResponse<Void> online(@PathVariable Long id) {
        listingService.online(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/favorites")
    public ApiResponse<List<BizListing>> favorites() {
        return ApiResponse.ok(listingService.favorites(UserContext.requireUserId()));
    }

    @PostMapping("/track")
    public ApiResponse<Void> track(@RequestBody TrackReq req) {
        listingService.track(UserContext.currentUserIdOrNull(), req.event(), req.refType(), req.refId(),
                req.page(), req.sessionId());
        return ApiResponse.ok();
    }
}
