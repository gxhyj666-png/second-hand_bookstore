package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.service.SchoolService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 平台字典：多校区（学校列表按定位距离排序）。
 *
 * <p>游客可读——首页/检索页要能在登录前选学校。</p>
 */
@RestController
@RequestMapping("/v1")
public class MetaController {

    private final SchoolService schoolService;

    public MetaController(SchoolService schoolService) {
        this.schoolService = schoolService;
    }

    /** 学校列表：传 lat/lng 时按距离升序并带 distanceKm（单位公里）。 */
    @GetMapping("/schools")
    public ApiResponse<List<Map<String, Object>>> schools(@RequestParam(required = false) Double lat,
                                                          @RequestParam(required = false) Double lng) {
        return ApiResponse.ok(schoolService.list(lat, lng));
    }

    /** 学校详情：带学院与专业，供资料页/教务端初始化下拉。 */
    @GetMapping("/schools/{id}")
    public ApiResponse<Map<String, Object>> school(@PathVariable Long id) {
        return ApiResponse.ok(schoolService.detail(id));
    }
}
