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
}
