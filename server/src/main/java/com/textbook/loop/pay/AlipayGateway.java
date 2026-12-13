package com.textbook.loop.pay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.textbook.loop.config.AppProps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 支付宝网关（手机网站支付 alipay.trade.wap.pay + 查单 + 退款 + 异步通知验签）。
 *
 * <p>签名统一 RSA2（SHA256withRSA）。应用私钥必须是 PKCS8 格式（支付宝密钥工具导出的
 * 「应用私钥」），支付宝公钥用于回调验签。</p>
 *
 * <p>只在 AppID 与私钥可读时才认为「已配置」，避免没配密钥的环境启动即报错；
 * 未配置时由 {@link com.textbook.loop.service.PaymentService} 拒绝发起支付宝支付。</p>
 */
@Component
public class AlipayGateway {

    private static final Logger log = LoggerFactory.getLogger(AlipayGateway.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 支付宝手机网站支付要求返回码 10000 */
    private static final String OK_CODE = "10000";

    private final AppProps props;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private volatile PrivateKey privateKey;
    private volatile PublicKey publicKey;
    private volatile String keyError;

    public AlipayGateway(AppProps props) {
        this.props = props;
    }

    /** AppID 与私钥都可读才算「已配置」。 */
    public boolean isConfigured() {
        return !blank(props.getAlipayAppId()) && loadPrivateKey() != null;
    }

    /** 手机网站支付还要求异步通知与同步跳回地址（支付宝接口硬性要求）。 */
    public boolean wapReady() {
        return isConfigured()
                && !blank(props.getAlipayNotifyUrl())
                && !blank(props.getAlipayReturnUrl());
    }

    public String missingConfigHint() {
        StringBuilder sb = new StringBuilder();
        if (blank(props.getAlipayAppId())) sb.append("APP_ALIPAY_APP_ID ");
        if (loadPrivateKey() == null) sb.append("APP_ALIPAY_PRIVATE_KEY_PATH ");
        if (blank(props.getAlipayNotifyUrl())) sb.append("APP_ALIPAY_NOTIFY_URL ");
        if (blank(props.getAlipayReturnUrl())) sb.append("APP_ALIPAY_RETURN_URL ");
        return sb.toString().trim();
    }

    /** 最近一次密钥加载失败的原因（给接口报错用，避免只报「配置缺失」）。 */
    public String keyError() {
        return keyError == null ? "" : keyError;
    }

    /**
     * 生成手机网站支付跳转链接：用户在手机浏览器打开后进入支付宝收银台，
     * 付完款由 {@code return_url} 跳回、{@code notify_url} 异步落账。
     */
    public String wapPayUrl(String payNo, String subject, java.math.BigDecimal amountYuan, String quitUrl) {
        if (!wapReady()) {
            throw new AlipayException("支付宝手机网站支付未配置完整：" + missingConfigHint());
        }
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", payNo);
        biz.put("total_amount", amountYuan.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        biz.put("subject", subject);
        biz.put("product_code", "QUICK_WAP_WAY");
        biz.put("timeout_express", "15m");
        String quit = blank(quitUrl) ? props.getAlipayReturnUrl() : quitUrl;
        if (!blank(quit)) {
            biz.put("quit_url", quit);
        }

        Map<String, String> params = new TreeMap<>();
        params.put("app_id", props.getAlipayAppId());
        params.put("method", "alipay.trade.wap.pay");
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TS_FMT));
        params.put("version", "1.0");
        params.put("notify_url", props.getAlipayNotifyUrl());
        params.put("return_url", props.getAlipayReturnUrl());
        params.put("biz_content", writeJson(biz));
        params.put("sign", sign(params));
        log.info("支付宝手机网站支付已生成 payNo={}", payNo);
        return gateway() + "?" + encodeQuery(params);
    }

    /** 查单结果：NOT_EXIST 表示用户还没付款或单号未生成。 */
    public record Trade(String tradeStatus, String tradeNo, String totalAmount) {
        public boolean success() {
            return "TRADE_SUCCESS".equals(tradeStatus) || "TRADE_FINISHED".equals(tradeStatus);
        }
    }

    public Trade query(String payNo) {
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", payNo);
        JsonNode node = execute("alipay.trade.query", biz);
        if (!OK_CODE.equals(text(node, "code"))) {
            String subCode = text(node, "sub_code");
            if ("ACQ.TRADE_NOT_EXIST".equals(subCode)) {
                return new Trade("NOT_EXIST", "", "");
            }
            throw new AlipayException("查单失败：" + text(node, "sub_code") + " " + text(node, "sub_msg"));
        }
        return new Trade(text(node, "trade_status"), text(node, "trade_no"), text(node, "total_amount"));
    }

