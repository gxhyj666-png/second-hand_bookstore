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
 * biz_wallet_flow
 */
@Data
@TableName("biz_wallet_flow")
public class BizWalletFlow implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** DISTRIBUTION/COMMISSION/REWARD/WITHDRAW_APPLY/WITHDRAW_PAID/WITHDRAW_REFUND */
    private String type;

    /** 正数入账 负数出账 */
    private BigDecimal amount;

    private BigDecimal balanceAfter;

    private String refType;

    private Long refId;

    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
