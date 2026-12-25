package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.SysSchoolCollege;
import com.textbook.loop.domain.SysSchoolMajor;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.dto.AcademicBindingReq;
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

    public record NameReq(String name, String code) {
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
        return ApiResponse.ok(academicService.addCollege(UserContext.requireUserId(), schoolId,
                req.name(), req.code()));
    }

    @PutMapping("/colleges/{id}")
    public ApiResponse<Void> renameCollege(@PathVariable Long id, @RequestBody NameReq req) {
        UserContext.requireAcademic();
        academicService.renameCollege(UserContext.requireUserId(), id, req.name(), req.code());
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
        return ApiResponse.ok(academicService.addMajor(UserContext.requireUserId(), id, req.name(), req.code()));
    }

    @PutMapping("/majors/{id}")
    public ApiResponse<SysSchoolMajor> updateMajor(@PathVariable Long id, @RequestBody NameReq req) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.updateMajor(UserContext.requireUserId(), id, req.name(), req.code()));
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

    // ------------------------------------------------------------------ v1.4 学校 / 年级 / 财务

    public record SchoolUpdateReq(String intro, String president, Integer studentNum, String address,
                                  String tags) {
    }

    public record BindingImportReq(String fileName, String contentBase64) {
    }

    public record GradeReq(String name, Integer sort, String status, String code) {
    }

    @GetMapping("/school")
    public ApiResponse<Map<String, Object>> school(@RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.school(UserContext.requireUserId(), schoolId));
    }

    @PutMapping("/school")
    public ApiResponse<Map<String, Object>> updateSchool(@RequestParam(required = false) Long schoolId,
                                                         @RequestBody SchoolUpdateReq req) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.updateSchool(UserContext.requireUserId(), schoolId,
                req.intro, req.president, req.studentNum, req.address, req.tags()));
    }

    @GetMapping("/grades")
    public ApiResponse<List<Map<String, Object>>> grades(@RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.grades(UserContext.requireUserId(), schoolId));
    }

    @PostMapping("/grades")
    public ApiResponse<Map<String, Object>> addGrade(@RequestBody GradeReq req,
                                                     @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.addGrade(UserContext.requireUserId(), schoolId,
                req.name(), req.sort(), req.code()));
    }

    @PutMapping("/grades/{id}")
    public ApiResponse<Map<String, Object>> updateGrade(@PathVariable Long id, @RequestBody GradeReq req,
                                                        @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.updateGrade(UserContext.requireUserId(), schoolId, id,
                req.name(), req.sort(), req.status(), req.code()));
    }

    @DeleteMapping("/grades/{id}")
    public ApiResponse<Void> deleteGrade(@PathVariable Long id,
                                         @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        academicService.deleteGrade(UserContext.requireUserId(), schoolId, id);
        return ApiResponse.ok();
    }

    @GetMapping("/finance")
    public ApiResponse<Map<String, Object>> finance(@RequestParam(required = false) Long schoolId,
                                                    @RequestParam(required = false) Integer months) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.finance(UserContext.requireUserId(), schoolId, months));
    }

    // ------------------------------------------------------------------ v1.5 教务身份上下文 / 教材—课程绑定

    /** 当前教务身份上下文：学校、级别（SCHOOL/COLLEGE）、学院、学院下拉（页面标题用）。 */
    @GetMapping("/context")
    public ApiResponse<Map<String, Object>> context(@RequestParam(required = false) Long schoolId,
                                                    @RequestParam(required = false) Long collegeId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.context(UserContext.requireUserId(), schoolId, collegeId));
    }

    /** 教材—课程绑定列表（可按年级、学院、关键字筛选；课程按最新学期/最新创建时间排序）。 */
    @GetMapping("/bindings")
    public ApiResponse<PageResult<Map<String, Object>>> bindings(@RequestParam(required = false) Long schoolId,
                                                                 @RequestParam(required = false) Long collegeId,
                                                                 @RequestParam(required = false) Long gradeId,
                                                                 @RequestParam(required = false) Long majorId,
                                                                 @RequestParam(required = false) Long courseId,
                                                                 @RequestParam(required = false) String keyword,
                                                                 @RequestParam(defaultValue = "1") long page,
                                                                 @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.bindings(UserContext.requireUserId(), schoolId, collegeId,
                majorId, courseId, gradeId, keyword, page, size));
    }

    @PostMapping("/bindings")
    public ApiResponse<Map<String, Object>> addBinding(@RequestBody AcademicBindingReq req,
                                                       @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.saveBinding(UserContext.requireUserId(), schoolId, req));
    }

    @PutMapping("/bindings/{id}")
    public ApiResponse<Map<String, Object>> updateBinding(@PathVariable Long id, @RequestBody AcademicBindingReq req,
                                                          @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.updateBinding(UserContext.requireUserId(), schoolId, id, req));
    }

    @DeleteMapping("/bindings/{id}")
    public ApiResponse<Void> deleteBinding(@PathVariable Long id,
                                           @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        academicService.deleteBinding(UserContext.requireUserId(), schoolId, id);
        return ApiResponse.ok();
    }

    @GetMapping("/bindings/import-template")
    public ApiResponse<Map<String, Object>> bindingTemplate() {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.bindingTemplate(UserContext.requireUserId()));
    }

    @PostMapping("/bindings/import")
    public ApiResponse<Map<String, Object>> importBindings(@RequestBody BindingImportReq req,
                                                           @RequestParam(required = false) Long schoolId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.importBindings(UserContext.requireUserId(), schoolId,
                req.fileName(), req.contentBase64()));
    }

    /** 课程下拉选项（新增绑定对话框用）。 */
    @GetMapping("/courses")
    public ApiResponse<List<Map<String, Object>>> courseOptions(@RequestParam(required = false) Long schoolId,
                                                                @RequestParam(required = false) Long collegeId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.courseOptions(UserContext.requireUserId(), schoolId, collegeId));
    }

    /** v1.6 逐级定位：学院 / 专业 / 年级筛选后的课程分页列表，带每门课的绑定数与在售数量。 */
    @GetMapping("/courses/page")
    public ApiResponse<PageResult<Map<String, Object>>> coursePage(@RequestParam(required = false) Long schoolId,
                                                                   @RequestParam(required = false) Long collegeId,
                                                                   @RequestParam(required = false) Long majorId,
                                                                   @RequestParam(required = false) Long gradeId,
                                                                   @RequestParam(required = false) String keyword,
                                                                   @RequestParam(defaultValue = "1") long page,
                                                                   @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.courses(UserContext.requireUserId(), schoolId, collegeId,
                majorId, gradeId, keyword, page, size));
    }

    /** 单门课程详情：课程信息 + 适用年级 + 绑定教材 + 在售商品。 */
    @GetMapping("/courses/{id}")
    public ApiResponse<Map<String, Object>> courseDetail(@PathVariable Long id,
                                                         @RequestParam(required = false) Long schoolId,
                                                         @RequestParam(required = false) Long collegeId) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.courseDetail(UserContext.requireUserId(), schoolId, collegeId, id));
    }

    @GetMapping("/textbook-options")
    public ApiResponse<List<Map<String, Object>>> textbookOptions(@RequestParam(required = false) String keyword) {
        UserContext.requireAcademic();
        return ApiResponse.ok(academicService.textbookOptions(UserContext.requireUserId(), keyword));
    }
}
