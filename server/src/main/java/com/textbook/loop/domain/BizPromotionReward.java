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
 * biz_promotion_reward
 */
@Data
@TableName("biz_promotion_reward")
public class BizPromotionReward implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属运营 */
    private Long promoterId;

    /** 被拉来的用户 */
    private Long inviteeId;

    /** SIGNUP 注册奖励 */
    private String rewardType;

    /** 奖励金额（元/人） */
    private BigDecimal amount;

    /** PENDING 待结算/SETTLED 已结算/CANCELLED 已取消 */
    private String status;

    private LocalDateTime settleAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
