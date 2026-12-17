package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizMeet;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizRefund;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.OrderService;
import com.textbook.loop.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 交易：下单 → 支付 → 约见 → 卖家核销 → 退货/介入 → 爽约上报。
 */
@RestController
@RequestMapping("/v1/orders")
public class OrderController {

    private final OrderService orderService;
    private final PaymentService paymentService;

    public OrderController(OrderService orderService, PaymentService paymentService) {
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    public record CreateReq(Long listingId, Long pointId, String requestId) {
    }

    public record PayReq(String channel, String client) {
    }

    public record VerifyReq(String code, String signPhotoUrl) {
    }

    public record CollectReq(String channel) {
    }

    public record BuyerSignReq(String photoUrl, java.math.BigDecimal lat, java.math.BigDecimal lng) {
    }

    public record MeetReq(String type, String place, LocalDateTime time) {
    }

    public record MeetConfirmReq(boolean agreed, String note) {
    }

    public record RefundReq(String reason, String photoUrl, String refundType, java.math.BigDecimal amount) {
    }

    public record RejectReq(String reason) {
    }

    public record NoteReq(String note) {
    }

    public record ArbitrateReq(boolean buyerWin, String note) {
    }

    @PostMapping
    public ApiResponse<BizOrders> create(@RequestBody CreateReq req) {
        return ApiResponse.ok(orderService.create(UserContext.requireUserId(), req.listingId(),
                req.pointId(), req.requestId()));
    }

    @GetMapping
    public ApiResponse<PageResult<BizOrders>> list(@RequestParam(defaultValue = "buyer") String role,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String keyword,
                                                   @RequestParam(defaultValue = "false") boolean afterSale,
                                                   @RequestParam(defaultValue = "1") long page,
                                                   @RequestParam(defaultValue = "10") long size) {
        return ApiResponse.ok(orderService.list(UserContext.requireUserId(), role, status, keyword,
                afterSale, page, size));
    }

    /** 底部「订单」角标：我买到的 + 我卖出的进行中订单数。 */
    @GetMapping("/action-count")
    public ApiResponse<Map<String, Object>> actionCount() {
        return ApiResponse.ok(orderService.actionCount(UserContext.requireUserId()));
    }

    @GetMapping("/{orderNo}")
    public ApiResponse<BizOrders> detail(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.detail(orderNo, UserContext.requireUserId()));
    }