    /** 退款：返回是否受理成功。支付宝退款金额为元。 */
    public boolean refund(String payNo, String refundNo, java.math.BigDecimal amountYuan, String reason) {
        Map<String, Object> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", payNo);
        biz.put("refund_amount", amountYuan.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
        biz.put("out_request_no", refundNo);
        biz.put("refund_reason", reason);
        JsonNode node = execute("alipay.trade.refund", biz);
        if (!OK_CODE.equals(text(node, "code"))) {
            throw new AlipayException("退款失败：" + text(node, "sub_code") + " " + text(node, "sub_msg"));
        }
        return true;
    }

    /** 关闭未支付的支付宝订单（尽力而为，失败只记日志）。 */
    public void closeQuietly(String payNo) {
        if (!isConfigured()) {
            return;
        }
        try {
            Map<String, Object> biz = new LinkedHashMap<>();
            biz.put("out_trade_no", payNo);
            execute("alipay.trade.close", biz);
            log.info("支付宝订单已关闭 payNo={}", payNo);
        } catch (Exception e) {
            log.warn("关闭支付宝订单跳过 payNo={}：{}", payNo, e.getMessage());
        }
    }

    /**
     * 异步通知验签：去掉 sign / sign_type 后按参数名排序拼成 k=v&…，
     * 用支付宝公钥做 RSA2 校验。验签失败一律拒绝。
     */
    public boolean verifyNotify(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return false;
        }
        String sign = params.get("sign");
        if (blank(sign)) {
            return false;
        }
        PublicKey pk = loadPublicKey();
        if (pk == null) {
            log.error("支付宝公钥不可用，无法验签：{}", keyError);
            return false;
        }
        TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> e : params.entrySet()) {
            String k = e.getKey();
            if ("sign".equals(k) || "sign_type".equals(k) || e.getValue() == null || e.getValue().isEmpty()) {
                continue;
            }
            sorted.put(k, e.getValue());
        }
        String content = join(sorted);
        try {
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initVerify(pk);
            sig.update(content.getBytes(StandardCharsets.UTF_8));
            return sig.verify(Base64.getDecoder().decode(sign));
        } catch (Exception e) {
            log.warn("支付宝通知验签失败：{}", e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------------ 内部

    private JsonNode execute(String method, Map<String, Object> biz) {
        if (!isConfigured()) {
            throw new AlipayException("支付宝未配置：" + missingConfigHint());
        }
        Map<String, String> params = new TreeMap<>();
        params.put("app_id", props.getAlipayAppId());
        params.put("method", method);
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TS_FMT));
        params.put("version", "1.0");
        params.put("biz_content", writeJson(biz));
        params.put("sign", sign(params));
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(gateway()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(encodeQuery(params)))
                    .build();
            HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode root = JSON.readTree(resp.body());
            JsonNode node = root.get(method.replace('.', '_') + "_response");
            if (node == null) {
                throw new AlipayException("支付宝响应格式异常：" + truncated(resp.body()));
            }
            return node;
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AlipayException("支付宝接口调用失败：" + e.getMessage());
        }
    }

    private String sign(Map<String, String> params) {
        PrivateKey key = loadPrivateKey();
        if (key == null) {
            throw new AlipayException("支付宝应用私钥不可用：" + (blank(keyError) ? "APP_ALIPAY_PRIVATE_KEY_PATH" : keyError));
        }
        TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if ("sign".equals(e.getKey()) || blank(e.getValue())) {
                continue;
            }
            sorted.put(e.getKey(), e.getValue());
        }
        try {
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(key);
            sig.update(join(sorted).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(sig.sign());
        } catch (Exception e) {
            throw new AlipayException("支付宝签名失败：" + e.getMessage());
        }
    }

    private static String join(TreeMap<String, String> sorted) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static String encodeQuery(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(urlEncode(e.getKey())).append('=').append(urlEncode(e.getValue()));
        }
        return sb.toString();
    }

    private static String urlEncode(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }

    private static String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            throw new AlipayException("支付宝请求参数序列化失败：" + e.getMessage());
        }
    }

    private String gateway() {
        String gw = props.getAlipayGateway();
        return blank(gw) ? "https://openapi.alipay.com/gateway.do" : gw.trim();
    }

    private PrivateKey loadPrivateKey() {
        if (privateKey != null) {
            return privateKey;
        }
        String path = props.getAlipayPrivateKeyPath();
        if (blank(path)) {
            return null;
        }
        try {
            byte[] raw = readKeyBytes(path);
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(raw));
            keyError = null;
            return privateKey;
        } catch (Exception e) {
            keyError = "应用私钥读取失败（需 PKCS8 格式 pem）：" + e.getMessage();
            return null;
        }
    }

    private PublicKey loadPublicKey() {
        if (publicKey != null) {
            return publicKey;
        }
        String path = props.getAlipayPublicKeyPath();
        if (blank(path)) {
            keyError = "未配置 APP_ALIPAY_PUBLIC_KEY_PATH";
            return null;
        }
        try {
            byte[] raw = readKeyBytes(path);
            publicKey = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(raw));
            return publicKey;
        } catch (Exception e) {
            keyError = "支付宝公钥读取失败：" + e.getMessage();
            return null;
        }
    }

    private static byte[] readKeyBytes(String path) throws IOException {
        String p = path.trim();
        byte[] raw;
        if (p.startsWith("classpath:")) {
            try (var in = new ClassPathResource(p.substring("classpath:".length())).getInputStream()) {
                raw = in.readAllBytes();
            }
        } else if (p.startsWith("file:")) {
            raw = Files.readAllBytes(Path.of(URI.create(p)));
        } else {
            raw = Files.readAllBytes(Path.of(p));
        }
        String text = new String(raw, StandardCharsets.UTF_8);
        if (text.contains("-----BEGIN")) {
            String b64 = text.replaceAll("-----BEGIN [^-]+-----", "")
                    .replaceAll("-----END [^-]+-----", "")
                    .replaceAll("\\s", "");
            raw = Base64.getDecoder().decode(b64);
        }
        return raw;
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v == null || v.isNull() ? "" : v.asText("");
    }

    private static String truncated(String s) {
        if (s == null) {
            return "";
        }
        String one = s.replaceAll("\\s+", " ").trim();
        return one.length() > 120 ? one.substring(0, 120) + "…" : one;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** 支付宝网关异常（配置/签名/网络/业务错误），由 PaymentService 翻译成 40900。 */
    public static class AlipayException extends RuntimeException {
        public AlipayException(String message) {
            super(message);
        }
    }
}
