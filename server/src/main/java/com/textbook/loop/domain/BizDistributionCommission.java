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
 * biz_distribution_commission
 */
@Data
@TableName("biz_distribution_commission")
public class BizDistributionCommission implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long orderId;

    private String orderNo;

    private BigDecimal orderAmount;

    private Long level1Id;

    private BigDecimal level1Rate;

    private BigDecimal level1Amount;

    private Long level2Id;

    private BigDecimal level2Rate;

    private BigDecimal level2Amount;

    /** SETTLED/CANCELLED */
    private String status;

    private LocalDateTime settleAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