    /** 该订单的退货/仲裁申请（详情页时间线与售后操作需要） */
    @GetMapping("/{orderNo}/refunds")
    public ApiResponse<java.util.List<BizRefund>> refunds(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.refunds(orderNo, UserContext.requireUserId()));
    }

    /** 卖家确认订单并支付平台服务费（阶梯计费）：PENDING_PAY → MEET_PENDING。 */
    @PostMapping("/{orderNo}/confirm")
    public ApiResponse<BizOrders> confirm(@PathVariable String orderNo,
                                          @RequestBody(required = false) PayReq req,
                                          @RequestHeader(value = "X-Cloud-Client", required = false) String headerClient,
                                          HttpServletRequest request) {
        String client = req != null && req.client() != null && !req.client().isBlank() ? req.client() : headerClient;
        return ApiResponse.ok(orderService.confirm(UserContext.requireUserId(), orderNo,
                req == null ? null : req.channel(), client,
                request == null ? null : request.getRemoteAddr()));
    }

    /** 卖家修改交易地点与时间（只允许一次）。 */
    @PostMapping("/{orderNo}/meet/change")
    public ApiResponse<BizOrders> changeMeet(@PathVariable String orderNo, @RequestBody MeetReq req) {
        return ApiResponse.ok(orderService.changeMeet(UserContext.requireUserId(), orderNo,
                req.place(), req.time()));
    }

    /** 买家确认变更后的交易地点与时间：进入待核销。 */
    @PostMapping("/{orderNo}/meet/confirm")
    public ApiResponse<BizOrders> confirmMeetChange(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.confirmMeetChange(UserContext.requireUserId(), orderNo));
    }

    /** 该订单的支付流水（服务费 / 退款）。 */
    @GetMapping("/{orderNo}/payments")
    public ApiResponse<java.util.List<com.textbook.loop.domain.BizPayment>> payments(@PathVariable String orderNo) {
        orderService.detail(orderNo, UserContext.requireUserId());
        return ApiResponse.ok(paymentService.history(orderNo));
    }

    /** 卖家支付平台服务费：PC 返回二维码；移动端返回收银台跳转链接。 */
    @GetMapping("/{orderNo}/pay/qr")
    public ApiResponse<Map<String, Object>> payQr(@PathVariable String orderNo) {
        Long uid = UserContext.requireUserId();
        BizOrders order = orderService.byNo(orderNo);
        if (!order.getSellerId().equals(uid)) {
            throw BizException.forbidden("只有卖家可以支付平台服务费");
        }
        com.textbook.loop.domain.BizPayment p = paymentService.pendingByOrder(orderNo);
        if (p == null || p.getPayUrl() == null || p.getPayUrl().isBlank()) {
            throw BizException.conflict("当前没有待支付的订单，请重新点击确认订单");
        }
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        String mode = paymentService.payMode(p);
        data.put("payNo", p.getPayNo());
        data.put("codeUrl", p.getPayUrl());
        data.put("amount", p.getAmount());
        data.put("payMode", mode);
        data.put("redirectUrl", paymentService.redirectUrl(p));
        if ("native".equals(mode)) {
            data.put("qrImage", com.textbook.loop.pay.QrCodeUtil.pngBase64(p.getPayUrl(), 360));
        }
        return ApiResponse.ok(data);
    }

    /** 服务费支付状态轮询：顺带主动查单，回调丢失时也能推进订单。 */
    @GetMapping("/{orderNo}/pay/status")
    public ApiResponse<Map<String, Object>> payStatus(@PathVariable String orderNo) {
        Long uid = UserContext.requireUserId();
        orderService.detail(orderNo, uid);
        com.textbook.loop.domain.BizPayment p = paymentService.pendingByOrder(orderNo);
        if (p != null) {
            p = paymentService.queryAndSync(p.getPayNo());
        }
        BizOrders latest = orderService.byNo(orderNo);
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("orderStatus", latest.getStatus());
        data.put("feeStatus", latest.getFeeStatus());
        data.put("payStatus", p == null ? "" : p.getStatus());
        data.put("payNo", p == null ? "" : p.getPayNo());
        data.put("paidAt", latest.getPaidAt());
        return ApiResponse.ok(data);
    }

    @PostMapping("/{orderNo}/cancel")
    public ApiResponse<BizOrders> cancel(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.cancel(UserContext.requireUserId(), orderNo));
    }

    /** 买家出示 6 位核销码（15 分钟有效，且不晚于约定时间后 15 分钟）。 */
    @GetMapping("/{orderNo}/verify-code")
    public ApiResponse<Map<String, Object>> verifyCode(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.verifyCode(orderNo, UserContext.requireUserId()));
    }

    /** 卖家重新生成核销码（约定时间过后 15 分钟内仍可重发，原码立即作废）。 */
    @PostMapping("/{orderNo}/verify-code/regenerate")
    public ApiResponse<Map<String, Object>> regenerateVerifyCode(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.regenerateVerifyCode(UserContext.requireUserId(), orderNo));
    }

    /** 卖家线下核销：核销码 + 签到照片。 */
    @PostMapping("/{orderNo}/verify")
    public ApiResponse<BizOrders> verify(@PathVariable String orderNo, @RequestBody VerifyReq req) {
        return ApiResponse.ok(orderService.verify(UserContext.requireUserId(), orderNo,
                req.code(), req.signPhotoUrl()));
    }

    /** 卖家发起货款收款（待核销阶段）：展示收款账号/收款码，平台不代收。 */
    @PostMapping("/{orderNo}/collect")
    public ApiResponse<BizOrders> collect(@PathVariable String orderNo,
                                          @RequestBody(required = false) CollectReq req) {
        return ApiResponse.ok(orderService.collect(UserContext.requireUserId(), orderNo,
                req == null ? null : req.channel()));
    }

    /** 买卖双方各自确认货款已结清（买家：我已付款；卖家：我已收到款）。 */
    @PostMapping("/{orderNo}/collect/confirm")
    public ApiResponse<BizOrders> confirmCollect(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.confirmCollect(UserContext.requireUserId(), orderNo));
    }

    // ---------------- 约见 ----------------

    /** 买家到场签到：拍照 + 定位（与约定自提点/学校超过 2 公里拒绝）。 */
    @PostMapping("/{orderNo}/buyer-sign")
    public ApiResponse<BizOrders> buyerSign(@PathVariable String orderNo, @RequestBody BuyerSignReq req) {
        return ApiResponse.ok(orderService.buyerSign(UserContext.requireUserId(), orderNo,
                req.photoUrl(), req.lat(), req.lng()));
    }

    /** 双方各自确认完成：都点了才完成，或核销后 24 小时自动完成。 */
    @PostMapping("/{orderNo}/confirm-complete")
    public ApiResponse<BizOrders> confirmComplete(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.confirmComplete(UserContext.requireUserId(), orderNo));
    }

    @PostMapping("/{orderNo}/meets")
    public ApiResponse<BizMeet> proposeMeet(@PathVariable String orderNo, @RequestBody MeetReq req) {
        return ApiResponse.ok(orderService.proposeMeet(UserContext.requireUserId(), orderNo,
                req.type(), req.place(), req.time()));
    }

    @GetMapping("/{orderNo}/meets")
    public ApiResponse<?> meets(@PathVariable String orderNo) {
        return ApiResponse.ok(orderService.meets(orderNo, UserContext.requireUserId()));
    }

    @PostMapping("/meets/{meetId}/confirm")
    public ApiResponse<BizMeet> confirmMeet(@PathVariable Long meetId, @RequestBody MeetConfirmReq req) {
        return ApiResponse.ok(orderService.confirmMeet(UserContext.requireUserId(), meetId, req.agreed(), req.note()));
    }

    // ---------------- 退货 / 介入 ----------------

    @PostMapping("/{orderNo}/refund")
    public ApiResponse<BizRefund> applyRefund(@PathVariable String orderNo, @RequestBody RefundReq req) {
        return ApiResponse.ok(orderService.applyRefund(UserContext.requireUserId(), orderNo,
                req.reason(), req.photoUrl(), req.refundType(), req.amount()));
    }

    @PostMapping("/refunds/{refundId}/agree")
    public ApiResponse<BizRefund> agreeRefund(@PathVariable Long refundId) {
        return ApiResponse.ok(orderService.agreeRefund(UserContext.requireUserId(), refundId));
    }

    @PostMapping("/refunds/{refundId}/reject")
    public ApiResponse<BizRefund> rejectRefund(@PathVariable Long refundId, @RequestBody RejectReq req) {
        return ApiResponse.ok(orderService.rejectRefund(UserContext.requireUserId(), refundId, req.reason()));
    }

    @PostMapping("/refunds/{refundId}/finish")
    public ApiResponse<BizRefund> finishRefund(@PathVariable Long refundId) {
        return ApiResponse.ok(orderService.finishRefund(UserContext.requireUserId(), refundId));
    }

    @PostMapping("/refunds/{refundId}/arbitrate")
    public ApiResponse<BizRefund> requestArbitration(@PathVariable Long refundId, @RequestBody NoteReq req) {
        return ApiResponse.ok(orderService.requestArbitration(UserContext.requireUserId(), refundId, req.note()));
    }

    /** 平台判定（管理员）。 */
    @PostMapping("/refunds/{refundId}/judge")
    public ApiResponse<BizRefund> judge(@PathVariable Long refundId, @RequestBody ArbitrateReq req) {
        UserContext.requireAdmin();
        return ApiResponse.ok(orderService.arbitrate(UserContext.requireUserId(), refundId, req.buyerWin(), req.note()));
    }

    // ---------------- 爽约 ----------------

    @PostMapping("/{orderNo}/no-show")
    public ApiResponse<Map<String, Object>> noShow(@PathVariable String orderNo, @RequestBody NoteReq req) {
        return ApiResponse.ok(orderService.reportNoShow(UserContext.requireUserId(), orderNo, req.note()));
    }
}
