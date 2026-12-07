package com.textbook.loop.pay;

import com.textbook.loop.config.AppProps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 微信支付配置判定：凭证不全时不能悄悄走真实通道，也不能让应用启动失败。
 */
class WechatPayGatewayTest {

    private static AppProps fullProps(Path pem) {
        AppProps p = new AppProps();
        p.setWechatMchId("1900000001");
        p.setWechatAppId("wxd678efh567hg6787");
        p.setWechatSerialNo("5157F09EFDC096DE15EBE81A47057A72");
        p.setWechatApiV3Key("0123456789abcdef0123456789abcdef");
        p.setWechatNotifyUrl("https://example.com/api/v1/pay/wechat/notify");
        p.setWechatPrivateKeyPath(pem.toString());
        return p;
    }

    @Test
    void blankConfigIsNotConfiguredAndListsMissingKeys() {
        WechatPayGateway gateway = new WechatPayGateway(new AppProps());

        assertThat(gateway.isConfigured()).isFalse();
        assertThat(gateway.missingConfigHint())
                .contains("APP_WECHAT_MCH_ID")
                .contains("APP_WECHAT_PRIVATE_KEY_PATH");
    }

    @Test
    void missingPrivateKeyFileIsNotConfigured(@TempDir Path dir) {
        AppProps props = fullProps(dir.resolve("not-exists.pem"));

        assertThat(new WechatPayGateway(props).isConfigured()).isFalse();
    }

    @Test
    void completeCredentialsAreConfigured(@TempDir Path dir) throws Exception {
        Path pem = dir.resolve("apiclient_key.pem");
        Files.writeString(pem, "-----BEGIN PRIVATE KEY-----\nMIIB\n-----END PRIVATE KEY-----\n");

        assertThat(new WechatPayGateway(fullProps(pem)).isConfigured()).isTrue();
    }

    @Test
    void amountRangeRejectsZeroAndTooLarge() {
        assertThat(WechatPayGateway.amountInRange(1)).isTrue();
        assertThat(WechatPayGateway.amountInRange(1_000_000)).isTrue();
        assertThat(WechatPayGateway.amountInRange(0)).isFalse();
        assertThat(WechatPayGateway.amountInRange(1_000_001)).isFalse();
    }

    @Test
    void defaultModeIsNative() {
        assertThat(new WechatPayGateway(new AppProps()).mode()).isEqualTo("native");
    }
}
