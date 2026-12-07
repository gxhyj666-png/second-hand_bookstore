package com.textbook.loop.pay;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

/**
 * 二维码工具：把微信 Native 的 code_url 渲染成 PNG，前端用 data URI 直接展示，
 * 避免为了显示二维码再引一套前端依赖或依赖公网二维码服务。
 */
public final class QrCodeUtil {

    private QrCodeUtil() {
    }

    public static byte[] png(String content, int size) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("生成二维码失败", e);
        }
    }

    public static String pngBase64(String content, int size) {
        return Base64.getEncoder().encodeToString(png(content, size));
    }
}
