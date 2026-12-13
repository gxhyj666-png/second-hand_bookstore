package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.dto.TokenView;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.AuthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证与个人资料。
 */
@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    public record RegisterReq(String phone, String password, String nickname) {
    }

    public record LoginReq(String account, String password, String loginType) {
    }

    public record WechatReq(String code) {
    }

    public record ProfileReq(String nickname, String avatar, String college, String major, String grade, String dorm,
                             Long schoolId) {
    }

    public record VerifyReq(String studentNo, String realName) {
    }

    public record PasswordReq(String oldPassword, String newPassword) {
    }

    public record PayAccountsReq(String wechat, String alipay, String wechatQr, String alipayQr) {
    }

    @PostMapping("/register")
    public ApiResponse<TokenView> register(@RequestBody RegisterReq req) {
        return ApiResponse.ok(authService.register(req.phone(), req.password(), req.nickname()));
    }

    @PostMapping("/login")
    public ApiResponse<TokenView> login(@RequestBody LoginReq req) {
        return ApiResponse.ok(authService.login(req.account(), req.password(), req.loginType()));
    }

    @PostMapping("/wechat")
    public ApiResponse<TokenView> wechat(@RequestBody WechatReq req) {
        return ApiResponse.ok(authService.wechat(req.code()));
    }

    @GetMapping("/me")
    public ApiResponse<Object> me() {
        return ApiResponse.ok(authService.me(UserContext.requireUserId()));
    }

    /** 当前账号的全部身份（主身份在前），前端据此显示商户 / 运营入口。 */
    @GetMapping("/roles")
    public ApiResponse<java.util.List<String>> roles() {
        return ApiResponse.ok(authService.rolesOf(UserContext.requireUserId()));
    }

    @PutMapping("/profile")
    public ApiResponse<Object> updateProfile(@RequestBody ProfileReq req) {
        return ApiResponse.ok(authService.updateProfile(UserContext.requireUserId(), req.nickname(), req.avatar(),
                req.college(), req.major(), req.grade(), req.dorm(), req.schoolId()));
    }

    @PostMapping("/verify-student")
    public ApiResponse<Object> verifyStudent(@RequestBody VerifyReq req) {
        return ApiResponse.ok(authService.verifyStudent(UserContext.requireUserId(), req.studentNo(), req.realName()));
    }

    /** 个人中心设置/修改密码：短信注册用户首次设置免旧密码。 */
    @PostMapping("/password")
    public ApiResponse<Void> setPassword(@RequestBody PasswordReq req) {
        authService.setPassword(UserContext.requireUserId(), req.oldPassword(), req.newPassword());
        return ApiResponse.ok();
    }

    /**
     * 卖家绑定的交易收款账号（微信 / 支付宝）。只作线下收款展示与默认渠道偏好，
     * 平台不代收货款；两个都绑时微信优先，买家支付时可自由改用另一种。
     */
    @GetMapping("/pay-accounts")
    public ApiResponse<java.util.Map<String, String>> payAccounts() {
        return ApiResponse.ok(authService.payAccounts(UserContext.requireUserId()));
    }

    @PutMapping("/pay-accounts")
    public ApiResponse<java.util.Map<String, String>> savePayAccounts(@RequestBody PayAccountsReq req) {
        return ApiResponse.ok(authService.updatePayAccounts(UserContext.requireUserId(),
                req == null ? null : req.wechat(), req == null ? null : req.alipay(),
                req == null ? null : req.wechatQr(), req == null ? null : req.alipayQr()));
    }
}
