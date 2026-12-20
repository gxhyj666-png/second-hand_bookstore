package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.BizException;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.pay.AlipayGateway;
import com.textbook.loop.pay.WechatPayGateway;
import com.textbook.loop.service.PaymentService;
import com.wechat.pay.java.service.payments.model.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 微信支付结果通知（APIv3）。
 *
 * <p>微信要求：处理成功返回 200 + {"code":"SUCCESS"}；否则返回非 200，微信会按策略重试。
 * 该接口不走登录鉴权，安全性由签名验证保证（{@code Wechatpay-Signature} + 平台证书）。</p>
 */
@RestController
@RequestMapping("/v1/pay")
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private final WechatPayGateway wechatPay;
    private final AlipayGateway alipay;
    private final PaymentService paymentService;
    private final AppProps props;

    public PaymentController(WechatPayGateway wechatPay, AlipayGateway alipay,
                             PaymentService paymentService, AppProps props) {
        this.wechatPay = wechatPay;
        this.alipay = alipay;
        this.paymentService = paymentService;
        this.props = props;
    }

    /** 前端探测支付方式：微信扫码 / 微信 H5 / 支付宝手机网站支付是否可用。 */
    @GetMapping("/methods")
    public ApiResponse<Map<String, Object>> methods() {
        boolean wechat = wechatPay.available();
        boolean alipayOk = alipay.isConfigured();
        String mode = "h5".equalsIgnoreCase(props.getWechatPayMode()) ? "h5" : "native";
        return ApiResponse.ok(Map.of(
                "provider", props.getPayProvider() == null ? "mock" : props.getPayProvider(),
                "wechat", wechat,
                "wechatMode", mode,
                "alipay", alipayOk,
                "alipayWap", alipay.wapReady(),
                "mock", true,
                "wechatHint", wechat ? "" : "微信支付未开通：商户验签材料未就绪（需要微信支付公钥或平台证书）",
                "alipayHint", !alipayOk
                        ? "支付宝未开通，缺少配置：" + alipay.missingConfigHint()
                        : (alipay.wapReady() ? "" : "支付宝手机网站支付缺配置：" + alipay.missingConfigHint())));
    }

    /** 通用支付单查单（会员 / 加急等独立场景）：仅本人可查，返回二维码或跳转链接与到账状态。 */
    @GetMapping("/{payNo}/status")
    public ApiResponse<Map<String, Object>> status(@PathVariable String payNo) {
        Long userId = UserContext.requireUserId();
        BizPayment p = paymentService.byNo(payNo);
        if (p == null) {
            throw BizException.notFound("支付单不存在：" + payNo);
        }
        if (p.getUserId() == null || !p.getUserId().equals(userId)) {
            throw BizException.forbidden("只能查看自己的支付单");
        }
        p = paymentService.queryAndSync(payNo);
        return ApiResponse.ok(paymentService.payView(p));
    }

    @PostMapping("/wechat/notify")
    public ResponseEntity<Map<String, String>> wechatNotify(
            @RequestHeader(value = "Wechatpay-Serial", required = false) String serial,
            @RequestHeader(value = "Wechatpay-Nonce", required = false) String nonce,
            @RequestHeader(value = "Wechatpay-Signature", required = false) String signature,
            @RequestHeader(value = "Wechatpay-Timestamp", required = false) String timestamp,
            @RequestBody(required = false) String body) {
        try {
            Transaction tx = wechatPay.parseNotify(serial, nonce, signature, timestamp, body);
            paymentService.handleWechatNotify(tx);
            log.info("微信支付回调成功 outTradeNo={} transactionId={}",
                    tx.getOutTradeNo(), tx.getTransactionId());
            return ResponseEntity.ok(Map.of("code", "SUCCESS", "message", "成功"));
        } catch (Exception e) {
            log.error("微信支付回调处理失败：{}", e.getMessage(), e);
            String msg = e.getMessage() == null ? "处理失败" : e.getMessage();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("code", "FAIL", "message", msg));
        }
    }

    /** 支付宝异步通知：验签通过并落账后必须返回纯文本 success，否则支付宝会持续重试。 */
    @PostMapping("/alipay/notify")
    public String alipayNotify(@RequestParam Map<String, String> params) {
        try {
            paymentService.handleAlipayNotify(params);
            log.info("支付宝回调成功 outTradeNo={} tradeStatus={}",
                    params.get("out_trade_no"), params.get("trade_status"));
            return "success";
        } catch (Exception e) {
            log.error("支付宝回调处理失败：{}", e.getMessage(), e);
            return "failure";
        }
    }
}
