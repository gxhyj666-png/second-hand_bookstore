package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.AcademicApplyService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 用户端教务申请：选择学校 + 级别（校级 / 院级）+ 二级学院，提交后由平台管理员审批。
 */
@RestController
@RequestMapping("/v1/academic-applies")
public class AcademicApplyController {

    private final AcademicApplyService applyService;

    public AcademicApplyController(AcademicApplyService applyService) {
        this.applyService = applyService;
    }

    public record ApplyReq(Long schoolId, Long collegeId, String level, String realName, String phone,
                           String reason) {
    }

    @GetMapping("/options")
    public ApiResponse<Map<String, Object>> options() {
        UserContext.requireUserId();
        return ApiResponse.ok(applyService.options());
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> submit(@RequestBody ApplyReq req) {
        Long userId = UserContext.requireUserId();
        if (req == null) {
            return ApiResponse.fail(40000, "请求内容不能为空");
        }
        return ApiResponse.ok(applyService.submit(userId, req.schoolId(), req.collegeId(), req.level(),
                req.realName(), req.phone(), req.reason()));
    }

    @GetMapping("/mine")
    public ApiResponse<List<Map<String, Object>>> mine() {
        return ApiResponse.ok(applyService.mine(UserContext.requireUserId()));
    }
}
