package com.textbook.loop.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v1.4 私信防跳单三级风控（规则占位版）：
 * 1) 手机号（含空格/横线分隔）脱敏为 138****5678；
 * 2) 微信/vx/wx/wechat/QQ/扣扣/抖音/dy/电话/手机号/加微 后的账号 ID 替换为 [联系方式已屏蔽]；
 * 3) 命中联系方式 → HIGH；命中规避话术但无直接账号 → MID；其余 LOW。
 */
@Service
public class TradeRiskService {

    public static final String LEVEL_LOW = "LOW";
    public static final String LEVEL_MID = "MID";
    public static final String LEVEL_HIGH = "HIGH";

    public static final String TYPE_PHONE = "PHONE";
    public static final String TYPE_WECHAT = "WECHAT";
    public static final String TYPE_QQ = "QQ";
    public static final String TYPE_DOUYIN = "DOUYIN";
    public static final String TYPE_CONTACT = "CONTACT";

    /** 手机号：11 位，可带空格/横线分隔，前后不能紧贴数字 */
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d(?:[\\s-]?\\d){8}(?!\\d)");

    /** 关键词 + 账号 ID（字母数字下划线横线，4-24 位） */
    private static final Pattern WECHAT_ID = Pattern.compile(
            "(?i)(微信|vx|wx|wechat|加微|v信)\\s*[号]?\\s*[:：]?\\s*([A-Za-z0-9_-]{4,24})");
    private static final Pattern QQ_ID = Pattern.compile(
            "(?i)(QQ|扣扣)\\s*[号]?\\s*[:：]?\\s*([0-9]{4,12})");
    private static final Pattern DOUYIN_ID = Pattern.compile(
            "(?i)(抖音|dy)\\s*[号]?\\s*[:：]?\\s*([A-Za-z0-9_.-]{4,24})");
    private static final Pattern PHONE_KW_ID = Pattern.compile(
            "(电话|手机号|手机|致电|打给我)\\s*[:：]?\\s*([A-Za-z0-9_-]{4,24})");

    /** 规避话术（无直接账号时判 MID） */
    private static final List<String> AVOID_WORDS = List.of(
            "加微", "加v", "加V", "线下", "转账", "脱离平台", "别走平台", "先付定金", "直接给钱", "私下");

    public static class RiskResult {
        public String content;
        public String riskLevel;
        public String riskType;
        public String reason;

        public boolean risky() {
            return !LEVEL_LOW.equals(riskLevel);
        }
    }

    /**
     * 对 TEXT 消息做脱敏与风险识别；返回脱敏后的内容与风险等级/类型。
     */
    public RiskResult analyze(String raw) {
        RiskResult r = new RiskResult();
        String text = raw == null ? "" : raw;
        r.riskLevel = LEVEL_LOW;
        r.riskType = "";

        List<String> hits = new ArrayList<>();

        // 1) 手机号脱敏
        Matcher pm = PHONE.matcher(text);
        StringBuffer pb = new StringBuffer();
        boolean phoneHit = false;
        while (pm.find()) {
            phoneHit = true;
            String digits = pm.group().replaceAll("[\\s-]", "");
            String masked = digits.substring(0, 3) + "****" + digits.substring(7);
            pm.appendReplacement(pb, Matcher.quoteReplacement(masked));
        }
        pm.appendTail(pb);
        text = pb.toString();
        if (phoneHit) {
            hits.add(TYPE_PHONE);
        }

        // 2) 联系方式账号脱敏：保留关键词，账号替换为掩码
        String[][] specs = {
                {"WECHAT", String.valueOf(WECHAT_ID)},
                {"QQ", String.valueOf(QQ_ID)},
                {"DOUYIN", String.valueOf(DOUYIN_ID)},
                {"CONTACT", String.valueOf(PHONE_KW_ID)},
        };
        Pattern[] patterns = {WECHAT_ID, QQ_ID, DOUYIN_ID, PHONE_KW_ID};
        for (int i = 0; i < patterns.length; i++) {
            Matcher m = patterns[i].matcher(text);
            StringBuffer sb = new StringBuffer();
            boolean found = false;
            while (m.find()) {
                found = true;
                String kw = m.group(1);
                m.appendReplacement(sb, Matcher.quoteReplacement(kw + " [联系方式已屏蔽]"));
            }
            m.appendTail(sb);
            text = sb.toString();
            if (found) {
                hits.add(specs[i][0]);
            }
        }

        r.content = text;

        if (!hits.isEmpty()) {
            r.riskLevel = LEVEL_HIGH;
            r.riskType = hits.get(0);
            r.reason = "命中联系方式（" + String.join(",", hits) + "）";
            return r;
        }

        String lower = raw == null ? "" : raw.toLowerCase();
        List<String> avoid = new ArrayList<>();
        for (String w : AVOID_WORDS) {
            if (lower.contains(w.toLowerCase())) {
                avoid.add(w);
            }
        }
        if (!avoid.isEmpty()) {
            r.riskLevel = LEVEL_MID;
            r.riskType = TYPE_CONTACT;
            r.reason = "命中规避话术：" + String.join(",", avoid);
            return r;
        }
        return r;
    }
}
