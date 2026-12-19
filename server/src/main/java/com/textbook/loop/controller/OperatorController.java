package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizCommission;
import com.textbook.loop.domain.BizOfflineVerify;
import com.textbook.loop.domain.BizPromotionReward;
import com.textbook.loop.domain.BizTicket;
import com.textbook.loop.domain.BizWithdraw;
import com.textbook.loop.security.LoginUser;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.OperatorService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 运营端：推广码、下线数据、提成明细、投诉处理、线下认证核实。
 */
@RestController
@RequestMapping("/v1")
public class OperatorController {

    private final OperatorService operatorService;

    public OperatorController(OperatorService operatorService) {
        this.operatorService = operatorService;
    }

    /** 推广码绑定：任何登录用户填写运营的推广码，建立上下线关系（只能绑一次）。 */
    @PostMapping("/promotion/bind")
    public ApiResponse<Map<String, Object>> bind(@RequestBody BindReq req) {
        return ApiResponse.ok(operatorService.bind(UserContext.requireUserId(), req.promoCode()));
    }

    /** 公开查询推广码（注册/登录页在绑定前展示「由谁推广」，不需要登录）。 */
    @GetMapping("/promotion/{code}")
    public ApiResponse<Map<String, Object>> lookup(@PathVariable String code) {
        return ApiResponse.ok(operatorService.lookupByCode(code));
    }

    /** 当前用户已绑定的推广关系，前端据此避免重复绑定。 */
    @GetMapping("/promotion/mine")
    public ApiResponse<Map<String, Object>> mine() {
        return ApiResponse.ok(operatorService.mine(UserContext.requireUserId()));
    }

    @GetMapping("/operator/overview")
    public ApiResponse<Map<String, Object>> overview() {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.overview(user.userId()));
    }

    @GetMapping("/operator/invitees")
    public ApiResponse<PageResult<Map<String, Object>>> invitees(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.invitees(user.userId(), status, page, size));
    }

    /** v1.4 推广二维码（240×240 PNG base64）。 */
    @GetMapping("/operator/promo-qr")
    public ApiResponse<Map<String, Object>> promoQr() {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.promoQr(user.userId()));
    }

    /** v1.4 下线审核（只能审核自己名下）。 */
    @PostMapping("/operator/invitees/{inviteeId}/review")
    public ApiResponse<Map<String, Object>> reviewInvitee(@PathVariable Long inviteeId,
                                                          @RequestBody ReviewInviteeReq req) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.reviewInvitee(user.userId(), inviteeId,
                Boolean.TRUE.equals(req.approved()), req.remark()));
    }

    /** v1.4 运营提现收款设置。 */
    @GetMapping("/operator/withdraw/settings")
    public ApiResponse<Map<String, Object>> withdrawSettings() {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.withdrawSettings(user.userId()));
    }

    @PutMapping("/operator/withdraw/settings")
    public ApiResponse<Map<String, Object>> updateWithdrawSettings(@RequestBody WithdrawSettingsReq req) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.updateWithdrawSettings(user.userId(), req.wechat(), req.alipay()));
    }

    /** v1.4 运营提现记录（复用 biz_withdraw）。 */
    @GetMapping("/operator/withdrawals")
    public ApiResponse<PageResult<BizWithdraw>> withdrawals(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.withdrawals(user.userId(), status, page, size));
    }

    /** v1.4 运营申请提现（复用 WithdrawService.create）。 */
    @PostMapping("/operator/withdrawals")
    public ApiResponse<BizWithdraw> createWithdrawal(@RequestBody OperatorWithdrawReq req) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.createWithdrawal(user.userId(), req.amount(),
                req.accountType(), req.accountName(), req.accountNo()));
    }

    @GetMapping("/operator/commissions")
    public ApiResponse<PageResult<BizCommission>> commissions(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.commissions(user.userId(), status, page, size));
    }

    /** 拉新奖励明细：凭推广链接完成登录/注册的人头奖励（0.1 元/人）。 */
    @GetMapping("/operator/rewards")
    public ApiResponse<PageResult<BizPromotionReward>> rewards(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.rewards(user.userId(), status, page, size));
    }

    /** 收入趋势：按周或按月看提成 + 拉新奖励的数额。 */
    @GetMapping("/operator/earnings")
    public ApiResponse<Map<String, Object>> earnings(
            @RequestParam(defaultValue = "week") String granularity,
            @RequestParam(defaultValue = "0") int count) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.earnings(user.userId(), granularity, count));
    }

    @GetMapping("/operator/complaints")
    public ApiResponse<PageResult<BizTicket>> complaints(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        requireOperator();
        return ApiResponse.ok(operatorService.complaints(status, page, size));
    }

    @PostMapping("/operator/complaints/{id}/handle")
    public ApiResponse<BizTicket> handleComplaint(@PathVariable Long id, @RequestBody HandleComplaintReq req) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.handleComplaint(user.userId(), id, req.status(), req.result()));
    }

    /** 用户提交线下认证材料（运营线下核验）。 */
    @PostMapping("/verify/offline")
    public ApiResponse<BizOfflineVerify> applyOffline(@RequestBody OfflineApplyReq req) {
        return ApiResponse.ok(operatorService.applyOffline(UserContext.requireUserId(),
                req.verifyType(), req.materialUrl(), req.note()));
    }

    @GetMapping("/operator/offline-verifies")
    public ApiResponse<PageResult<BizOfflineVerify>> offlineVerifies(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        requireOperator();
        return ApiResponse.ok(operatorService.offlineVerifies(status, page, size));
    }

    @PostMapping("/operator/offline-verifies/{id}/review")
    public ApiResponse<BizOfflineVerify> reviewOffline(@PathVariable Long id,
                                                      @RequestBody OfflineReviewReq req) {
        LoginUser user = requireOperator();
        return ApiResponse.ok(operatorService.reviewOffline(user.userId(), id, req.passed(), req.remark()));
    }

    private LoginUser requireOperator() {
        UserContext.requireOperator();
        return UserContext.require();
    }

    public record BindReq(String promoCode) {
    }

    public record HandleComplaintReq(String status, String result) {
    }

    public record OfflineApplyReq(String verifyType, String materialUrl, String note) {
    }

    public record OfflineReviewReq(boolean passed, String remark) {
    }

    public record ReviewInviteeReq(Boolean approved, String remark) {
    }

    public record WithdrawSettingsReq(String wechat, String alipay) {
    }

    public record OperatorWithdrawReq(BigDecimal amount, String accountType, String accountName, String accountNo) {
    }
}
