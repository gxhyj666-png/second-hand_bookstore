package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizRecycleDemand;
import com.textbook.loop.domain.BizRecycleOrder;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.RecycleService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/** 收书：商户发布需求，学生报名交书。 */
@RestController
@RequestMapping("/v1/recycle")
public class RecycleController {

    private final RecycleService recycleService;

    public RecycleController(RecycleService recycleService) {
        this.recycleService = recycleService;
    }

    public record PublishReq(String title, Long textbookId, String conditionLevel, BigDecimal price,
                             Integer quota, String remark) {
    }

    public record ApplyReq(String meetPlace, String remark) {
    }

    @GetMapping("/demands")
    public ApiResponse<PageResult<Map<String, Object>>> demands(@RequestParam(required = false) Long schoolId,
                                                                @RequestParam(defaultValue = "1") long page,
                                                                @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(recycleService.demands(UserContext.currentUserIdOrNull(), schoolId, page, size));
    }

    @GetMapping("/demands/mine")
    public ApiResponse<PageResult<BizRecycleDemand>> myDemands(@RequestParam(defaultValue = "1") long page,
                                                               @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(recycleService.mine(UserContext.requireUserId(), page, size));
    }

    @PostMapping("/demands")
    public ApiResponse<BizRecycleDemand> publish(@RequestBody PublishReq req) {
        return ApiResponse.ok(recycleService.publish(UserContext.requireUserId(), req.title(), req.textbookId(),
                req.conditionLevel(), req.price(), req.quota(), req.remark()));
    }

    @PostMapping("/demands/{id}/close")
    public ApiResponse<BizRecycleDemand> close(@PathVariable Long id) {
        return ApiResponse.ok(recycleService.close(UserContext.requireUserId(), id));
    }

    @PostMapping("/demands/{id}/apply")
    public ApiResponse<BizRecycleOrder> apply(@PathVariable Long id, @RequestBody ApplyReq req) {
        return ApiResponse.ok(recycleService.apply(UserContext.requireUserId(), id,
                req == null ? null : req.meetPlace(), req == null ? null : req.remark()));
    }

    @GetMapping("/orders/mine")
    public ApiResponse<PageResult<Map<String, Object>>> myOrders(@RequestParam(defaultValue = "1") long page,
                                                                 @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(recycleService.myApplies(UserContext.requireUserId(), page, size));
    }

    @GetMapping("/orders/merchant")
    public ApiResponse<PageResult<Map<String, Object>>> merchantOrders(@RequestParam(required = false) String status,
                                                                       @RequestParam(defaultValue = "1") long page,
                                                                       @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(recycleService.merchantOrders(UserContext.requireUserId(), status, page, size));
    }

    @PostMapping("/orders/{id}/accept")
    public ApiResponse<BizRecycleOrder> accept(@PathVariable Long id) {
        return ApiResponse.ok(recycleService.accept(UserContext.requireUserId(), id));
    }

    @PostMapping("/orders/{id}/complete")
    public ApiResponse<BizRecycleOrder> complete(@PathVariable Long id) {
        return ApiResponse.ok(recycleService.complete(UserContext.requireUserId(), id));
    }

    @PostMapping("/orders/{id}/cancel")
    public ApiResponse<BizRecycleOrder> cancel(@PathVariable Long id) {
        return ApiResponse.ok(recycleService.cancel(UserContext.requireUserId(), id));
    }
}
