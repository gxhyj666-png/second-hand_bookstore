package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.DiscoveryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** P3 发现：排行榜（教材 / 卖家 / 学校）与规则版 AI 推荐。 */
@RestController
@RequestMapping("/v1")
public class DiscoveryController {

    private final DiscoveryService discoveryService;

    public DiscoveryController(DiscoveryService discoveryService) {
        this.discoveryService = discoveryService;
    }

    @GetMapping("/rankings")
    public ApiResponse<List<Map<String, Object>>> rankings(@RequestParam(defaultValue = "textbook") String type,
                                                           @RequestParam(defaultValue = "10") int limit) {
        return ApiResponse.ok(discoveryService.rankings(type, limit));
    }

    @GetMapping("/recommend/ai")
    public ApiResponse<List<Map<String, Object>>> recommend(@RequestParam(required = false) Long schoolId,
                                                            @RequestParam(defaultValue = "8") int limit) {
        return ApiResponse.ok(discoveryService.recommend(UserContext.currentUserIdOrNull(), schoolId, limit));
    }
}
