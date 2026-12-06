package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * biz_merchant_membership
 */
@Data
@TableName("biz_merchant_membership")
public class BizMerchantMembership implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long merchantId;

    /** 购买人 */
    private Long userId;

    /** PRO 专业版 */
    private String level;

    private Integer months;

    private BigDecimal amount;

    /** 本期内免服务费本数 */
    private Integer freeQuota;

    private Integer usedQuota;

    private LocalDateTime startAt;

    private LocalDateTime expireAt;

    /** ACTIVE/EXPIRED */
    private String status;

    private String payNo;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
