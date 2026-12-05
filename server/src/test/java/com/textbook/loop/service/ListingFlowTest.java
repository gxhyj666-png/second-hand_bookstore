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

    /** 发布 + 上架：新商品默认未上架，要跑检索/下单的用例都得先过上架这一步。 */
    private BizListing publishLive(String price) {
        BizListing l = publish(price);
        listingService.online(SELLER, l.getId());
        return l;
    }

    private BizListing publishWith(String price, String condition) {
        return listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal(price), condition,
                "单测用书", "梅园 3 栋 402", SEVEN_PHOTOS);
    }

    @Test
    @DisplayName("新发布默认未上架：检索不到，上架后才对外可见")
    void publishStartsOfflineUntilOnline() {
        BizListing listing = publish("26.00");
        assertEquals("OFFLINE", listingMapper.selectById(listing.getId()).getStatus(), "发布后应停在未上架");

        boolean visible = listingService.search(null, TEXTBOOK, COURSE, null, null, "newest",
                        null, null, null, 1, 50)
                .records().stream().anyMatch(l -> l.getId().equals(listing.getId()));
        assertEquals(false, visible, "未上架的商品不该出现在买家检索里");

        listingService.online(SELLER, listing.getId());
        assertEquals("ON_SALE", listingMapper.selectById(listing.getId()).getStatus());
        boolean visibleAfter = listingService.search(null, TEXTBOOK, COURSE, null, null, "newest",
                        null, null, null, 1, 50)
                .records().stream().anyMatch(l -> l.getId().equals(listing.getId()));
        assertTrue(visibleAfter, "上架后应能检索到");
    }

    @Test
    @DisplayName("编辑：可整表单覆盖价格/品相/描述/照片，旧照片被替换")
    void editReplacesFieldsAndPhotos() {
        BizListing listing = publishLive("21.00");
        List<String> newPhotos = List.of(
                "demo/p1.jpg", "demo/p2.jpg", "demo/p3.jpg", "demo/p4.jpg",
                "demo/cover.jpg", "demo/back.jpg", "demo/pubdate.jpg");
        BizListing edited = listingService.update(SELLER, listing.getId(), TEXTBOOK, COURSE,
                new BigDecimal("15.50"), "GOOD", "改完的描述", "图书馆西门", newPhotos, "demo/v.mp4");

        BizListing saved = listingMapper.selectById(listing.getId());
        assertEquals(0, saved.getPrice().compareTo(new BigDecimal("15.50")));
        assertEquals("GOOD", saved.getConditionLevel());
        assertEquals("改完的描述", saved.getDescription());
        assertEquals("图书馆西门", saved.getDorm());
        assertEquals("demo/v.mp4", saved.getVideoUrl());
        assertEquals(7, saved.getImageCount());
        // 封面取新照片第一张，说明旧图确实被整组替换
        assertEquals("demo/p1.jpg", saved.getCoverUrl());
        assertEquals("ON_SALE", saved.getStatus(), "编辑不该改变上架状态");
        assertEquals("demo/p1.jpg", edited.getCoverUrl());
    }

    @Test
    @DisplayName("编辑：交易中的商品不可编辑，照片不足 7 张也拒绝")
    void editGuardsStatusAndPhotoCount() {
        BizListing listing = publishLive("22.00");
        listingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<BizListing>()
                .eq(BizListing::getId, listing.getId())
                .set(BizListing::getStatus, "LOCKED"));

        BizException locked = assertThrows(BizException.class, () -> listingService.update(SELLER, listing.getId(),
                TEXTBOOK, COURSE, new BigDecimal("9.90"), "GOOD", "锁定后编辑", "梅园", SEVEN_PHOTOS, ""));
        assertEquals(40900, locked.getCode());

        listingMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<BizListing>()
                .eq(BizListing::getId, listing.getId())
                .set(BizListing::getStatus, "OFFLINE"));

        BizException fewPhotos = assertThrows(BizException.class, () -> listingService.update(SELLER, listing.getId(),
                TEXTBOOK, COURSE, new BigDecimal("9.90"), "GOOD", "少照片", "梅园",
                SEVEN_PHOTOS.subList(0, 6), ""));
        assertEquals(40000, fewPhotos.getCode());
        assertTrue(fewPhotos.getMessage().contains("7 张"), fewPhotos.getMessage());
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
        publishLive("8.00");
        publishLive("15.00");
        publishLive("30.00");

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
    @DisplayName("下架后不能被检索到，重新上架后恢复")
    void offlineListingCannotBeOrdered() {
        BizListing listing = publishLive("18.00");
        assertEquals("ON_SALE", listingMapper.selectById(listing.getId()).getStatus());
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
        BizListing listing = publishLive("18.00");
        BizException offline = assertThrows(BizException.class,
                () -> listingService.offline(OUTSIDER, listing.getId()));
        BizException update = assertThrows(BizException.class,
                () -> listingService.update(OUTSIDER, listing.getId(), new BigDecimal("1.00"), "改价", null, null));
        assertEquals(40300, offline.getCode());
        assertEquals(40300, update.getCode());
        assertEquals("ON_SALE", listingMapper.selectById(listing.getId()).getStatus());
    }

    @Test
    @DisplayName("套装书：发布时记录册数，单册书册数强制为 1")
    void publishRecordsSetVolume() {
        BizListing set = listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal("30.00"), "LIKE_NEW",
                "上下册整套出售", "梅园 3 栋 402", SEVEN_PHOTOS, "", true, 2);
        BizListing saved = listingMapper.selectById(set.getId());
        assertEquals(1, saved.getIsSet(), "套装标记应落库为 1");
        assertEquals(2, saved.getVolumeCount(), "册数应按填写值落库");

        // 单册就算前端误传了 9 册，也一律归一为 1
        BizListing single = listingService.publish(SELLER, TEXTBOOK, COURSE, new BigDecimal("20.00"), "LIKE_NEW",
                "单册出售", "梅园 3 栋 402", SEVEN_PHOTOS, "", false, 9);
        BizListing singleSaved = listingMapper.selectById(single.getId());
        assertEquals(0, singleSaved.getIsSet());
        assertEquals(1, singleSaved.getVolumeCount(), "单册的册数必须是 1");
    }

    @Test
    @DisplayName("套装书册数必须在 2-50 之间，否则 40000")
    void publishSetRequiresValidVolume() {
        BizException one = assertThrows(BizException.class, () -> listingService.publish(
                SELLER, TEXTBOOK, COURSE, new BigDecimal("30.00"), "LIKE_NEW", "只有一册",
                "梅园 3 栋 402", SEVEN_PHOTOS, "", true, 1));
        assertEquals(40000, one.getCode());
        assertTrue(one.getMessage().contains("成套书请填写册数"), one.getMessage());

        BizException tooMany = assertThrows(BizException.class, () -> listingService.publish(
                SELLER, TEXTBOOK, COURSE, new BigDecimal("30.00"), "LIKE_NEW", "册数离谱",
                "梅园 3 栋 402", SEVEN_PHOTOS, "", true, 51));
        assertEquals(40000, tooMany.getCode());
    }

    @Test
    @DisplayName("编辑可把单册改成套装，也能改回单册")
    void editTogglesSetFlags() {
        BizListing listing = publish("22.00");
        listingService.update(SELLER, listing.getId(), null, null, new BigDecimal("22.00"), null,
                "改成上下册套装", null, null, "", true, 2);
        BizListing asSet = listingMapper.selectById(listing.getId());
        assertEquals(1, asSet.getIsSet());
        assertEquals(2, asSet.getVolumeCount());

        listingService.update(SELLER, listing.getId(), null, null, new BigDecimal("11.00"), null,
                "又拆回单册", null, null, "", false, 3);
        BizListing backSingle = listingMapper.selectById(listing.getId());
        assertEquals(0, backSingle.getIsSet());
        assertEquals(1, backSingle.getVolumeCount(), "改回单册后册数必须回到 1");
    }
}
