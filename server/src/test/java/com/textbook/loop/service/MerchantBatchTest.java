package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizListingImage;
import com.textbook.loop.mapper.BizListingImageMapper;
import com.textbook.loop.mapper.BizListingMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商户批量上架的多图与视频：一次上架多本，每本可以带任意多张实拍图和一段介绍视频。
 *
 * <p>种子数据里卖家 id=3 已经是 APPROVED 的商户（`sys_merchant.user_id=3`）。</p>
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock"
})
@ActiveProfiles("test")
class MerchantBatchTest {

    private static final long MERCHANT_USER = 3L;

    @Autowired
    private MerchantService merchantService;

    @Autowired
    private BizListingMapper listingMapper;

    @Autowired
    private BizListingImageMapper imageMapper;

    private MerchantService.Draft draft(String title, List<String> images, String videoUrl) {
        return new MerchantService.Draft(title, null, null, new BigDecimal("19.90"), new BigDecimal("45.00"),
                "GOOD", "批量上架测试用书", null, null, "商户仓库", images, videoUrl);
    }

    private List<BizListingImage> imagesOf(Long listingId) {
        return imageMapper.selectList(new LambdaQueryWrapper<BizListingImage>()
                .eq(BizListingImage::getListingId, listingId)
                .orderByAsc(BizListingImage::getSortNo));
    }

    @Test
    @DisplayName("批量上架：多张图片全部落库，封面取第一张，视频一起保存")
    void batchPublishKeepsAllPhotosAndVideo() {
        List<String> photos = List.of(
                "demo/books/1/cover.jpg", "demo/books/1/back.jpg", "demo/books/1/p1.jpg",
                "demo/books/1/p2.jpg", "demo/books/1/p3.jpg");
        Map<String, Object> res = merchantService.batchPublish(MERCHANT_USER,
                List.of(draft("多图批量书", photos, "/api/v1/files/202612/intro.mp4")));

        List<Long> ids = (List<Long>) res.get("listingIds");
        assertEquals(1, ids.size());
        BizListing saved = listingMapper.selectById(ids.get(0));
        assertNotNull(saved);
        assertEquals("demo/books/1/cover.jpg", saved.getCoverUrl());
        assertEquals(5, saved.getImageCount());
        assertEquals("/api/v1/files/202612/intro.mp4", saved.getVideoUrl());

        List<BizListingImage> rows = imagesOf(saved.getId());
        assertEquals(5, rows.size());
        for (int i = 0; i < photos.size(); i += 1) {
            assertEquals(photos.get(i), rows.get(i).getUrl());
            assertEquals(i, rows.get(i).getSortNo());
        }
    }

    @Test
    @DisplayName("批量上架：一张图都没有时 40000，提示至少上传 1 张实拍图")
    void batchPublishRequiresAtLeastOnePhoto() {
        BizException ex = assertThrows(BizException.class, () ->
                merchantService.batchPublish(MERCHANT_USER, List.of(draft("没图的书", List.of(), ""))));
        assertEquals(40000, ex.getCode());
        assertTrue(ex.getMessage().contains("至少上传 1 张实拍图"));
    }

    @Test
    @DisplayName("批量上架：只传 coverUrl 的老写法兼容成一张图")
    void batchPublishFallsBackToCoverUrl() {
        MerchantService.Draft legacy = new MerchantService.Draft("老格式书", null, null, new BigDecimal("9.90"),
                null, "LIKE_NEW", "", "demo/books/2/cover.jpg", 1, "", null, null);
        Map<String, Object> res = merchantService.batchPublish(MERCHANT_USER, List.of(legacy));
        List<Long> ids = (List<Long>) res.get("listingIds");
        BizListing saved = listingMapper.selectById(ids.get(0));
        assertEquals("demo/books/2/cover.jpg", saved.getCoverUrl());
        assertEquals(1, saved.getImageCount());
        assertEquals(1, imagesOf(saved.getId()).size());
    }

    private Long publishedThenOffline() {
        Map<String, Object> res = merchantService.batchPublish(MERCHANT_USER,
                List.of(draft("待编辑的书", List.of("demo/books/3/cover.jpg"), "")));
        Long id = ((List<Long>) res.get("listingIds")).get(0);
        merchantService.toggleListing(MERCHANT_USER, id, false);
        return id;
    }

    @Test
    @DisplayName("编辑未上架商品：价格、品相、描述、多图与视频整组替换，状态仍是 OFFLINE")
    void editOfflineListingReplacesFieldsAndPhotos() {
        Long id = publishedThenOffline();

        MerchantService.Draft edit = new MerchantService.Draft("改过名的书", null, null,
                new BigDecimal("12.30"), new BigDecimal("50.00"), "FAIR", "改过描述：有笔记",
                null, null, "梅园 2 栋", List.of("demo/books/4/cover.jpg", "demo/books/4/p1.jpg", "demo/books/4/p2.jpg"),
                "/api/v1/files/202612/new-intro.mp4");
        merchantService.updateListing(MERCHANT_USER, id, edit);

        BizListing saved = listingMapper.selectById(id);
        assertEquals("改过名的书", saved.getTitle());
        assertEquals(0, new BigDecimal("12.30").compareTo(saved.getPrice()));
        assertEquals("FAIR", saved.getConditionLevel());
        assertEquals("改过描述：有笔记", saved.getDescription());
        assertEquals("梅园 2 栋", saved.getDorm());
        assertEquals("demo/books/4/cover.jpg", saved.getCoverUrl());
        assertEquals(3, saved.getImageCount());
        assertEquals("/api/v1/files/202612/new-intro.mp4", saved.getVideoUrl());
        assertEquals("OFFLINE", saved.getStatus());

        List<BizListingImage> rows = imagesOf(id);
        assertEquals(3, rows.size());
        assertEquals("demo/books/4/p1.jpg", rows.get(1).getUrl());
        assertEquals(1, rows.get(1).getSortNo());
    }

    @Test
    @DisplayName("编辑在售商品被拒：40900，提示先下架")
    void editOnSaleListingIsRejected() {
        Map<String, Object> res = merchantService.batchPublish(MERCHANT_USER,
                List.of(draft("在售的书", List.of("demo/books/5/cover.jpg"), "")));
        Long id = ((List<Long>) res.get("listingIds")).get(0);

        BizException ex = assertThrows(BizException.class, () -> merchantService.updateListing(MERCHANT_USER, id,
                draft("在售的书改名", List.of("demo/books/5/cover.jpg"), "")));
        assertEquals(40900, ex.getCode());
        assertTrue(ex.getMessage().contains("未上架"));
    }

    @Test
    @DisplayName("编辑时一张图都没有：40000")
    void editRequiresAtLeastOnePhoto() {
        Long id = publishedThenOffline();
        BizException ex = assertThrows(BizException.class, () -> merchantService.updateListing(MERCHANT_USER, id,
                draft("没图改名", List.of(), "")));
        assertEquals(40000, ex.getCode());
        assertTrue(ex.getMessage().contains("至少上传 1 张实拍图"));
    }
}
