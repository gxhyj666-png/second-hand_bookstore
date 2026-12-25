package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.BaseDataService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * v1.4 平台基础数据：公开类别查询 + 平台端类别/年级/学校维护（ADMIN）。
 */
@RestController
@RequestMapping("/v1")
public class BaseDataController {

    private final BaseDataService baseDataService;

    public BaseDataController(BaseDataService baseDataService) {
        this.baseDataService = baseDataService;
    }

    // ------------------------------------------------------------------ 公开

    /** 游客可读：启用中的图书类别 */
    @GetMapping("/categories")
    public ApiResponse<List<Map<String, Object>>> categories() {
        return ApiResponse.ok(baseDataService.publicCategories());
    }

    // ------------------------------------------------------------------ ADMIN 类别

    @GetMapping("/admin/categories")
    public ApiResponse<List<Map<String, Object>>> adminCategories() {
        UserContext.requireAdmin();
        return ApiResponse.ok(baseDataService.adminCategories());
    }

    public static class CategoryReq {
        public Long id;
        public String name;
        public Integer sort;
        public String status;
    }

    @PostMapping("/admin/categories")
    public ApiResponse<Map<String, Object>> saveCategory(@RequestBody CategoryReq req) {
        UserContext.requireAdmin();
        if (req == null) {
            req = new CategoryReq();
        }
        return ApiResponse.ok(baseDataService.saveCategory(req.id, req.name, req.sort, req.status));
    }

    @DeleteMapping("/admin/categories/{id}")
    public ApiResponse<Void> deleteCategory(@PathVariable Long id) {
        UserContext.requireAdmin();
        baseDataService.deleteCategory(id);
        return ApiResponse.ok(null);
    }

    // ------------------------------------------------------------------ ADMIN 年级

    @GetMapping("/admin/grades")
    public ApiResponse<List<Map<String, Object>>> adminGrades(
            @RequestParam(required = false) Long schoolId) {
        UserContext.requireAdmin();
        return ApiResponse.ok(baseDataService.adminGrades(schoolId));
    }

    public static class GradeReq {
        public Long id;
        public Long schoolId;
        public String name;
        public Integer sort;
        public String status;
    }

    @PostMapping("/admin/grades")
    public ApiResponse<Map<String, Object>> saveGrade(@RequestBody GradeReq req) {
        UserContext.requireAdmin();
        if (req == null) {
            req = new GradeReq();
        }
        return ApiResponse.ok(baseDataService.saveGrade(req.id, req.schoolId, req.name, req.sort, req.status));
    }

    @DeleteMapping("/admin/grades/{id}")
    public ApiResponse<Void> deleteGrade(@PathVariable Long id) {
        UserContext.requireAdmin();
        baseDataService.deleteGrade(id);
        return ApiResponse.ok(null);
    }

    // ------------------------------------------------------------------ ADMIN 学校

    @GetMapping("/admin/schools")
    public ApiResponse<List<Map<String, Object>>> adminSchools() {
        UserContext.requireAdmin();
        return ApiResponse.ok(baseDataService.adminSchools());
    }

    public static class SchoolReq {
        public Long id;
        public String code;
        public String name;
        public String city;
        public String district;
        public String province;
        public BigDecimal latitude;
        public BigDecimal longitude;
        public String batch;
        public String level;
        public String tags;
        public Integer studentNum;
        public String status;
        public String intro;
        public String president;
        public String address;
    }

    @PostMapping("/admin/schools")
    public ApiResponse<Map<String, Object>> saveSchool(@RequestBody SchoolReq req) {
        UserContext.requireAdmin();
        if (req == null) {
            req = new SchoolReq();
        }
        return ApiResponse.ok(baseDataService.saveSchool(req.id, req.name, req.city, req.district,
                req.province, req.latitude, req.longitude, req.batch, req.level, req.tags,
                req.studentNum, req.status, req.intro, req.president, req.address, req.code));
    }

    @DeleteMapping("/admin/schools/{id}")
    public ApiResponse<Void> deleteSchool(@PathVariable Long id) {
        UserContext.requireAdmin();
        baseDataService.deleteSchool(id);
        return ApiResponse.ok(null);
    }
}
