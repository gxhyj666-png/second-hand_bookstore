package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.SysCourse;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.dto.CourseTextbookView;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.CatalogService;
import com.textbook.loop.service.IsbnService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 课程—教材知识库与推荐（公开接口，带 token 时推荐个性化）。
 */
@RestController
@RequestMapping("/v1")
public class CatalogController {

    private final CatalogService catalogService;
    private final IsbnService isbnService;

    public CatalogController(CatalogService catalogService, IsbnService isbnService) {
        this.catalogService = catalogService;
        this.isbnService = isbnService;
    }

    /** v1.6 逐级找书目录：学校 / 学院 / 专业 / 年级（带教育部编码）。 */
    @GetMapping("/directory")
    public ApiResponse<Map<String, Object>> directory(@RequestParam(required = false) Long schoolId) {
        return ApiResponse.ok(catalogService.directory(schoolId));
    }

    /** v1.6 逐级找书的课程列表：带每门课的绑定教材数与在售数量。 */
    @GetMapping("/directory/courses")
    public ApiResponse<PageResult<Map<String, Object>>> directoryCourses(@RequestParam(required = false) Long schoolId,
                                                                         @RequestParam(required = false) Long collegeId,
                                                                         @RequestParam(required = false) Long majorId,
                                                                         @RequestParam(required = false) Long gradeId,
                                                                         @RequestParam(required = false) String keyword,
                                                                         @RequestParam(defaultValue = "1") long page,
                                                                         @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(catalogService.directoryCourses(schoolId, collegeId, majorId, gradeId,
                keyword, page, size));
    }

    @GetMapping("/courses")
    public ApiResponse<PageResult<SysCourse>> courses(@RequestParam(required = false) String keyword,
                                                      @RequestParam(required = false) Long schoolId,
                                                      @RequestParam(defaultValue = "1") long page,
                                                      @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(catalogService.courses(keyword, schoolId, page, size));
    }

    @GetMapping("/courses/{id}")
    public ApiResponse<SysCourse> course(@PathVariable Long id) {
        return ApiResponse.ok(catalogService.course(id));
    }

    @GetMapping("/courses/{id}/textbooks")
    public ApiResponse<List<CourseTextbookView>> courseTextbooks(@PathVariable Long id) {
        return ApiResponse.ok(catalogService.courseTextbooks(id));
    }

    @GetMapping("/textbooks")
    public ApiResponse<PageResult<SysTextbook>> textbooks(@RequestParam(required = false) String keyword,
                                                          @RequestParam(required = false) String isbn,
                                                          @RequestParam(required = false) Long schoolId,
                                                          @RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(catalogService.textbooks(keyword, isbn, schoolId, page, size));
    }

    @GetMapping("/textbooks/{id}")
    public ApiResponse<SysTextbook> textbook(@PathVariable Long id) {
        return ApiResponse.ok(catalogService.textbook(id));
    }

    @GetMapping("/textbooks/{id}/price-index")
    public ApiResponse<Map<String, Object>> priceIndex(@PathVariable Long id) {
        return ApiResponse.ok(catalogService.priceIndex(id));
    }

    /**
     * 按 ISBN 把书落成教材库条目（幂等），发布页识别到库外新书时调用，拿到 textbookId 才能发布。
     * 需要登录（会写库，且发布本身要求登录）。
     */
    @PostMapping("/textbooks/from-isbn")
    public ApiResponse<Map<String, Object>> textbookFromIsbn(@RequestBody(required = false) Map<String, String> body) {
        UserContext.requireUserId();
        return ApiResponse.ok(isbnService.importFromIsbn(body == null ? null : body.get("isbn")));
    }

    /**
     * 第三方图书库没收录、或识别结果与手上的书不符时，用户按书背信息手填后落库（幂等）。
     * 返回 textbookId 供发布链路使用；后台可再校正。
     */
    @PostMapping("/textbooks/manual")
    public ApiResponse<Map<String, Object>> textbookManual(@RequestBody(required = false) Map<String, String> body) {
        UserContext.requireUserId();
        Map<String, String> req = body == null ? Map.of() : body;
        java.math.BigDecimal price = null;
        String rawPrice = req.get("price");
        if (rawPrice != null && !rawPrice.isBlank()) {
            try {
                price = new java.math.BigDecimal(rawPrice.trim());
            } catch (NumberFormatException ignored) {
                // 价格格式不对就当没填，不阻断发布
            }
        }
        return ApiResponse.ok(isbnService.manualBook(req.get("isbn"), req.get("title"),
                req.get("author"), req.get("publisher"), price));
    }

    @GetMapping("/recommend")
    public ApiResponse<List<BizListing>> recommend(@RequestParam(defaultValue = "8") int limit,
                                                   @RequestParam(required = false) Long schoolId) {
        return ApiResponse.ok(catalogService.recommend(UserContext.currentUserIdOrNull(), schoolId, limit));
    }
}
