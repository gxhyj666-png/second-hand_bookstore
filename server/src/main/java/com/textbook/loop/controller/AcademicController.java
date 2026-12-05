package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.SysSchoolCollege;
import com.textbook.loop.domain.SysSchoolMajor;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.AcademicService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 教务端：本校学生认证审核、院校专业维护、教材导入、本校成交明细。
 *
 * <p>全部接口要求 ACADEMIC 身份（或平台管理员）；教务员的数据范围由
 * {@link AcademicService#schoolIdOf} 钉在账号绑定的学校上。</p>
 */
@RestController
@RequestMapping("/v1/academic")
public class AcademicController {

    private final AcademicService academicService;

    public AcademicController(AcademicService academicService) {
        this.academicService = academicService;
    }

    public record NameReq(String name) {
    }

    public record ReviewReq(Boolean approved, String reason) {
    }

    public record ImportReq(String csv) {
    }

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview(@RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.overview(UserContext.requireUserId(), schoolId));
    }

    @GetMapping("/verifies")
    public ApiResponse<PageResult<Map<String, Object>>> verifies(@RequestParam(required = false) String status,
                                                                 @RequestParam(required = false) Long schoolId,
                                                                 @RequestParam(defaultValue = "1") long page,
                                                                 @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.verifies(UserContext.requireUserId(), schoolId, status, page, size));
    }

    @PostMapping("/verifies/{userId}/review")
    public ApiResponse<Void> review(@PathVariable Long userId, @RequestBody ReviewReq req) {
        UserContext.requireAcademic();
        boolean approved = Boolean.TRUE.equals(req.approved());
        academicService.reviewVerify(UserContext.requireUserId(), userId, approved,
                approved ? null : req.reason());
        return ApiResponse.ok();
    }

    @GetMapping("/colleges")
    public ApiResponse<List<Map<String, Object>>> colleges(@RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.colleges(UserContext.requireUserId(), schoolId));
    }

    @PostMapping("/colleges")
    public ApiResponse<SysSchoolCollege> addCollege(@RequestBody NameReq req,
                                                    @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.addCollege(UserContext.requireUserId(), schoolId, req.name()));
    }

    @PutMapping("/colleges/{id}")
    public ApiResponse<Void> renameCollege(@PathVariable Long id, @RequestBody NameReq req) {
        UserContext.requireAcademic();
        academicService.renameCollege(UserContext.requireUserId(), id, req.name());
        return ApiResponse.ok();
    }

    @DeleteMapping("/colleges/{id}")
    public ApiResponse<Void> deleteCollege(@PathVariable Long id) {
        UserContext.requireAcademic();
        academicService.deleteCollege(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/colleges/{id}/majors")
    public ApiResponse<SysSchoolMajor> addMajor(@PathVariable Long id, @RequestBody NameReq req) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.addMajor(UserContext.requireUserId(), id, req.name()));
    }

    @DeleteMapping("/majors/{id}")
    public ApiResponse<Void> deleteMajor(@PathVariable Long id) {
        UserContext.requireAcademic();
        academicService.deleteMajor(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/textbooks")
    public ApiResponse<PageResult<SysTextbook>> textbooks(@RequestParam(required = false) String keyword,
                                                          @RequestParam(required = false) Long schoolId,
                                                          @RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.textbooks(UserContext.requireUserId(), schoolId, keyword, page, size));
    }

    @PostMapping("/textbooks/import")
    public ApiResponse<Map<String, Object>> importTextbooks(@RequestBody ImportReq req,
                                                            @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.importTextbooks(UserContext.requireUserId(), schoolId, req.csv()));
    }

    @GetMapping("/orders")
    public ApiResponse<PageResult<Map<String, Object>>> orders(@RequestParam(required = false) Long schoolId,
                                                               @RequestParam(defaultValue = "1") long page,
                                                               @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.orders(UserContext.requireUserId(), schoolId, page, size));
    }
}
