package com.textbook.loop.service;

import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.isbn.IsbnMetaProvider;
import com.textbook.loop.mapper.SysTextbookMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ISBN 查询的边界：校验位、10 位旧号换算、上游「模糊匹配回另一本书」的拦截。
 *
 * <p>背景：云市场接口对不存在的号不报错，而是返回同一本 {@code 9781234567897}《Share That Knowledge!》，
 * 用户输两个不同的号会看到同一本书（2026-12-01 线上反馈）。这里用假 provider 复现并钉住行为。</p>
 */
class IsbnServiceTest {

    private final SysTextbookMapper mapper = mock(SysTextbookMapper.class);
    private final IsbnMetaProvider provider = mock(IsbnMetaProvider.class);
    private final IsbnService service = new IsbnService(mapper, provider);

    private static SysTextbook book(String isbn13, String title) {
        SysTextbook b = new SysTextbook();
        b.setId(9L);
        b.setIsbn13(isbn13);
        b.setTitle(title);
        b.setAuthor("作者");
        b.setPublisher("出版社");
        b.setEdition("第 1 版");
        return b;
    }

    @Test
    void validIsbn13HitsLocalLibrary() {
        when(mapper.selectOne(any())).thenReturn(book("9787111213826", "Java编程思想（第4版）"));
        Map<String, Object> r = service.lookup("978-7-111-21382-6");
        assertTrue((Boolean) r.get("found"));
        assertEquals("local", r.get("source"));
        assertEquals("Java编程思想（第4版）", r.get("title"));
    }

    @Test
    void invalidCheckDigitIsRejectedBeforeCallingProvider() {
        Map<String, Object> r = service.lookup("9787111213827");
        assertFalse((Boolean) r.get("found"));
        assertEquals("invalid", r.get("source"));
        assertTrue(((String) r.get("message")).contains("校验位"));
        verify(provider, never()).lookup(any());
    }

    @Test
    void isbn10IsConvertedTo13BeforeLookup() {
        when(mapper.selectOne(any())).thenReturn(book("9787111213826", "Java编程思想（第4版）"));
        Map<String, Object> r = service.lookup("7111213823");
        assertTrue((Boolean) r.get("found"));
        assertEquals("9787111213826", r.get("isbn"));
        assertEquals("7111213823", r.get("isbn10"));
        assertEquals("local", r.get("source"));
    }

    @Test
    void isbn10EndingWithXIsSupported() {
        // 043942089X 是合法的 ISBN-10（末位 X = 10），换算后为 9780439420891
        assertTrue(IsbnService.isValidIsbn10("043942089X"));
        assertEquals("9780439420891", IsbnService.isbn10To13("043942089X"));
    }

    @Test
    void invalidIsbn10IsRejected() {
        // 用户实际输入的 1234567890 校验位不合法（正确末位应是 X）
        assertFalse(IsbnService.isValidIsbn10("1234567890"));
        Map<String, Object> r = service.lookup("1234567890");
        assertFalse((Boolean) r.get("found"));
        assertEquals("invalid", r.get("source"));
        verify(provider, never()).lookup(any());
    }

    @Test
    void wrongLengthIsRejected() {
        Map<String, Object> r = service.lookup("12345");
        assertFalse((Boolean) r.get("found"));
        assertEquals("invalid", r.get("source"));
        verify(provider, never()).lookup(any());
    }

    @Test
    void providerReturningAnotherBookIsTreatedAsNotFound() {
        // 用户输入 1234567890 / 1234567899 这类不存在的号时，云市场会做模糊匹配、回落成
        // 9781234567897《Share That Knowledge!》；这里用「请求 A、上游返回 B」复现同一现象。
        IsbnMetaProvider.BookMeta other = new IsbnMetaProvider.BookMeta(true, "9781234567897",
                "Share That Knowledge!", "Nadja Sicarov", "Abiogenesis Press", "2005", "", "25.00",
                "", "", "aliyun-market", "已从图书库匹配");
        when(provider.lookup("9780306406157")).thenReturn(other);
        Map<String, Object> r = service.lookup("9780306406157");
        assertFalse((Boolean) r.get("found"));
        assertTrue(((String) r.get("message")).contains("另一本书"));
        assertTrue(((String) r.get("message")).contains("9781234567897"));
    }

    @Test
    void providerResultWithSameIsbnIsAccepted() {
        IsbnMetaProvider.BookMeta meta = new IsbnMetaProvider.BookMeta(true, "9780306406157",
                "Error-correction Coding for Digital Communications", "作者", "出版社", "2001", "", "88.00",
                "", "", "aliyun-market", "已从图书库匹配");
        when(provider.lookup("9780306406157")).thenReturn(meta);
        Map<String, Object> r = service.lookup("9780306406157");
        assertTrue((Boolean) r.get("found"));
        assertEquals("aliyun-market", r.get("source"));
        assertEquals("Error-correction Coding for Digital Communications", r.get("title"));
    }

    @Test
    void importFromIsbnReturnsExistingRowWithoutInsert() {
        when(mapper.selectOne(any())).thenReturn(book("9787111213826", "Java编程思想（第4版）"));
        Map<String, Object> r = service.importFromIsbn("9787111213826");
        assertEquals(9L, r.get("textbookId"));
        assertEquals(false, r.get("created"));
        verify(mapper, never()).insert(any());
    }

    @Test
    void importFromIsbnWritesNewTextbookFromProvider() {
        IsbnMetaProvider.BookMeta meta = new IsbnMetaProvider.BookMeta(true, "9780306406157",
                "Error-correction Coding for Digital Communications", "作者", "出版社", "2001-05", "第 2 版",
                "￥88.00", "https://img.example.com/c.jpg", "", "aliyun-market", "已从图书库匹配");
        when(provider.lookup("9780306406157")).thenReturn(meta);
        when(mapper.insert(any(SysTextbook.class))).thenReturn(1);

        Map<String, Object> r = service.importFromIsbn("9780306406157");
        assertEquals(true, r.get("created"));

        ArgumentCaptor<SysTextbook> captor = ArgumentCaptor.forClass(SysTextbook.class);
        verify(mapper).insert(captor.capture());
        SysTextbook saved = captor.getValue();
        assertEquals("9780306406157", saved.getIsbn13());
        assertEquals("Error-correction Coding for Digital Communications", saved.getTitle());
        assertEquals("ENABLED", saved.getStatus());
        // 不依赖 DDL 的中文 DEFAULT（线上曾写成乱码），入库时显式给分类
        assertEquals("通识", saved.getCategory());
        assertEquals("第 2 版", saved.getEdition());
        assertEquals(2001, saved.getPublishYear());
        assertEquals(0, new java.math.BigDecimal("88.00").compareTo(saved.getPrice()));
    }

    @Test
    void importFromIsbnRejectsBookTheLibraryDoesNotKnow() {
        when(provider.lookup(any())).thenReturn(IsbnMetaProvider.BookMeta.notFound("9780306406157",
                "aliyun-market", "图书库没有收录这本书"));
        BizException e = assertThrows(BizException.class, () -> service.importFromIsbn("9780306406157"));
        assertTrue(e.getMessage().contains("图书库没有收录"));
        verify(mapper, never()).insert(any());
    }

    @Test
    void importFromIsbnRejectsInvalidNumberBeforeTouchingDb() {
        BizException e = assertThrows(BizException.class, () -> service.importFromIsbn("1234567890"));
        assertTrue(e.getMessage().contains("校验位"));
        verify(mapper, never()).insert(any());
        verify(provider, never()).lookup(any());
    }
}
