package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.pay.WechatPayGateway;
import com.textbook.loop.service.PaymentService;
import com.wechat.pay.java.service.payments.model.Transaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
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
    private final PaymentService paymentService;
    private final AppProps props;

    public PaymentController(WechatPayGateway wechatPay, PaymentService paymentService, AppProps props) {
        this.wechatPay = wechatPay;
        this.paymentService = paymentService;
        this.props = props;
    }

    /** 前端探测支付方式：微信扫码是否真的可用（凭证齐全且 SDK 能初始化）。 */
    @GetMapping("/methods")
    public ApiResponse<Map<String, Object>> methods() {
        boolean wechat = wechatPay.available();
        return ApiResponse.ok(Map.of(
                "provider", props.getPayProvider() == null ? "mock" : props.getPayProvider(),
                "wechat", wechat,
                "mock", true,
                "wechatHint", wechat ? "" : "微信支付未开通：商户验签材料未就绪（需要微信支付公钥或平台证书）"));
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
}
