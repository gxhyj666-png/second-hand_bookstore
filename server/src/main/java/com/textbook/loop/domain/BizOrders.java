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
 * biz_orders
 */
@Data
@TableName("biz_orders")
public class BizOrders implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号  TB+yyyyMMddHHmmss+6位随机 */
    private String orderNo;

    private Long buyerId;

    private Long sellerId;

    private Long listingId;

    private Long textbookId;

    /** 自提点 */
    private Long pointId;

    /** 商品金额 */
    private BigDecimal amount;

    /** 平台服务费（卖方在确认订单时支付，按阶梯计费） */
    private BigDecimal commission;

    /** 服务费支付状态：UNPAID/PAID/REFUNDED/FREE（会员免单） */
    private String feeStatus;

    /** 服务费支付时间 */
    private LocalDateTime feePaidAt;

    /** PENDING_PAY 待卖家确认(10分钟)/MEET_PENDING 地点时间待确认/WAIT_VERIFY 待核销/COMPLETED/REFUNDING/REFUND_AGREED/REFUNDED/ARBITRATING/CLOSED（旧值 FROZEN/VERIFIED/SETTLED 兼容读取） */
    private String status;

    /** 卖家确认截止时间（下单后 10 分钟，超时自动取消） */
    private LocalDateTime confirmDeadline;

    /** 卖家修改交易地点/时间次数（只允许 1 次） */
    private Integer meetChangeCount;

    /** 关闭原因：TIMEOUT 超时/BUYER_CANCEL 买家取消/SELLER_CANCEL 卖家取消/PAID_CANCEL 付款后取消 */
    private String closeType;

    /** 6 位随机核销码，买家出示、卖家输入 */
    private String verifyCode;

    /** 核销码有效期（生成后 15 分钟，且不超过约定交易时间后 15 分钟） */
    private LocalDateTime verifyExpireAt;

    /** 交易地点（双方确认） */
    private String meetPlace;

    /** 交易时间（双方确认） */
    private LocalDateTime meetTime;

    /** 线下交易签到照片（卖家上传） */
    private String signPhotoUrl;

    /** 卖家签到时间 */
    private LocalDateTime signAt;

    /** 买家签到照片 */
    private String buyerSignPhoto;

    /** 买家签到时间 */
    private LocalDateTime buyerSignAt;

    /** 买家签到位置与约定地点的距离（米） */
    private Integer signDistanceM;

    /** 买家确认交易完成时间 */
    private LocalDateTime buyerDoneAt;

    /** 卖家确认交易完成时间 */
    private LocalDateTime sellerDoneAt;

    /** 核销后无人确认时的自动完成时间（默认 24 小时） */
    private LocalDateTime autoCompleteAt;

    /** 卖家发起货款收款的时间（待核销阶段） */
    private LocalDateTime collectStartedAt;

    /** 卖家发起收款时选择的渠道：WECHAT/ALIPAY（空表示未选择） */
    private String collectChannel;

    /** 买家确认已付款的时间 */
    private LocalDateTime collectBuyerAt;

    /** 卖家确认已收款的时间 */
    private LocalDateTime collectSellerAt;

    /** 商户订单所属商户 ID，0 为个人 */
    private Long merchantId;

    /** WECHAT/MOCK */
    private String payChannel;

    /** 第三方支付流水号 */
    private String tradeNo;

    private String remark;

    private String refundReason;

    /** 卖家确认超时时间（下单后 10 分钟） */
    private LocalDateTime expireAt;

    private LocalDateTime paidAt;

    private LocalDateTime verifiedAt;

    private LocalDateTime settledAt;

    /** 交易完成时间（核销后） */
    private LocalDateTime completedAt;

    private LocalDateTime closedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;

    // ---- 以下为返回给前端的展示字段（不入库）：卖家绑定的线下收款账号 ----

    /** 卖家绑定的微信收款账号 */
    @TableField(exist = false)
    private String sellerPayWechat;

    /** 卖家绑定的支付宝收款账号 */
    @TableField(exist = false)
    private String sellerPayAlipay;

    /** 卖家偏好收款渠道：WECHAT/ALIPAY（都有时微信优先，空表示未绑定） */
    @TableField(exist = false)
    private String sellerPayPreferred;

    /** 卖家微信收款码图片 */
    @TableField(exist = false)
    private String sellerPayWechatQr;

    /** 卖家支付宝收款码图片 */
    @TableField(exist = false)
    private String sellerPayAlipayQr;
}
