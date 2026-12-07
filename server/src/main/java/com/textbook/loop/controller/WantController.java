package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizWantReply;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.WantService;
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
 * 求购需求：买家发布（2 元/本，mock 支付）、卖家应征、买家选定。
 */
@RestController
@RequestMapping("/v1/wants")
public class WantController {

    private final WantService wantService;

    public WantController(WantService wantService) {
        this.wantService = wantService;
    }

    public static class PublishReq {
        public Long textbookId;
        public String title;
        public BigDecimal priceMin;
        public BigDecimal priceMax;
        public Integer quantity;
        public String note;
        /** 选填，最多 6 张，上传接口返回的站内路径 */
        public List<String> images;
        public String channel;
    }

    public static class ReplyReq {
        public BigDecimal price;
        public String message;
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> publish(@RequestBody PublishReq req) {
        Long userId = UserContext.requireUserId();
        return ApiResponse.ok(wantService.publish(userId, req.textbookId, req.title, req.priceMin,
                req.priceMax, req.quantity, req.note, req.images, req.channel));
    }

    /** 待支付求购的发布费二维码（base64 PNG）。 */
    @GetMapping("/{id}/pay/qr")
    public ApiResponse<Map<String, Object>> payQr(@PathVariable Long id) {
        return ApiResponse.ok(wantService.payQr(UserContext.requireUserId(), id));
    }

    /** 发布费支付状态轮询：支付成功后需求才会出现在广场。 */
    @GetMapping("/{id}/pay/status")
    public ApiResponse<Map<String, Object>> payStatus(@PathVariable Long id) {
        return ApiResponse.ok(wantService.payStatus(UserContext.requireUserId(), id));
    }

    /** 重新发起发布费支付（二维码过期或中途退出后继续支付）。 */
    @PostMapping("/{id}/pay")
    public ApiResponse<Map<String, Object>> pay(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String channel = body == null ? null : (body.get("channel") == null ? null : String.valueOf(body.get("channel")));
        return ApiResponse.ok(wantService.pay(UserContext.requireUserId(), id, channel));
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) Long schoolId,
                                                             @RequestParam(defaultValue = "1") long page,
                                                             @RequestParam(defaultValue = "10") long size) {
        return ApiResponse.ok(wantService.list(UserContext.currentUserIdOrNull(), schoolId, page, size));
    }

    @GetMapping("/mine")
    public ApiResponse<PageResult<Map<String, Object>>> mine(@RequestParam(defaultValue = "1") long page,
                                                             @RequestParam(defaultValue = "10") long size) {
        return ApiResponse.ok(wantService.mine(UserContext.requireUserId(), page, size));
    }

    @PostMapping("/{id}/close")
    public ApiResponse<Void> close(@PathVariable Long id) {
        wantService.close(UserContext.requireUserId(), id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/reply")
    public ApiResponse<BizWantReply> reply(@PathVariable Long id, @RequestBody ReplyReq req) {
        return ApiResponse.ok(wantService.reply(UserContext.requireUserId(), id, req.price, req.message));
    }

    @GetMapping("/{id}/replies")
    public ApiResponse<List<Map<String, Object>>> replies(@PathVariable Long id) {
        return ApiResponse.ok(wantService.replies(UserContext.requireUserId(), id));
    }

    @GetMapping("/replies/mine")
    public ApiResponse<PageResult<Map<String, Object>>> myReplies(@RequestParam(defaultValue = "1") long page,
                                                                  @RequestParam(defaultValue = "10") long size) {
        return ApiResponse.ok(wantService.myReplies(UserContext.requireUserId(), page, size));
    }

    @PostMapping("/replies/{id}/accept")
    public ApiResponse<Map<String, Object>> accept(@PathVariable Long id) {
        return ApiResponse.ok(wantService.accept(UserContext.requireUserId(), id));
    }

    @PostMapping("/replies/{id}/reject")
    public ApiResponse<Void> reject(@PathVariable Long id) {
        wantService.reject(UserContext.requireUserId(), id);
        return ApiResponse.ok(null);
    }
}
