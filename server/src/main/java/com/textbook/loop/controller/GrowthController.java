package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizDistributionCommission;
import com.textbook.loop.domain.BizMerchantMembership;
import com.textbook.loop.domain.BizWithdraw;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.MembershipService;
import com.textbook.loop.service.ReferralService;
import com.textbook.loop.service.WithdrawService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 商户会员 + 平台侧会员/提现/分销管理。 */
@RestController
@RequestMapping("/v1")
public class GrowthController {

    private final MembershipService membershipService;
    private final WithdrawService withdrawService;
    private final ReferralService referralService;

    public GrowthController(MembershipService membershipService, WithdrawService withdrawService,
                            ReferralService referralService) {
        this.membershipService = membershipService;
        this.withdrawService = withdrawService;
        this.referralService = referralService;
    }

    public record BuyReq(String plan, String channel, String client) {
    }

    public record RejectReq(String reason) {
    }

    @GetMapping("/merchant/membership")
    public ApiResponse<Map<String, Object>> membership() {
        return ApiResponse.ok(membershipService.mine(UserContext.requireUserId()));
    }

    @PostMapping("/merchant/membership/buy")
    public ApiResponse<Map<String, Object>> buy(@RequestBody BuyReq req,
                                                @RequestHeader(value = "X-Cloud-Client", required = false) String headerClient,
                                                HttpServletRequest request) {
        String client = req != null && req.client() != null && !req.client().isBlank()
                ? req.client() : headerClient;
        return ApiResponse.ok(membershipService.buy(UserContext.requireUserId(),
                req == null ? null : req.plan(), req == null ? null : req.channel(), client,
                request == null ? null : request.getRemoteAddr()));
    }

    @GetMapping("/admin/withdrawals")
    public ApiResponse<PageResult<BizWithdraw>> withdrawals(@RequestParam(required = false) String status,
                                                            @RequestParam(defaultValue = "1") long page,
                                                            @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(withdrawService.adminList(status, page, size));
    }

    @GetMapping("/admin/withdrawals/stats")
    public ApiResponse<Map<String, Object>> withdrawStats() {
        UserContext.requireAdmin();
        return ApiResponse.ok(withdrawService.stats());
    }

    @PostMapping("/admin/withdrawals/{id}/pay")
    public ApiResponse<BizWithdraw> payWithdraw(@PathVariable Long id) {
        UserContext.requireAdmin();
        return ApiResponse.ok(withdrawService.pay(UserContext.requireUserId(), id));
    }

    @PostMapping("/admin/withdrawals/{id}/reject")
    public ApiResponse<BizWithdraw> rejectWithdraw(@PathVariable Long id, @RequestBody RejectReq req) {
        UserContext.requireAdmin();
        return ApiResponse.ok(withdrawService.reject(UserContext.requireUserId(), id,
                req == null ? "" : req.reason()));
    }

    @GetMapping("/admin/memberships")
    public ApiResponse<List<Map<String, Object>>> memberships() {
        UserContext.requireAdmin();
        return ApiResponse.ok(membershipService.adminList());
    }

    @GetMapping("/admin/distributions")
    public ApiResponse<PageResult<BizDistributionCommission>> distributions(
            @RequestParam(defaultValue = "1") long page, @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(referralService.adminList(page, size));
    }
}
