package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * biz_withdraw
 */
@Data
@TableName("biz_withdraw")
public class BizWithdraw implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** WD+yyyyMMddHHmmss+6位随机 */
    private String withdrawNo;

    private Long userId;

    private BigDecimal amount;

    /** ALIPAY/WECHAT/BANK */
    private String accountType;

    private String accountName;

    private String accountNo;

    /** PENDING/PAID/REJECTED */
    private String status;

    private String remark;

    private LocalDateTime appliedAt;

    private LocalDateTime paidAt;
}
