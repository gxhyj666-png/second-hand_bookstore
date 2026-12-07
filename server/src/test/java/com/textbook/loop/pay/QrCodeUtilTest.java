package com.textbook.loop.pay;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 服务费二维码：微信 Native 返回的 code_url 要能直接渲染成前端可用的 PNG。
 */
class QrCodeUtilTest {

    @Test
    void rendersPngWithSignature() {
        byte[] png = QrCodeUtil.png("weixin://wxpay/bizpayurl?pr=abc123", 240);

        assertThat(png).hasSizeGreaterThan(200);
        // PNG 魔数 89 50 4E 47
        assertThat(png[0] & 0xFF).isEqualTo(0x89);
        assertThat(png[1]).isEqualTo((byte) 'P');
        assertThat(png[2]).isEqualTo((byte) 'N');
        assertThat(png[3]).isEqualTo((byte) 'G');
    }

    @Test
    void base64IsDecodableToPng() {
        String b64 = QrCodeUtil.pngBase64("weixin://wxpay/bizpayurl?pr=abc123", 200);

        assertThat(b64).isNotBlank();
        assertThat(Base64.getDecoder().decode(b64)).isNotEmpty();
    }
}
