package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizGroupBuy;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizReview;
import com.textbook.loop.domain.BizTicket;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUpgradeCode;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.AdminService;
import com.textbook.loop.service.MerchantService;
import com.textbook.loop.service.OperatorService;
import com.textbook.loop.service.TicketService;
import com.textbook.loop.service.UpgradeService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 运营后台（管理员/店员）。所有方法第一行做权限校验，
 * 这样即使拦截器只解析 token，也不会出现越权访问后台接口。
 */
@RestController
@RequestMapping("/v1/admin")
public class AdminController {

    private final AdminService adminService;
    private final TicketService ticketService;
    private final MerchantService merchantService;
    private final UpgradeService upgradeService;
    private final OperatorService operatorService;

    public AdminController(AdminService adminService, TicketService ticketService,
                           MerchantService merchantService, UpgradeService upgradeService,
                           OperatorService operatorService) {
        this.adminService = adminService;
        this.ticketService = ticketService;
        this.merchantService = merchantService;
        this.upgradeService = upgradeService;
        this.operatorService = operatorService;
    }

    public record GenerateCodesReq(String targetRole, Integer count, Integer expireDays) {
    }

    public record RejectReq(String reason) {
    }

    public record VerifyStudentReq(Boolean approved, String reason) {
    }

    public record ResolveReq(String status, String result) {
    }

