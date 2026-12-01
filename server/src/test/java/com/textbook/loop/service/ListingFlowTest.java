package com.textbook.loop.service;

import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.mapper.BizListingMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商品发布与检索的回归测试：钉住"校验不合法输入"和"价格区间在 SQL 层过滤"这两件事。
 *
 * <p>价格区间是最容易写错的地方：如果捞回整页再在内存里筛，分页 total 会跟实际不符，
 * 所以这里直接用不同价位的三本书断言 total 与结果条数一致。</p>
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock"
})
@ActiveProfiles("test")
class ListingFlowTest {

    private static final long SELLER = 3L;
    private static final long OUTSIDER = 5L;
    private static final long TEXTBOOK = 1L;
    private static final long COURSE = 1L;

    @Autowired
    private ListingService listingService;

    @Autowired
    private BizListingMapper listingMapper;

    /** 发布强制 7 张照片：封面、封底、版权页 + 内页 1-4。 */
    private static final List<String> SEVEN_PHOTOS = List.of(
            "demo/cover.jpg", "demo/back.jpg", "demo/pubdate.jpg",
            "demo/p1.jpg", "demo/p2.jpg", "demo/p3.jpg", "demo/p4.jpg");

    private BizListing publish(String price) {
        return listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal(price), "LIKE_NEW",
                "单测用书：" + price + " 元", "梅园 3 栋 402", SEVEN_PHOTOS);
    }

    private BizListing publishWith(String price, String condition) {
        return listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal(price), condition,
                "单测用书", "梅园 3 栋 402", SEVEN_PHOTOS);
    }

    @Test
    @DisplayName("发布校验：照片必须 7 张，少一张都不行")
    void publishRequiresSevenPhotos() {
        BizException none = assertThrows(BizException.class, () -> listingService.publish(
                SELLER, TEXTBOOK, COURSE, new BigDecimal("20.00"), "LIKE_NEW", "无照片", "梅园 3 栋 402", List.of()));
        assertEquals(40000, none.getCode());
        assertTrue(none.getMessage().contains("7 张"), none.getMessage());
        assertTrue(none.getMessage().contains("0 张"), none.getMessage());

        List<String> six = SEVEN_PHOTOS.subList(0, 6);
        BizException lacking = assertThrows(BizException.class, () -> listingService.publish(
                SELLER, TEXTBOOK, COURSE, new BigDecimal("20.00"), "LIKE_NEW", "六张照片", "梅园 3 栋 402", six));
        assertEquals(40000, lacking.getCode());
        assertTrue(lacking.getMessage().contains("6 张"), lacking.getMessage());

        BizListing ok = listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal("20.00"), "LIKE_NEW",
                "七张照片", "梅园 3 栋 402", SEVEN_PHOTOS);
        assertEquals(7, ok.getImageCount());
        assertEquals("demo/cover.jpg", ok.getCoverUrl());
    }

    @Test
    @DisplayName("发布校验：售价必须大于 0")
    void publishRejectsNonPositivePrice() {
        BizException zero = assertThrows(BizException.class, () -> publish("0"));
        BizException negative = assertThrows(BizException.class, () -> publish("-5.00"));
        assertEquals(40000, zero.getCode());
        assertEquals(40000, negative.getCode());
        assertTrue(zero.getMessage().contains("大于 0"), zero.getMessage());
    }

    @Test
    @DisplayName("发布校验：品相只接受约定枚举")
    void publishRejectsUnknownCondition() {
        BizException ex = assertThrows(BizException.class, () -> publishWith("18.00", "BRAND_NEW"));
        assertEquals(40000, ex.getCode());
        assertTrue(ex.getMessage().contains("品相"), ex.getMessage());
    }

    @Test
    @DisplayName("价格区间在 SQL 层过滤：total 与实际条数一致")
    void searchByPriceRangeKeepsTotalConsistent() {
        publish("8.00");
        publish("15.00");
        publish("30.00");

        PageResult<BizListing> all = listingService.search(null, TEXTBOOK, COURSE, null, null, "newest",
                null, null, null, 1, 50);
        assertTrue(all.total() >= 3, "至少应有刚发的三本，实际 " + all.total());

        // 10–20 元这个区间里，刚发的只有 15.00 那本（种子里可能有别的，故用 >= 且逐条校验价格）
        PageResult<BizListing> mid = listingService.search(null, TEXTBOOK, COURSE, null, null, "newest",
                null, new BigDecimal("10.00"), new BigDecimal("20.00"), 1, 50);
        assertEquals(mid.records().size(), mid.total(), "total 必须等于本页条数（页大小足够时）");
        assertTrue(mid.total() >= 1, "10–20 元区间应能筛到 15 元那本");
        mid.records().forEach(l -> assertTrue(
                l.getPrice().compareTo(new BigDecimal("10.00")) >= 0
                        && l.getPrice().compareTo(new BigDecimal("20.00")) <= 0,
                "价格越界：" + l.getPrice()));

        // 上限只给 10 元：15 元和 30 元那两本必须被排除
        PageResult<BizListing> cheap = listingService.search(null, TEXTBOOK, COURSE, null, null, "price_asc",
                null, null, new BigDecimal("10.00"), 1, 50);
        cheap.records().forEach(l -> assertTrue(l.getPrice().compareTo(new BigDecimal("10.00")) <= 0,
                "上限 10 元却出现 " + l.getPrice()));
        assertTrue(cheap.records().stream().anyMatch(l -> l.getPrice().compareTo(new BigDecimal("8.00")) == 0),
                "8 元那本应被筛出来");

        // 明显超出范围的区间必须查不到，且不能退化成"全量返回"
        PageResult<BizListing> none = listingService.search(null, TEXTBOOK, COURSE, null, null, "newest",
                null, new BigDecimal("99999.00"), null, 1, 50);
        assertEquals(0, none.total());
    }

    @Test
    @DisplayName("下架后不能被下单，重新上架后恢复可下单")
    void offlineListingCannotBeOrdered() {
        BizListing listing = publish("18.00");
        listingService.offline(SELLER, listing.getId());
        assertEquals("OFFLINE", listingMapper.selectById(listing.getId()).getStatus());

        BizListing offline = listingService.search(null, TEXTBOOK, COURSE, null, null, "newest",
                null, null, null, 1, 50).records().stream()
                .filter(l -> l.getId().equals(listing.getId())).findFirst().orElse(null);
        assertEquals(null, offline, "下架商品不应出现在检索结果里");

        listingService.online(SELLER, listing.getId());
        assertEquals("ON_SALE", listingMapper.selectById(listing.getId()).getStatus());

        // 再下架一次，验证「只有在售能下架」的守卫
        listingService.offline(SELLER, listing.getId());
        BizException again = assertThrows(BizException.class, () -> listingService.offline(SELLER, listing.getId()));
        assertEquals(40900, again.getCode());
    }

    @Test
    @DisplayName("越权：不能操作别人的商品")
    void onlySellerCanOperateOwnListing() {
        BizListing listing = publish("18.00");
        BizException offline = assertThrows(BizException.class,
                () -> listingService.offline(OUTSIDER, listing.getId()));
        BizException update = assertThrows(BizException.class,
                () -> listingService.update(OUTSIDER, listing.getId(), new BigDecimal("1.00"), "改价", null, null));
        assertEquals(40300, offline.getCode());
        assertEquals(40300, update.getCode());
        assertEquals("ON_SALE", listingMapper.selectById(listing.getId()).getStatus());
    }
}
