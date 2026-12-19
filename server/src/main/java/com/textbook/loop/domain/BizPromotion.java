package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * biz_promotion
 */
@Data
@TableName("biz_promotion")
public class BizPromotion implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 运营用户 ID */
    private Long promoterId;

    /** 被推广用户 ID */
    private Long inviteeId;

    private String promoCode;

    /** CODE/LINK/QR */
    private String source;

    /** 下线审核状态 PENDING/APPROVED/REJECTED */
    private String reviewStatus;

    /** 下线审核备注 */
    private String reviewRemark;

    /** 下线审核时间 */
    private LocalDateTime reviewedAt;

    private LocalDateTime boundAt;
}
