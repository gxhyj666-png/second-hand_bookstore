package com.textbook.loop.common;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 富文本 HTML 白名单清洗：允许常用排版标签、超链接、图片，剔除脚本/事件/危险协议。
 * 学校介绍等内容存库前与返回前都走这里，保证首页 v-html 渲染安全。
 */
public final class RichTextSanitizer {

    private RichTextSanitizer() {
    }

    private static final Set<String> ALLOWED = Set.of(
            "p", "br", "div", "b", "strong", "i", "em", "u", "s", "h1", "h2", "h3", "h4",
            "ul", "ol", "li", "a", "img", "blockquote", "span", "pre", "code", "hr");
    private static final Set<String> VOID = Set.of("br", "img", "hr");

    private static final Pattern DANGEROUS_BLOCK = Pattern.compile(
            "(?is)<\\s*(script|style|iframe|object|embed|form|input|textarea|select|button|noscript)[^>]*>.*?<\\s*/\\s*\\1\\s*>");
    private static final Pattern DANGEROUS_TAG = Pattern.compile(
            "(?is)<\\s*/?\\s*(script|style|iframe|object|embed|form|input|textarea|select|button|noscript)[^>]*>");
    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern TAG = Pattern.compile("<\\s*(/?)\\s*([a-zA-Z][a-zA-Z0-9]*)((?:\\s+[^<>]*?)?)\\s*/?>");
    private static final Pattern ATTR = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))");

    public static String sanitize(String html) {
        if (html == null) {
            return "";
        }
        String s = DANGEROUS_BLOCK.matcher(html).replaceAll("");
        s = DANGEROUS_TAG.matcher(s).replaceAll("");
        s = COMMENT.matcher(s).replaceAll("");
        Matcher m = TAG.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            boolean closing = !m.group(1).isEmpty();
            String tag = m.group(2).toLowerCase(Locale.ROOT);
            String attrs = m.group(3) == null ? "" : m.group(3);
            if (!ALLOWED.contains(tag)) {
                m.appendReplacement(sb, "");
                continue;
            }
            if (closing) {
                m.appendReplacement(sb, VOID.contains(tag) ? "" : Matcher.quoteReplacement("</" + tag + ">"));
                continue;
            }
            StringBuilder out = new StringBuilder("<").append(tag);
            StringBuilder cleaned = new StringBuilder();
            Matcher am = ATTR.matcher(attrs);
            while (am.find()) {
                String name = am.group(1).toLowerCase(Locale.ROOT);
                String val = am.group(3) != null ? am.group(3)
                        : (am.group(4) != null ? am.group(4) : am.group(5));
                val = val == null ? "" : val.trim();
                if ("a".equals(tag) && "href".equals(name) && safeUrl(val, false)) {
                    cleaned.append(" href=\"").append(escAttr(val)).append("\"");
                } else if ("a".equals(tag) && "title".equals(name)) {
                    cleaned.append(" title=\"").append(escAttr(val)).append("\"");
                } else if ("a".equals(tag) && "target".equals(name) && "_blank".equals(val)) {
                    cleaned.append(" target=\"_blank\"");
                } else if ("img".equals(tag) && "src".equals(name) && safeUrl(val, true)) {
                    cleaned.append(" src=\"").append(escAttr(val)).append("\"");
                } else if ("img".equals(tag) && ("alt".equals(name) || "title".equals(name))) {
                    cleaned.append(" ").append(name).append("=\"").append(escAttr(val)).append("\"");
                } else if ("img".equals(tag) && ("width".equals(name) || "height".equals(name))
                        && val.matches("\\d{1,4}")) {
                    cleaned.append(" ").append(name).append("=\"").append(val).append("\"");
                }
            }
            if ("a".equals(tag) && cleaned.indexOf(" href=") >= 0 && cleaned.indexOf(" target=") < 0) {
                cleaned.append(" target=\"_blank\" rel=\"noopener noreferrer\"");
            }
            out.append(cleaned).append(">");
            m.appendReplacement(sb, Matcher.quoteReplacement(out.toString()));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 学校标签规范化：按中英文逗号拆分、去空白去重，再以逗号连接，最多 255 字符。 */
    public static String normalizeTags(String raw) {
        if (raw == null) {
            return "";
        }
        java.util.LinkedHashSet<String> tags = new java.util.LinkedHashSet<>();
        for (String part : raw.split("[,，、;；]")) {
            String t = part.trim().replaceAll("\\s+", " ");
            if (!t.isEmpty() && t.length() <= 24) {
                tags.add(t);
            }
        }
        String joined = String.join(",", tags);
        return joined.length() <= 255 ? joined : joined.substring(0, 255);
    }

    private static boolean safeUrl(String url, boolean image) {
        if (url == null) {
            return false;
        }
        String u = url.trim().toLowerCase(Locale.ROOT);
        if (u.startsWith("javascript:") || u.startsWith("vbscript:") || u.startsWith("data:")) {
            return false;
        }
        if (u.startsWith("http://") || u.startsWith("https://")) {
            return true;
        }
        if (u.startsWith("/")) {
            return true;
        }
        return !image && (u.startsWith("mailto:") || u.startsWith("#"));
    }

    private static String escAttr(String v) {
        return v.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
