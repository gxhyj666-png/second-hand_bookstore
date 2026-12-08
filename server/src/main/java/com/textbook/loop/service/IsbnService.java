package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.isbn.IsbnMetaProvider;
import com.textbook.loop.mapper.SysTextbookMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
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
 *
 * <p>识别到「库外新书」时，发布页还要能直接发出去——{@link #importFromIsbn} 把这本按 ISBN
 * 幂等落成 {@code sys_textbook} 条目，避免「查到了但发不了」。</p>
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
        return lookup(isbn, false);
    }

    /**
     * @param preferRemote 手动点「查询」时传 true：先问第三方图书库，没收录再回落本地教材库。
     *                     这样用户能确认「第三方到底有没有这本书」，也避免本地错录直接顶掉真实信息；
     *                     扫码走 false（本地命中最快，弱网也能用）。
     */
    public Map<String, Object> lookup(String isbn, boolean preferRemote) {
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

        // 1) 本地教材库优先（手动查询时跳过，直接问第三方）
        if (!preferRemote) {
            SysTextbook book = findLocal(isbn13);
            if (book != null) {
                return fillLocal(map, book);
            }
        }

        // 2) 第三方图书库
        IsbnMetaProvider.BookMeta meta = metaProvider.lookup(isbn13);
        if (!meta.found()) {
            SysTextbook local = preferRemote ? findLocal(isbn13) : null;
            if (local != null) {
                fillLocal(map, local);
                map.put("message", "第三方图书库未收录该 ISBN，已使用本地教材库的记录；书名或定价不对可以直接在下面修改");
                return map;
            }
            map.put("found", false);
            map.put("source", meta.source());
            map.put("message", meta.message());
            return map;
        }
        String returned = normalizeIsbn(meta.isbn());
        if (!returned.isEmpty() && !returned.equals(isbn13)) {
            log.info("ISBN {} 上游返回的是另一本书 {}《{}》，按未收录处理", isbn13, returned, meta.title());
            SysTextbook local = preferRemote ? findLocal(isbn13) : null;
            if (local != null) {
                fillLocal(map, local);
                map.put("message", "第三方图书库返回的是另一本书，已使用本地教材库的记录；请核对书名与定价");
                return map;
            }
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
        map.put("message", "数据来自第三方图书库，识别结果可以在下面手动修正");
        return map;
    }

    private SysTextbook findLocal(String isbn13) {
        return textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                .eq(SysTextbook::getIsbn13, isbn13).last("limit 1"));
    }

    private static Map<String, Object> fillLocal(Map<String, Object> map, SysTextbook book) {
        map.put("found", true);
        map.put("source", "local");
        map.put("textbookId", book.getId());
        map.put("title", book.getTitle());
        map.put("author", book.getAuthor());
        map.put("publisher", book.getPublisher());
        map.put("edition", book.getEdition());
        map.put("price", book.getPrice());
        map.put("category", book.getCategory());
        if (map.get("message") == null) {
            map.put("message", "已命中本地教材库；书名或定价不对可以直接在下面修改");
        }
        return map;
    }

    /**
     * 用户手写/修正书籍信息后落库：第三方图书库没收录、或识别结果与手上的书不符时用。
     * ISBN 有就按 ISBN 幂等（已存在直接返回），没有 ISBN 时用 {@code M} 开头的占位号入库，
     * 保证 {@code uk_isbn13} 不冲突、发布链路仍能拿到 textbookId；后台可再校正。
     */
    public Map<String, Object> manualBook(String isbn, String title, String author, String publisher, BigDecimal price) {
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            throw BizException.badRequest("请填写书名");
        }
        if (cleanTitle.length() > 128) {
            throw BizException.badRequest("书名不能超过 128 个字");
        }
        String isbn13 = normalizeIsbn(isbn);
        if (!isbn13.isEmpty() && !isValidIsbn13(isbn13)) {
            throw BizException.badRequest("ISBN-13 校验位不正确，请核对书背条形码下方的 13 位数字");
        }
        if (!isbn13.isEmpty()) {
            SysTextbook exist = findLocal(isbn13);
            if (exist != null) {
                return imported(exist.getId(), exist.getTitle(), false);
            }
        }
        SysTextbook book = new SysTextbook();
        book.setIsbn13(isbn13.isEmpty()
                ? "M" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT)
                : isbn13);
        book.setIsbn10("");
        book.setTitle(cleanTitle);
        book.setAuthor(blankToNull(author));
        book.setPublisher(blankToNull(publisher));
        book.setPrice(price == null ? BigDecimal.ZERO : price);
        book.setCategory("通识");
        book.setStatus("ENABLED");
        try {
            textbookMapper.insert(book);
        } catch (DuplicateKeyException e) {
            SysTextbook again = isbn13.isEmpty() ? null : findLocal(isbn13);
            if (again == null) {
                throw e;
            }
            return imported(again.getId(), again.getTitle(), false);
        }
        log.info("用户手填书籍已入库 id={}《{}》isbn={}", book.getId(), book.getTitle(), book.getIsbn13());
        return imported(book.getId(), book.getTitle(), true);
    }

    /**
     * 把 ISBN 对应的书落成教材库条目（幂等），供发布页「识别到库外新书」时直接发布。
     *
     * <p>背景：{@link #lookup} 命中第三方图书库时只有书名/作者等元数据，没有 {@code textbookId}；
     * 而发布接口要求教材库里必须存在这本书。以前用户识别到一本没录入过的书就发不出去，
     * 只能等管理员录入。这里补上「按 ISBN 入库」这一步：已存在直接返回（不重复插），
     * 不存在则写入 {@code sys_textbook}（{@code status=ENABLED}，后台可再编辑校正）。</p>
     */
    public Map<String, Object> importFromIsbn(String isbn) {
        Map<String, Object> res = lookup(isbn);
        if (!Boolean.TRUE.equals(res.get("found"))) {
            Object msg = res.get("message");
            throw BizException.badRequest(msg == null ? "这本书暂未收录，请手动填写书名与价格" : String.valueOf(msg));
        }
        if (res.get("textbookId") != null) {
            return imported(((Number) res.get("textbookId")).longValue(),
                    text(res.get("title")), false);
        }
        String isbn13 = text(res.get("isbn"));
        SysTextbook book = new SysTextbook();
        book.setIsbn13(isbn13);
        book.setIsbn10(blankToNull(text(res.get("isbn10"))));
        book.setTitle(text(res.get("title")));
        book.setAuthor(blankToNull(text(res.get("author"))));
        book.setPublisher(blankToNull(text(res.get("publisher"))));
        book.setEdition(blankToNull(text(res.get("edition"))));
        book.setPrice(toDecimal(res.get("price")));
        book.setCoverUrl(blankToNull(text(res.get("coverUrl"))));
        book.setPublishYear(yearOf(text(res.get("pubDate"))));
        // 分类第三方不给，显式写「通识」：不依赖 DDL 里的中文 DEFAULT——线上 MySQL 建库时
        // 那个默认值曾被非 utf8mb4 客户端写成了乱码（`å…¬å…±è¯¾`），显式写入才稳。
        book.setCategory("通识");
        book.setStatus("ENABLED");
        try {
            textbookMapper.insert(book);
        } catch (DuplicateKeyException e) {
            // 并发下 uk_isbn13 撞车：回查已存在的那条，按成功返回
            SysTextbook again = textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                    .eq(SysTextbook::getIsbn13, isbn13).last("limit 1"));
            if (again == null) {
                throw e;
            }
            return imported(again.getId(), again.getTitle(), false);
        }
        log.info("ISBN {} 已按第三方图书库落成教材库条目 id={}《{}》", isbn13, book.getId(), book.getTitle());
        return imported(book.getId(), book.getTitle(), true);
    }

    private static Map<String, Object> imported(Long textbookId, String title, boolean created) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("found", true);
        map.put("textbookId", textbookId);
        map.put("title", title);
        map.put("created", created);
        map.put("message", created ? "已加入教材库，可直接发布" : "教材库已有这本书，可直接发布");
        return map;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 第三方价格可能是 "49.80" / "￥49.80" / 数字，取不到就留空。 */
    private static BigDecimal toDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue());
        }
        String digits = String.valueOf(value).replaceAll("[^0-9.]", "");
        if (digits.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 出版日期 "2018-01" / "2018年1月" / "2018" → 2018。 */
    private static Integer yearOf(String pubDate) {
        if (pubDate == null || pubDate.length() < 4) {
            return null;
        }
        String head = pubDate.substring(0, 4);
        if (!head.chars().allMatch(Character::isDigit)) {
            return null;
        }
        return Integer.valueOf(head);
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
