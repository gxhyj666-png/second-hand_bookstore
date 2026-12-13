package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.domain.BizPickupPoint;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.PickupService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 我的取书点：卖家自己维护「发布书籍时从哪个地址取书」。
 * 下单选点的全校自提点仍是 /v1/pickup-points（只含学校/平台维护的点）。
 */
@RestController
@RequestMapping("/v1/my-pickup-points")
public class MyPickupController {

    private final PickupService pickupService;

    public MyPickupController(PickupService pickupService) {
        this.pickupService = pickupService;
    }

    public record AddReq(String name, String address) {
    }

    @GetMapping
    public ApiResponse<List<BizPickupPoint>> list() {
        return ApiResponse.ok(pickupService.myPoints(UserContext.requireUserId()));
    }

    @PostMapping
    public ApiResponse<BizPickupPoint> add(@RequestBody AddReq req) {
        return ApiResponse.ok(pickupService.addMyPoint(UserContext.requireUserId(), req.name(), req.address()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        pickupService.deleteMyPoint(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }
}
