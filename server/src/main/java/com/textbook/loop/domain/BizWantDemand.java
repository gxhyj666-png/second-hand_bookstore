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
 * biz_want_demand
 */
@Data
@TableName("biz_want_demand")
public class BizWantDemand implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long buyerId;

    /** 所属学校 */
    private Long schoolId;

    /** 关联教材，0 表示手填 */
    private Long textbookId;

    /** 求购 ISBN，用于在售书精准匹配 */
    private String isbn;

    /** 求购书名 */
    private String title;

    private BigDecimal priceMin;

    private BigDecimal priceMax;

    /** 求购册数（服务费按册计） */
    private Integer quantity;

    /** 期望成色 */
    private String conditionLevel;

    /** 求购展示视频 */
    private String videoUrl;

    /** 加急置顶到期时间（加急发布支付成功后写入） */
    private LocalDateTime boostUntil;

    /** PENDING_PAY 待支付加急费 / OPEN/MATCHED/CLOSED */
    private String status;

    private String note;

    /** 截止时间，到期自动关闭 */
    private LocalDateTime expireAt;

    /** 到期提醒时间，为空表示到期前 24 小时 */
    private LocalDateTime remindAt;

    /** 是否已发送到期提醒 */
    private Integer reminded;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
