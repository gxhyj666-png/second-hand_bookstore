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
 * biz_payment
 */
@Data
@TableName("biz_payment")
public class BizPayment implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 支付单号 PAY+yyyyMMddHHmmss+6位随机 */
    private String payNo;

    private Long orderId;

    private String orderNo;

    /** 付款人：服务费为卖家，退款为原路退回 */
    private Long userId;

    /** ORDER_FEE 订单服务费 / REFUND 退款 */
    private String scene;

    /** WECHAT/ALIPAY/MOCK */
    private String channel;

    private BigDecimal amount;

    /** CREATED/PAID/FAILED/REFUNDED */
    private String status;

    /** 第三方支付流水号 */
    private String tradeNo;

    /** 支付链接或二维码内容（预下单返回） */
    private String payUrl;

    private LocalDateTime paidAt;

    private LocalDateTime refundedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
