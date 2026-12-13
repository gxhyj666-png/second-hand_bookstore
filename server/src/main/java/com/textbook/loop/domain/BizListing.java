package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * biz_listing
 */
@Data
@TableName("biz_listing")
public class BizListing implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 卖家 */
    private Long sellerId;

    /** 所属商户 ID，0 表示个人卖家 */
    private Long merchantId;

    /** 所属学校 ID（由课程或卖家学校推导，多校隔离用） */
    private Long schoolId;

    /** 教材 ID */
    private Long textbookId;

    /** 关联课程（用于同课匹配） */
    private Long courseId;

    /** 展示标题（书名+版次） */
    private String title;

    /** 售价 */
    private BigDecimal price;

    /** 原价（定价） */
    private BigDecimal originalPrice;

    /** NEW/ LIKE_NEW(9成新)/GOOD(8成新)/FAIR(有笔记)/POOR */
    private String conditionLevel;

    /** 描述 */
    private String description;

    /** 封面（首图） */
    private String coverUrl;

    /** 展示视频（可选，30 秒内） */
    private String videoUrl;

    /** 图片数 */
    private Integer imageCount;

    /** 是否套装：0 单册 / 1 成套（整套按一件商品交易，不拆卖） */
    private Integer isSet;

    /** 册数：单册固定 1，套装 2-50 */
    private Integer volumeCount;

    /** 取书地点（上架时必填，下单默认见面地点） */
    private String pickupPlace;

    /** 取书时间（上架时必填，下单默认见面时间） */
    private LocalDateTime pickupTime;

    /** 所在宿舍楼（历史字段，v1.8 起不再写入） */
    private String dorm;

    /** 书籍副标题（选填，发布/编辑时卖家手填） */
    private String bookSubtitle;

    /** 版次（选填） */
    private String bookEdition;

    /** 出版日期（选填） */
    private String bookPubDate;

    /** ISBN-10（选填） */
    private String bookIsbn10;

    /** 分类（选填） */
    private String bookCategory;

    /** 内容简介（选填） */
    private String bookGist;

    /** ON_SALE/LOCKED/SOLD/OFFLINE/REJECTED */
    private String status;

    private Integer viewCount;

    private Integer favoriteCount;

    private String rejectReason;

    /** 上架时间（排序用） */
    private LocalDateTime publishedAt;

    /** 加急置顶到期时间，检索排序优先 */
    private LocalDateTime boostUntil;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
