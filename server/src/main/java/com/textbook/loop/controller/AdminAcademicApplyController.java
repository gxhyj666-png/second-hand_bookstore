package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.AcademicApplyService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 平台管理员：教务身份申请审批。
 */
@RestController
@RequestMapping("/v1/admin/academic-applies")
public class AdminAcademicApplyController {

    private final AcademicApplyService applyService;

    public AdminAcademicApplyController(AcademicApplyService applyService) {
        this.applyService = applyService;
    }

    public record ApplyReviewReq(Boolean approved, String remark) {
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String status,
                                                             @RequestParam(required = false) String keyword,
                                                             @RequestParam(defaultValue = "1") long page,
                                                             @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(applyService.adminList(status, keyword, page, size));
    }

    @PostMapping("/{id}/review")
    public ApiResponse<Map<String, Object>> review(@PathVariable Long id, @RequestBody ApplyReviewReq req) {
        UserContext.requireAdmin();
        Long adminId = UserContext.requireUserId();
        return ApiResponse.ok(applyService.review(adminId, id,
                req == null ? null : req.approved(), req == null ? null : req.remark()));
    }
}
