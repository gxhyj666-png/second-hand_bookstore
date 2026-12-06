package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.mapper.BizPaymentMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * 支付流水：订单平台服务费由卖方在「确认订单」时支付，取消订单时原路退回。
 *
 * <p>真实通道（微信 / 支付宝商家号）通过 {@code app.pay-provider} 与商户号配置切换；
 * 未配置商户号时只允许 mock 通道，避免线上出现「以为在收钱、其实没收到」的假象。</p>
 */
@Service
public class PaymentService {

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Random RANDOM = new Random();
    private static final List<String> CHANNELS = List.of("MOCK", "WECHAT", "ALIPAY");

    private final BizPaymentMapper paymentMapper;
    private final AppProps props;

    public PaymentService(BizPaymentMapper paymentMapper, AppProps props) {
        this.paymentMapper = paymentMapper;
        this.props = props;
    }

    /** 卖家确认订单时支付平台服务费；mock 通道立即成功并落流水。 */
    public BizPayment chargeOrderFee(BizOrders order, Long payerId, String channel) {
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        if (!order.getSellerId().equals(payerId)) {
            throw BizException.forbidden("平台服务费由卖家支付");
        }
        if (!"PENDING_PAY".equals(order.getStatus())) {
            throw BizException.conflict("订单当前状态不可支付服务费：" + order.getStatus());
        }
        BigDecimal fee = order.getCommission() == null ? BigDecimal.ZERO : order.getCommission();
        if (fee.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.conflict("该订单无需支付平台服务费");
        }
        String ch = normalize(channel);
        requireAvailable(ch);

        LocalDateTime now = LocalDateTime.now();
        BizPayment p = new BizPayment();
        p.setPayNo("PAY" + now.format(NO_FMT) + String.format("%06d", RANDOM.nextInt(1_000_000)));
        p.setOrderId(order.getId());
        p.setOrderNo(order.getOrderNo());
        p.setUserId(payerId);
        p.setScene("ORDER_FEE");
        p.setChannel(ch);
        p.setAmount(fee);
        p.setStatus("CREATED");
        p.setTradeNo("");
        p.setPayUrl("");
        paymentMapper.insert(p);

        // mock 通道直接成功；真实通道在接入商户号后由回调 / 主动查询把状态改为 PAID
        if ("MOCK".equals(ch)) {
            p.setStatus("PAID");
            p.setTradeNo("MOCK-" + p.getPayNo());
            p.setPaidAt(now);
            paymentMapper.updateById(p);
            order.setFeeStatus("PAID");
            order.setFeePaidAt(now);
            order.setPayChannel(ch);
            order.setTradeNo(p.getTradeNo());
            order.setPaidAt(now);
        } else {
            p.setPayUrl("channel:" + ch + " payNo=" + p.getPayNo());
            paymentMapper.updateById(p);
            order.setFeeStatus("UNPAID");
            order.setPayChannel(ch);
        }
        return p;
    }

    /** 取消已支付服务费的订单：原流水置 REFUNDED，并追加一条退款流水。 */
    public BizPayment refundOrderFee(BizOrders order) {
        if (order == null || !"PAID".equals(order.getFeeStatus())) {
            return null;
        }
        List<BizPayment> paid = paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getOrderNo, order.getOrderNo())
                .eq(BizPayment::getScene, "ORDER_FEE")
                .eq(BizPayment::getStatus, "PAID"));
        LocalDateTime now = LocalDateTime.now();
        BigDecimal total = BigDecimal.ZERO;
        String channel = "MOCK";
        for (BizPayment p : paid) {
            p.setStatus("REFUNDED");
            p.setRefundedAt(now);
            paymentMapper.updateById(p);
            total = total.add(p.getAmount() == null ? BigDecimal.ZERO : p.getAmount());
            channel = p.getChannel() == null ? "MOCK" : p.getChannel();
        }
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            order.setFeeStatus("REFUNDED");
            return null;
        }
        BizPayment refund = new BizPayment();
        refund.setPayNo("REF" + now.format(NO_FMT) + String.format("%06d", RANDOM.nextInt(1_000_000)));
        refund.setOrderId(order.getId());
        refund.setOrderNo(order.getOrderNo());
        refund.setUserId(order.getSellerId());
        refund.setScene("REFUND");
        refund.setChannel(channel);
        refund.setAmount(total);
        refund.setStatus("REFUNDED");
        refund.setTradeNo("MOCK-REFUND-" + order.getOrderNo());
        refund.setPayUrl("");
        refund.setPaidAt(now);
        refund.setRefundedAt(now);
        paymentMapper.insert(refund);
        order.setFeeStatus("REFUNDED");
        order.setRefundReason("服务费原路退回");
        return refund;
    }

    public List<BizPayment> history(String orderNo) {
        return paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .eq(BizPayment::getOrderNo, orderNo)
                .orderByDesc(BizPayment::getId));
    }

    /** 商户会员购买：独立流水场景 MEMBERSHIP（orderId=0，orderNo 为空），mock 立即成功。 */
    public BizPayment chargeMembership(Long userId, Long merchantId, BigDecimal amount, String channel) {
        return chargeScene(userId, "MEMBERSHIP", amount, channel);
    }

    /** 求购发布服务费（按册计）与加急置顶费共用：落一条独立场景流水，mock 立即成功。 */
    public BizPayment chargeScene(Long userId, String scene, BigDecimal amount, String channel) {
        String ch = normalize(channel);
        requireAvailable(ch);
        LocalDateTime now = LocalDateTime.now();
        BizPayment p = new BizPayment();
        p.setPayNo("PAY" + now.format(NO_FMT) + String.format("%06d", RANDOM.nextInt(1_000_000)));
        p.setOrderId(0L);
        p.setOrderNo("");
        p.setUserId(userId);
        p.setScene(scene);
        p.setChannel(ch);
        p.setAmount(amount);
        p.setStatus("CREATED");
        p.setTradeNo("");
        p.setPayUrl("");
        paymentMapper.insert(p);
        if ("MOCK".equals(ch)) {
            p.setStatus("PAID");
            p.setTradeNo("MOCK-" + p.getPayNo());
            p.setPaidAt(now);
            paymentMapper.updateById(p);
        }
        return p;
    }

    private String normalize(String channel) {
        String ch = (channel == null || channel.isBlank()) ? "MOCK" : channel.trim().toUpperCase(Locale.ROOT);
        if (!CHANNELS.contains(ch)) {
            throw BizException.badRequest("不支持的支付方式：" + channel);
        }
        return ch;
    }

    private void requireAvailable(String channel) {
        if ("WECHAT".equals(channel)) {
            if (isBlank(props.getWechatMchId()) || isBlank(props.getWechatAppId())) {
                throw BizException.conflict("微信支付尚未开通：请先配置商户号与 AppID（APP_WECHAT_MCH_ID / APP_WECHAT_APP_ID）");
            }
        } else if ("ALIPAY".equals(channel)) {
            if (isBlank(props.getAlipayAppId())) {
                throw BizException.conflict("支付宝尚未开通：请先配置应用 AppID（APP_ALIPAY_APP_ID）");
            }
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
