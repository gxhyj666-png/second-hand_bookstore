package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.isbn.IsbnMetaProvider;
import com.textbook.loop.mapper.SysTextbookMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * ISBN 获取书籍信息（发布页扫码/手输后自动带出书名等）。
 *
 * <p>两段式：先查本地教材库（ISBN-13 精确匹配，命中即返回，最快且离线可用）；
 * 未命中再走 {@link IsbnMetaProvider}（mock 或阿里云云市场「ISBN 标准书号查询」）。
 * 都拿不到时返回 {@code found=false}，前端引导手填。</p>
 *
 * <p><b>为什么要自己校验 ISBN</b>：云市场接口对「不存在的号」并不报错，而是做模糊匹配——
 * 实测 {@code 1234567890}、{@code 1234567899} 都返回同一本 {@code 9781234567897}《Share That Knowledge!》，
 * 用户看到的就是「两个号识别出同一本书」。所以这里先按 ISBN-10/13 的校验位规则卡一遍，
 * 10 位旧号统一换算成 13 位；第三方返回的 ISBN 与请求不一致时按「未收录」处理，
 * 绝不把别的书塞进发布表单。</p>
 */
@Service
public class IsbnService {

    private static final Logger log = LoggerFactory.getLogger(IsbnService.class);

    private final SysTextbookMapper textbookMapper;
    private final IsbnMetaProvider metaProvider;

    public IsbnService(SysTextbookMapper textbookMapper, IsbnMetaProvider metaProvider) {
        this.textbookMapper = textbookMapper;
        this.metaProvider = metaProvider;
    }

    public Map<String, Object> lookup(String isbn) {
        String raw = isbn == null ? "" : isbn.replaceAll("[^0-9Xx]", "").toUpperCase(Locale.ROOT);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("isbn", raw);

        String isbn13;
        if (raw.length() == 13) {
            if (!isValidIsbn13(raw)) {
                return invalid(map, "ISBN-13 校验位不正确，请核对书背条形码下方的 13 位数字");
            }
            isbn13 = raw;
        } else if (raw.length() == 10) {
            if (!isValidIsbn10(raw)) {
                return invalid(map, "ISBN-10 校验位不正确，请核对书背条形码下方的 10 位数字（末位可能是 X）");
            }
            isbn13 = isbn10To13(raw);
            map.put("isbn10", raw);
            map.put("isbn", isbn13);
        } else {
            return invalid(map, "ISBN 应为 10 位或 13 位（书背条形码下方的数字）");
        }

        // 1) 本地教材库优先
        SysTextbook book = textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                .eq(SysTextbook::getIsbn13, isbn13).last("limit 1"));
        if (book != null) {
            map.put("found", true);
            map.put("source", "local");
            map.put("textbookId", book.getId());
            map.put("title", book.getTitle());
            map.put("author", book.getAuthor());
            map.put("publisher", book.getPublisher());
            map.put("edition", book.getEdition());
            map.put("price", book.getPrice());
            map.put("category", book.getCategory());
            return map;
        }

        // 2) 第三方图书库兜底
        IsbnMetaProvider.BookMeta meta = metaProvider.lookup(isbn13);
        if (!meta.found()) {
            map.put("found", false);
            map.put("source", meta.source());
            map.put("message", meta.message());
            return map;
        }
        String returned = normalizeIsbn(meta.isbn());
        if (!returned.isEmpty() && !returned.equals(isbn13)) {
            log.info("ISBN {} 上游返回的是另一本书 {}《{}》，按未收录处理", isbn13, returned, meta.title());
            map.put("found", false);
            map.put("source", meta.source());
            map.put("message", "图书库没有收录 ISBN " + isbn13 + "（上游给的是另一本书 ISBN " + returned
                    + "），请手动填写书名与价格");
            return map;
        }
        log.info("ISBN {} 由 {} 命中：{}", isbn13, metaProvider.name(), meta.title());
        map.put("found", true);
        map.put("source", meta.source());
        map.put("title", meta.title());
        map.put("author", meta.author());
        map.put("publisher", meta.publisher());
        map.put("pubDate", meta.pubDate());
        map.put("edition", meta.edition());
        map.put("price", meta.price());
        map.put("coverUrl", meta.coverUrl());
        map.put("gist", meta.gist());
        map.put("message", "本地教材库未收录，数据来自第三方图书库，发布时会以你填写的为准");
        return map;
    }

    private static Map<String, Object> invalid(Map<String, Object> map, String message) {
        map.put("found", false);
        map.put("source", "invalid");
        map.put("message", message);
        return map;
    }

    /** 用于与上游返回值比对：去掉非数字，ISBN-10 统一换算成 ISBN-13。 */
    static String normalizeIsbn(String isbn) {
        String clean = isbn == null ? "" : isbn.replaceAll("[^0-9Xx]", "").toUpperCase(Locale.ROOT);
        if (clean.length() == 10 && isValidIsbn10(clean)) {
            return isbn10To13(clean);
        }
        return clean;
    }

    /** EAN-13 校验位：奇数位 ×1、偶数位 ×3 求和，校验位 = (10 - sum % 10) % 10。 */
    static boolean isValidIsbn13(String isbn) {
        if (isbn == null || isbn.length() != 13) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = isbn.charAt(i) - '0';
            if (digit < 0 || digit > 9) {
                return false;
            }
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        int check = (10 - sum % 10) % 10;
        return check == (isbn.charAt(12) - '0');
    }

    /** ISBN-10 校验位：Σ(11-i)×dᵢ ≡ 0 (mod 11)，末位可写 X 表示 10。 */
    static boolean isValidIsbn10(String isbn) {
        if (isbn == null || isbn.length() != 10) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 10; i++) {
            char c = isbn.charAt(i);
            int digit;
            if (c >= '0' && c <= '9') {
                digit = c - '0';
            } else if ((c == 'X') && i == 9) {
                digit = 10;
            } else {
                return false;
            }
            sum += (10 - i) * digit;
        }
        return sum % 11 == 0;
    }

    /** ISBN-10 → ISBN-13：前加 978，重新计算 EAN-13 校验位。 */
    static String isbn10To13(String isbn) {
        String core = "978" + isbn.substring(0, 9);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = core.charAt(i) - '0';
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        int check = (10 - sum % 10) % 10;
        return core + check;
    }
}
