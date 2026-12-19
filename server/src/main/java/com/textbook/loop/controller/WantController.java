package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizWantReply;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.WantService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
        /** 选填 ISBN：填了之后卖家在售书按 ISBN 精准匹配 */
        public String isbn;
        public String title;
        public BigDecimal priceMin;
        public BigDecimal priceMax;
        public Integer quantity;
        /** 期望成色 NEW / LIKE_NEW / GOOD / FAIR / POOR，默认 GOOD */
        public String conditionLevel;
        public String note;
        /** 选填展示视频（上传接口返回的站内路径） */
        public String videoUrl;
        /** 截止时间（ISO 本地时间），不填默认 7 天后 */
        public java.time.LocalDateTime expireAt;
        /** 选填，张数不限，上传接口返回的站内路径 */
        public List<String> images;
        public String channel;
        /** 客户端类型：PC（出二维码）/ MOBILE / APP（跳转收银台），缺省按 PC */
        public String client;
        /** v1.4：是否加急置顶（默认 false，免费发布直接 OPEN；true 时按册收费、需支付） */
        public Boolean boost;
    }

    public static class ReplyReq {
        /** 选填：自动匹配到的在售商品 id，后端会校验归属与匹配 */
        public Long listingId;
        public BigDecimal price;
        public String message;
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> publish(@RequestBody PublishReq req,
                                                    @RequestHeader(value = "X-Cloud-Client", required = false) String headerClient,
                                                    HttpServletRequest request) {
        Long userId = UserContext.requireUserId();
        String client = req.client != null && !req.client.isBlank() ? req.client : headerClient;
        return ApiResponse.ok(wantService.publish(userId, req.textbookId, req.isbn, req.title,
                req.priceMin, req.priceMax, req.quantity, req.conditionLevel, req.note,
                req.videoUrl, req.expireAt, req.images, req.channel, client,
                request == null ? null : request.getRemoteAddr(),
                Boolean.TRUE.equals(req.boost)));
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
    public ApiResponse<Map<String, Object>> pay(@PathVariable Long id,
                                                @RequestBody(required = false) Map<String, Object> body,
                                                @RequestHeader(value = "X-Cloud-Client", required = false) String headerClient,
                                                HttpServletRequest request) {
        String channel = body == null ? null : (body.get("channel") == null ? null : String.valueOf(body.get("channel")));
        String client = body == null || body.get("client") == null ? headerClient : String.valueOf(body.get("client"));
        return ApiResponse.ok(wantService.pay(UserContext.requireUserId(), id, channel, client,
                request == null ? null : request.getRemoteAddr()));
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) Long schoolId,
                                                             @RequestParam(required = false) String isbn,
                                                             @RequestParam(required = false) String keyword,
                                                             @RequestParam(defaultValue = "1") long page,
                                                             @RequestParam(defaultValue = "10") long size) {
        return ApiResponse.ok(wantService.list(UserContext.currentUserIdOrNull(), schoolId, isbn, keyword, page, size));
    }

    /** 自动匹配：当前卖家在售且与该求购匹配的商品（ISBN 优先，无 ISBN 按书名）。 */
    @GetMapping("/{id}/matches")
    public ApiResponse<Map<String, Object>> matches(@PathVariable Long id) {
        return ApiResponse.ok(wantService.matches(UserContext.requireUserId(), id));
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
        return ApiResponse.ok(wantService.reply(UserContext.requireUserId(), id, req.listingId, req.price, req.message));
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
