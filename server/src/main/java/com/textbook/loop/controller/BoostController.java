package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.domain.BizListingBoost;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.BoostService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 加急销售：卖家给已上架商品付费置顶（5 元 / 3 天）。 */
@RestController
@RequestMapping("/v1/listings")
public class BoostController {

    private final BoostService boostService;

    public BoostController(BoostService boostService) {
        this.boostService = boostService;
    }

    public static class BoostReq {
        public Integer days;
        public String channel;
    }

    @PostMapping("/{id}/boost")
    public ApiResponse<BizListingBoost> buy(@PathVariable Long id, @RequestBody(required = false) BoostReq req) {
        BoostReq r = req == null ? new BoostReq() : req;
        return ApiResponse.ok(boostService.buy(UserContext.requireUserId(), id, r.days, r.channel));
    }

    @GetMapping("/{id}/boost")
    public ApiResponse<BizListingBoost> active(@PathVariable Long id) {
        return ApiResponse.ok(boostService.active(UserContext.requireUserId(), id));
    }
}