    @GetMapping("/dashboard")
    public ApiResponse<Map<String, Object>> dashboard() {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.dashboard());
    }

    @GetMapping("/users")
    public ApiResponse<PageResult<SysUser>> users(@RequestParam(required = false) String keyword,
                                                  @RequestParam(required = false) String role,
                                                  @RequestParam(required = false) String status,
                                                  @RequestParam(defaultValue = "1") long page,
                                                  @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.users(keyword, role, status, page, size));
    }

    @PostMapping("/users/{id}/verify")
    public ApiResponse<Void> verifyStudent(@PathVariable Long id, @RequestBody VerifyStudentReq req) {
        UserContext.requireAdmin();
        adminService.verifyStudent(UserContext.requireUserId(), id,
                req.approved() == null || req.approved(), req.reason());
        return ApiResponse.ok();
    }

    @PostMapping("/users/{id}/freeze")
    public ApiResponse<Void> freeze(@PathVariable Long id) {
        UserContext.requireAdmin();
        adminService.freeze(UserContext.requireUserId(), id, true);
        return ApiResponse.ok();
    }

    @PostMapping("/users/{id}/unfreeze")
    public ApiResponse<Void> unfreeze(@PathVariable Long id) {
        UserContext.requireAdmin();
        adminService.freeze(UserContext.requireUserId(), id, false);
        return ApiResponse.ok();
    }

    @GetMapping("/listings")
    public ApiResponse<PageResult<BizListing>> listings(@RequestParam(required = false) String status,
                                                        @RequestParam(required = false) String keyword,
                                                        @RequestParam(defaultValue = "1") long page,
                                                        @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.listings(status, keyword, page, size));
    }

    @PostMapping("/listings/{id}/approve")
    public ApiResponse<Void> approve(@PathVariable Long id) {
        UserContext.requireAdmin();
        adminService.approveListing(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/listings/{id}/reject")
    public ApiResponse<Void> reject(@PathVariable Long id, @RequestBody(required = false) RejectReq req) {
        UserContext.requireAdmin();
        adminService.rejectListing(UserContext.requireUserId(), id, req == null ? null : req.reason());
        return ApiResponse.ok();
    }

    @GetMapping("/orders")
    public ApiResponse<PageResult<Map<String, Object>>> orders(@RequestParam(required = false) String status,
                                                     @RequestParam(defaultValue = "1") long page,
                                                     @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.orders(status, page, size));
    }

    /** 后台按订单号查详情（仲裁页使用，不做买卖双方归属校验）。 */
    @GetMapping("/orders/{orderNo}")
    public ApiResponse<BizOrders> orderDetail(@PathVariable String orderNo) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.orderDetail(orderNo));
    }

    @GetMapping("/textbooks")
    public ApiResponse<PageResult<SysTextbook>> textbooks(@RequestParam(required = false) String keyword,
                                                          @RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.textbooks(keyword, page, size));
    }

    @PostMapping("/textbooks")
    public ApiResponse<SysTextbook> saveTextbook(@RequestBody SysTextbook book) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.saveTextbook(UserContext.requireUserId(), book));
    }

    @DeleteMapping("/textbooks/{id}")
    public ApiResponse<Void> deleteTextbook(@PathVariable Long id) {
        UserContext.requireAdmin();
        adminService.deleteTextbook(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    /** 教材关联课程（后台教材库展开行用）。 */
    @GetMapping("/textbooks/{id}/courses")
    public ApiResponse<?> textbookCourses(@PathVariable Long id) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.textbookCourses(id));
    }

    @GetMapping("/tickets")
    public ApiResponse<PageResult<BizTicket>> tickets(@RequestParam(required = false) String status,
                                                      @RequestParam(defaultValue = "1") long page,
                                                      @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(ticketService.listAll(status, page, size));
    }

    @PostMapping("/tickets/{id}/resolve")
    public ApiResponse<BizTicket> resolve(@PathVariable Long id, @RequestBody ResolveReq req) {
        UserContext.requireAdmin();
        return ApiResponse.ok(ticketService.resolve(UserContext.requireUserId(), id, req.status(), req.result()));
    }

    @GetMapping("/group-buys")
    public ApiResponse<PageResult<BizGroupBuy>> groupBuys(@RequestParam(required = false) String status,
                                                          @RequestParam(defaultValue = "1") long page,
                                                          @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.groupBuys(status, page, size));
    }

    @GetMapping("/reviews")
    public ApiResponse<PageResult<BizReview>> reviews(@RequestParam(defaultValue = "1") long page,
                                                      @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.reviews(page, size));
    }

    @PostMapping("/reviews/{id}/hide")
    public ApiResponse<Void> hideReview(@PathVariable Long id) {
        UserContext.requireAdmin();
        adminService.hideReview(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    public record MerchantReviewReq(boolean approved, String reason) {
    }

    /** 商户入驻审核列表。 */
    @GetMapping("/merchants")
    public ApiResponse<?> merchants(@RequestParam(required = false) String status,
                                    @RequestParam(defaultValue = "1") long page,
                                    @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(merchantService.adminList(status));
    }

    /** 商户审核：通过后角色升级为 MERCHANT，可批量上下架。 */
    @PostMapping("/merchants/{id}/review")
    public ApiResponse<?> reviewMerchant(@PathVariable Long id, @RequestBody MerchantReviewReq req) {
        UserContext.requireAdmin();
        return ApiResponse.ok(merchantService.review(UserContext.requireUserId(), id, req.approved(), req.reason()));
    }

    // ---------------- 进阶码 / 运营端 ----------------

    /** 批量生成进阶码（商户码 / 运营码），返回明文码，便于线下发放。 */
    @PostMapping("/upgrade-codes")
    public ApiResponse<?> generateUpgradeCodes(@RequestBody GenerateCodesReq req) {
        UserContext.requireAdmin();
        return ApiResponse.ok(upgradeService.generate(UserContext.requireUserId(), req.targetRole(),
                req.count() == null ? 1 : req.count(), req.expireDays() == null ? 30 : req.expireDays()));
    }

    @GetMapping("/upgrade-codes")
    public ApiResponse<PageResult<SysUpgradeCode>> upgradeCodes(@RequestParam(required = false) String targetRole,
                                                               @RequestParam(required = false) String status,
                                                               @RequestParam(defaultValue = "1") long page,
                                                               @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(upgradeService.list(targetRole, status, page, size));
    }

    @PostMapping("/upgrade-codes/{id}/revoke")
    public ApiResponse<SysUpgradeCode> revokeUpgradeCode(@PathVariable Long id) {
        UserContext.requireAdmin();
        return ApiResponse.ok(upgradeService.revoke(id));
    }

    /** 运营人员及其推广业绩。 */
    @GetMapping("/operators")
    public ApiResponse<PageResult<Map<String, Object>>> operators(@RequestParam(defaultValue = "1") long page,
                                                                 @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(operatorService.operators(page, size));
    }

    /** 结算某个运营名下所有待结算提成（打款仍线下完成，这里只改流水状态）。 */
    @PostMapping("/operators/{id}/settle")
    public ApiResponse<Map<String, Object>> settleOperator(@PathVariable Long id) {
        UserContext.requireAdmin();
        return ApiResponse.ok(operatorService.settlePending(id));
    }

    // ---------------- P3：内容审核 / 封禁 / 操作日志 ----------------

    public record AuditReviewReq(boolean approved, String reason) {
    }

    public record BanReq(int days, String reason) {
    }

    @GetMapping("/audits")
    public ApiResponse<PageResult<com.textbook.loop.domain.SysContentAudit>> audits(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String bizType,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.audits(status, bizType, page, size));
    }

    // ------------------------------------------------------------------ v1.4 风控

    @GetMapping("/risk/overview")
    public ApiResponse<java.util.Map<String, Object>> riskOverview() {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.riskOverview());
    }

    @GetMapping("/risk/users")
    public ApiResponse<PageResult<java.util.Map<String, Object>>> riskUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean onlyFlagged,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.riskUsers(keyword, onlyFlagged, page, size));
    }

    public record RiskFlagReq(Boolean flagged, String reason, Boolean hideListings) {
    }

    @PostMapping("/risk/users/{id}/flag")
    public ApiResponse<java.util.Map<String, Object>> flagRiskUser(@PathVariable Long id,
                                                                   @RequestBody RiskFlagReq req) {
        UserContext.requireAdmin();
        boolean flagged = req != null && Boolean.TRUE.equals(req.flagged());
        String reason = req == null ? "" : req.reason();
        Boolean hide = req == null ? null : req.hideListings();
        return ApiResponse.ok(adminService.flagRiskUser(UserContext.requireUserId(), id, flagged, reason, hide));
    }

    @PostMapping("/audits/{id}/review")
    public ApiResponse<Void> reviewAudit(@PathVariable Long id, @RequestBody AuditReviewReq req) {
        UserContext.requireAdmin();
        adminService.reviewAudit(UserContext.requireUserId(), id, req.approved(), req.reason());
        return ApiResponse.ok(null);
    }

    @GetMapping("/bans")
    public ApiResponse<PageResult<com.textbook.loop.domain.SysUserBan>> bans(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.bans(status, page, size));
    }

    @PostMapping("/users/{id}/ban")
    public ApiResponse<Void> ban(@PathVariable Long id, @RequestBody BanReq req) {
        UserContext.requireAdmin();
        adminService.ban(UserContext.requireUserId(), id, req.days(), req.reason());
        return ApiResponse.ok(null);
    }

    @PostMapping("/users/{id}/unban")
    public ApiResponse<Void> unban(@PathVariable Long id) {
        UserContext.requireAdmin();
        adminService.unban(UserContext.requireUserId(), id);
        return ApiResponse.ok(null);
    }

    @GetMapping("/logs")
    public ApiResponse<PageResult<com.textbook.loop.domain.SysAdminLog>> logs(
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(adminService.logs(action, page, size));
    }}

