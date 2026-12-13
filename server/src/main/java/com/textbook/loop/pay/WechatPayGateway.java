package com.textbook.loop.pay;

import com.textbook.loop.config.AppProps;
import com.wechat.pay.java.core.Config;
import com.wechat.pay.java.core.RSAAutoCertificateConfig;
import com.wechat.pay.java.core.RSAPublicKeyConfig;
import com.wechat.pay.java.core.exception.ServiceException;
import com.wechat.pay.java.core.notification.NotificationConfig;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.payments.nativepay.NativePayService;
import com.wechat.pay.java.service.payments.nativepay.model.Amount;
import com.wechat.pay.java.service.payments.nativepay.model.CloseOrderRequest;
import com.wechat.pay.java.service.payments.nativepay.model.PrepayRequest;
import com.wechat.pay.java.service.payments.nativepay.model.PrepayResponse;
import com.wechat.pay.java.service.payments.nativepay.model.QueryOrderByOutTradeNoRequest;
import com.wechat.pay.java.service.refund.RefundService;
import com.wechat.pay.java.service.refund.model.AmountReq;
import com.wechat.pay.java.service.refund.model.CreateRequest;
import com.wechat.pay.java.service.refund.model.Refund;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * 微信支付 APIv3 网关（Native 扫码）。
 *
 * <p>只在 5 项凭证齐全时才初始化 SDK，避免没配商户号的环境启动即报错；
 * 未配置时 {@link #isConfigured()} 返回 false，由 {@code PaymentService} 决定回落到 mock。</p>
 *
 * <p>注意：{@code RSAAutoCertificateConfig} 会自动下载并轮换微信支付平台证书，
 * 首次调用需要能访问 api.mch.weixin.qq.com。</p>
 */
@Component
public class WechatPayGateway {

    private static final Logger log = LoggerFactory.getLogger(WechatPayGateway.class);

    private final AppProps props;

    private volatile Config config;
    private volatile NativePayService nativePayService;
    private volatile com.wechat.pay.java.service.payments.h5.H5Service h5PayService;
    private volatile RefundService refundService;
    private volatile NotificationParser notificationParser;

    /** 真实扫码可用性缓存：null 未探测 / TRUE 可用 / FALSE 不可用。 */
    private volatile Boolean available;

    public WechatPayGateway(AppProps props) {
        this.props = props;
    }

    /** 凭证是否齐全（商户号 / AppID / 序列号 / 私钥 / APIv3 密钥 / 回调地址）。 */
    public boolean isConfigured() {
        return !blank(props.getWechatMchId())
                && !blank(props.getWechatAppId())
                && !blank(props.getWechatSerialNo())
                && !blank(props.getWechatApiV3Key())
                && !blank(props.getWechatNotifyUrl())
                && privateKeyExists(props.getWechatPrivateKeyPath());
    }

    /** 未配置时给出人能看懂的缺失项，供接口报错使用。 */
    public String missingConfigHint() {
        StringBuilder sb = new StringBuilder();
        if (blank(props.getWechatMchId())) sb.append("APP_WECHAT_MCH_ID ");
        if (blank(props.getWechatAppId())) sb.append("APP_WECHAT_APP_ID ");
        if (blank(props.getWechatSerialNo())) sb.append("APP_WECHAT_SERIAL_NO ");
        if (blank(props.getWechatApiV3Key())) sb.append("APP_WECHAT_API_V3_KEY ");
        if (blank(props.getWechatNotifyUrl())) sb.append("APP_WECHAT_NOTIFY_URL ");
        if (!privateKeyExists(props.getWechatPrivateKeyPath())) sb.append("APP_WECHAT_PRIVATE_KEY_PATH ");
        return sb.toString().trim();
    }

    /** 单笔金额上限保护：服务费场景不可能超过 1 万元，超过视为配置/调用异常。 */
    public static boolean amountInRange(long fen) {
        return fen > 0 && fen <= 1_000_000L;
    }

    /** Native 预下单，返回二维码内容（code_url）。 */
    public String prepay(String payNo, String description, long amountFen) {
        ensureInit();
        PrepayRequest req = new PrepayRequest();
        req.setAppid(props.getWechatAppId());
        req.setMchid(props.getWechatMchId());
        req.setDescription(truncate(description, 120));
        req.setOutTradeNo(payNo);
        req.setNotifyUrl(props.getWechatNotifyUrl());
        req.setAttach("ORDER_FEE");
        Amount amount = new Amount();
        amount.setTotal((int) amountFen);
        amount.setCurrency("CNY");
        req.setAmount(amount);
        try {
            PrepayResponse resp = nativePayService.prepay(req);
            log.info("微信 Native 预下单成功 payNo={} codeUrl={}", payNo, mask(resp.getCodeUrl()));
            return resp.getCodeUrl();
        } catch (ServiceException e) {
            throw new WechatPayException("预下单失败：" + e.getErrorCode() + " " + e.getErrorMessage(), e);
        }
    }

    /**
     * 手机浏览器 H5 预下单：返回 mweb_url，前端直接跳转微信收银台。
     * 只有商户开通了「H5 支付」且已完成域名备案才能在微信外浏览器使用。
     */
    public String prepayH5(String payNo, String description, long amountFen, String clientIp, String appUrl) {
        ensureInit();
        var req = new com.wechat.pay.java.service.payments.h5.model.PrepayRequest();
        req.setAppid(props.getWechatAppId());
        req.setMchid(props.getWechatMchId());
        req.setDescription(truncate(description, 120));
        req.setOutTradeNo(payNo);
        req.setNotifyUrl(props.getWechatNotifyUrl());
        req.setAttach("ORDER_FEE");
        var amount = new com.wechat.pay.java.service.payments.h5.model.Amount();
        amount.setTotal((int) amountFen);
        amount.setCurrency("CNY");
        req.setAmount(amount);
        var scene = new com.wechat.pay.java.service.payments.h5.model.SceneInfo();
        if (!blank(clientIp)) {
            scene.setPayerClientIp(clientIp);
        }
        var h5 = new com.wechat.pay.java.service.payments.h5.model.H5Info();
        h5.setType("Wap");
        h5.setAppName("同窗书");
        h5.setAppUrl(blank(appUrl) ? "https://114-55-1-139.sslip.io/" : appUrl);
        scene.setH5Info(h5);
        req.setSceneInfo(scene);
        try {
            var resp = h5PayService.prepay(req);
            log.info("微信 H5 预下单成功 payNo={} h5Url={}", payNo, mask(resp.getH5Url()));
            return resp.getH5Url();
        } catch (ServiceException e) {
            throw new WechatPayException("H5 预下单失败：" + e.getErrorCode() + " " + e.getErrorMessage(), e);
        }
    }

    /** 按商户订单号查单（回调丢失时兜底）。 */
    public Transaction query(String payNo) {        ensureInit();
        QueryOrderByOutTradeNoRequest req = new QueryOrderByOutTradeNoRequest();
        req.setMchid(props.getWechatMchId());
        req.setOutTradeNo(payNo);
        try {
            return nativePayService.queryOrderByOutTradeNo(req);
        } catch (ServiceException e) {
            throw new WechatPayException("查单失败：" + e.getErrorCode() + " " + e.getErrorMessage(), e);
        }
    }

    /** 关闭预支付单：订单超时/取消时调用，避免用户继续扫码付款。 */
    public void closeQuietly(String payNo) {
        if (!isConfigured()) {
            return;
        }
        try {
            ensureInit();
            CloseOrderRequest req = new CloseOrderRequest();
            req.setMchid(props.getWechatMchId());
            req.setOutTradeNo(payNo);
            nativePayService.closeOrder(req);
            log.info("微信预支付单已关闭 payNo={}", payNo);
        } catch (Exception e) {
            // 已支付或订单不存在都会抛异常，不影响业务：关闭只是尽力而为
            log.warn("关闭微信预支付单跳过 payNo={}：{}", payNo, e.getMessage());
        }
    }

    /** 申请退款：返回微信退款单状态（SUCCESS / PROCESSING / ABNORMAL / CLOSED）。 */
    public Refund refund(String payNo, String refundNo, long totalFen, long refundFen, String reason) {
        ensureInit();
        CreateRequest req = new CreateRequest();
        req.setOutTradeNo(payNo);
        req.setOutRefundNo(refundNo);
        req.setReason(truncate(reason, 80));
        AmountReq amount = new AmountReq();
        amount.setTotal(totalFen);
        amount.setRefund(refundFen);
        amount.setCurrency("CNY");
        req.setAmount(amount);
        try {
            Refund refund = refundService.create(req);
            log.info("微信退款已受理 payNo={} refundNo={} status={}", payNo, refundNo, refund.getStatus());
            return refund;
        } catch (ServiceException e) {
            throw new WechatPayException("退款失败：" + e.getErrorCode() + " " + e.getErrorMessage(), e);
        }
    }

    /**
     * 验签并解密支付结果通知。
     *
     * @return 解密后的交易对象；验签失败抛 {@link WechatPayException}
     */
    public Transaction parseNotify(String serial, String nonce, String signature, String timestamp, String body) {
        ensureInit();
        RequestParam param = new RequestParam.Builder()
                .serialNumber(serial)
                .nonce(nonce)
                .signature(signature)
                .timestamp(timestamp)
                .body(body)
                .build();
        try {
            return notificationParser.parse(param, Transaction.class);
        } catch (Exception e) {
            throw new WechatPayException("回调验签或解密失败：" + e.getMessage(), e);
        }
    }

    /** 交易状态：SUCCESS 表示支付成功。 */
    public static boolean isSuccess(Transaction tx) {
        return tx != null && tx.getTradeState() == Transaction.TradeStateEnum.SUCCESS;
    }

    // ------------------------------------------------------------------ 内部

    /** 是否走「微信支付公钥」模式（验签用公钥，无需下载平台证书）。 */
    public boolean publicKeyMode() {
        return !blank(props.getWechatPublicKeyId()) && !blank(props.getWechatPublicKeyPath());
    }

    private void ensureInit() {
        if (config != null) {
            return;
        }
        synchronized (this) {
            if (config != null) {
                return;
            }
            if (!isConfigured()) {
                throw new WechatPayException("微信支付参数未配置完整，缺少：" + missingConfigHint());
            }
            try {
                Config cfg;
                NotificationConfig nc;
                if (publicKeyMode()) {
                    // 新商户默认「微信支付公钥」模式：验签用公钥，不再下载平台证书
                    RSAPublicKeyConfig pk = new RSAPublicKeyConfig.Builder()
                            .merchantId(props.getWechatMchId())
                            .privateKey(readPrivateKey(props.getWechatPrivateKeyPath()))
                            .merchantSerialNumber(props.getWechatSerialNo())
                            .apiV3Key(props.getWechatApiV3Key())
                            .publicKeyId(props.getWechatPublicKeyId())
                            .publicKey(readPrivateKey(props.getWechatPublicKeyPath()))
                            .build();
                    cfg = pk;
                    nc = pk;
                } else {
                    // 老商户「平台证书」模式：SDK 启动时会调 /v3/certificates 下载并轮换平台证书
                    RSAAutoCertificateConfig pc = new RSAAutoCertificateConfig.Builder()
                            .merchantId(props.getWechatMchId())
                            .privateKey(readPrivateKey(props.getWechatPrivateKeyPath()))
                            .merchantSerialNumber(props.getWechatSerialNo())
                            .apiV3Key(props.getWechatApiV3Key())
                            .build();
                    cfg = pc;
                    nc = pc;
                }
                nativePayService = new NativePayService.Builder().config(cfg).build();
                h5PayService = new com.wechat.pay.java.service.payments.h5.H5Service.Builder().config(cfg).build();
                refundService = new RefundService.Builder().config(cfg).build();
                notificationParser = new NotificationParser(nc);
                config = cfg;
                log.info("微信支付已初始化：mchId={} appId={} mode={} verify={}",
                        props.getWechatMchId(), props.getWechatAppId(), props.getWechatPayMode(),
                        publicKeyMode() ? "PUBLIC_KEY" : "PLATFORM_CERT");
            } catch (Exception e) {
                String hint = publicKeyMode() ? ""
                        : "（若商户平台用的是「微信支付公钥」模式，请配置 APP_WECHAT_PUBLIC_KEY_ID 与 "
                        + "APP_WECHAT_PUBLIC_KEY_PATH；平台证书模式下载失败常见原因是商户 API 证书已过期）";
                throw new WechatPayException("微信支付初始化失败：" + e.getMessage() + hint, e);
            }
        }
    }

    private static String readPrivateKey(String path) {
        try {
            if (path.startsWith("classpath:")) {
                String cp = path.substring("classpath:".length());
                if (cp.startsWith("/")) {
                    cp = cp.substring(1);
                }
                try (InputStream in = new ClassPathResource(cp).getInputStream()) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            return Files.readString(Path.of(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new WechatPayException("读取商户私钥失败：" + path, e);
        }
    }

    private static boolean privateKeyExists(String path) {
        if (blank(path)) {
            return false;
        }
        if (path.startsWith("classpath:")) {
            String cp = path.substring("classpath:".length());
            if (cp.startsWith("/")) {
                cp = cp.substring(1);
            }
            return new ClassPathResource(cp).exists();
        }
        return Files.isReadable(Path.of(path));
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String mask(String s) {
        if (blank(s) || s.length() <= 12) {
            return s;
        }
        return s.substring(0, 10) + "…";
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** 网关异常，业务层转换为 40900/50000。 */
    public static class WechatPayException extends RuntimeException {
        public WechatPayException(String message) {
            super(message);
        }

        public WechatPayException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 仅供测试/诊断：当前生效的模式（native/h5/jsapi）。 */
    public String mode() {
        String m = props.getWechatPayMode();
        return (m == null || m.isBlank()) ? "native" : m.toLowerCase(Locale.ROOT);
    }

    /**
     * 真实扫码当前是否可用：凭证齐全且 SDK 能初始化（能拿到验签材料）。
     * 结果缓存，避免每次前端探测都去下载证书/失败重试。
     */
    public boolean available() {
        if (!isConfigured()) {
            return false;
        }
        Boolean cached = available;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (available != null) {
                return available;
            }
            try {
                ensureInit();
                available = Boolean.TRUE;
            } catch (Exception e) {
                log.warn("微信支付不可用（前端将只显示沙箱支付）：{}", e.getMessage());
                available = Boolean.FALSE;
            }
            return available;
        }
    }
}
