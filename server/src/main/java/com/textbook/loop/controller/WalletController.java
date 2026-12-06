package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizDistributionCommission;
import com.textbook.loop.domain.BizWalletFlow;
import com.textbook.loop.domain.BizWithdraw;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.ReferralService;
import com.textbook.loop.service.WalletService;
import com.textbook.loop.service.WithdrawService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/** 钱包、提现、分销（用户侧）。 */
@RestController
@RequestMapping("/v1")
public class WalletController {

    private final WalletService walletService;
    private final WithdrawService withdrawService;
    private final ReferralService referralService;

    public WalletController(WalletService walletService, WithdrawService withdrawService,
                            ReferralService referralService) {
        this.walletService = walletService;
        this.withdrawService = withdrawService;
        this.referralService = referralService;
    }

    public record BindReq(String code) {
    }

    public record WithdrawReq(BigDecimal amount, String accountType, String accountName, String accountNo) {
    }

    @GetMapping("/wallet")
    public ApiResponse<Map<String, Object>> wallet() {
        return ApiResponse.ok(walletService.summary(UserContext.requireUserId()));
    }

    @GetMapping("/wallet/flows")
    public ApiResponse<PageResult<BizWalletFlow>> flows(@RequestParam(defaultValue = "1") long page,
                                                        @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(walletService.flows(UserContext.requireUserId(), page, size));
    }

    @PostMapping("/withdrawals")
    public ApiResponse<BizWithdraw> withdraw(@RequestBody WithdrawReq req) {
        return ApiResponse.ok(withdrawService.create(UserContext.requireUserId(), req.amount(),
                req.accountType(), req.accountName(), req.accountNo()));
    }

    @GetMapping("/withdrawals/mine")
    public ApiResponse<PageResult<BizWithdraw>> myWithdrawals(@RequestParam(defaultValue = "1") long page,
                                                              @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(withdrawService.mine(UserContext.requireUserId(), page, size));
    }

    @GetMapping("/referral/mine")
    public ApiResponse<Map<String, Object>> myReferral() {
        return ApiResponse.ok(referralService.mine(UserContext.requireUserId()));
    }

    @PostMapping("/referral/bind")
    public ApiResponse<Map<String, Object>> bind(@RequestBody BindReq req) {
        return ApiResponse.ok(referralService.bind(UserContext.requireUserId(), req.code()));
    }

    @GetMapping("/referral/commissions")
    public ApiResponse<PageResult<BizDistributionCommission>> commissions(
            @RequestParam(defaultValue = "1") long page, @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(referralService.commissions(UserContext.requireUserId(), page, size));
    }
}
