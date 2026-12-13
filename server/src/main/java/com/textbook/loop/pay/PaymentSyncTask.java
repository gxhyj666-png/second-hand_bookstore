package com.textbook.loop.pay;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.mapper.BizPaymentMapper;
import com.textbook.loop.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 微信/支付宝支付补单：回调可能因为网络/停机丢失，定时把挂着的预支付单主动查一遍。
 * 超过 2 小时仍未支付的，交给订单超时任务关单（关单时会关闭预支付单）。
 */
@Component
public class PaymentSyncTask {

    private static final Logger log = LoggerFactory.getLogger(PaymentSyncTask.class);

    private final BizPaymentMapper paymentMapper;
    private final com.textbook.loop.mapper.BizWantDemandMapper wantDemandMapper;
    private final PaymentService paymentService;

    public PaymentSyncTask(BizPaymentMapper paymentMapper,
                           com.textbook.loop.mapper.BizWantDemandMapper wantDemandMapper,
                           PaymentService paymentService) {
        this.paymentMapper = paymentMapper;
        this.wantDemandMapper = wantDemandMapper;
        this.paymentService = paymentService;
    }

    @Scheduled(fixedDelay = 120_000, initialDelay = 90_000)
    public void syncPendingWechatPayments() {
        List<BizPayment> pending = paymentMapper.selectList(new LambdaQueryWrapper<BizPayment>()
                .in(BizPayment::getChannel, "WECHAT", "ALIPAY")
                .eq(BizPayment::getStatus, "CREATED")
                .le(BizPayment::getCreatedAt, LocalDateTime.now().minusMinutes(1))
                .orderByAsc(BizPayment::getId)
                .last("limit 50"));
        if (pending.isEmpty()) {
            return;
        }
        int paid = 0;
        for (BizPayment p : pending) {
            try {
                BizPayment after = paymentService.queryAndSync(p.getPayNo());
                if (after != null && "PAID".equals(after.getStatus())) {
                    paid++;
                }
            } catch (Exception e) {
                log.warn("补单查询失败 payNo={}：{}", p.getPayNo(), e.getMessage());
            }
        }
        if (paid > 0) {
            log.info("支付补单完成：查询 {} 笔，确认到账 {} 笔", pending.size(), paid);
        }
    }

    /**
     * 未支付发布的求购：超过 15 分钟没人付款就关闭，避免广场外堆积草稿、
     * 也避免用户过几天再扫码付到一条早已不打算发布的求购上。
     */
    @Scheduled(fixedDelay = 300_000, initialDelay = 150_000)
    public void closeExpiredUnpaidWants() {
        List<com.textbook.loop.domain.BizWantDemand> stale = wantDemandMapper.selectList(
                new LambdaQueryWrapper<com.textbook.loop.domain.BizWantDemand>()
                        .eq(com.textbook.loop.domain.BizWantDemand::getStatus, "PENDING_PAY")
                        .le(com.textbook.loop.domain.BizWantDemand::getCreatedAt, LocalDateTime.now().minusMinutes(15))
                        .orderByAsc(com.textbook.loop.domain.BizWantDemand::getId)
                        .last("limit 50"));
        if (stale.isEmpty()) {
            return;
        }
        int closed = 0;
        for (com.textbook.loop.domain.BizWantDemand d : stale) {
            try {
                paymentService.closeWantPrepay(d.getId());
                int rows = wantDemandMapper.update(null,
                        new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<com.textbook.loop.domain.BizWantDemand>()
                                .eq(com.textbook.loop.domain.BizWantDemand::getId, d.getId())
                                .eq(com.textbook.loop.domain.BizWantDemand::getStatus, "PENDING_PAY")
                                .set(com.textbook.loop.domain.BizWantDemand::getStatus, "CLOSED"));
                if (rows == 1) {
                    closed++;
                }
            } catch (Exception e) {
                log.warn("关闭未支付求购失败 demandId={}：{}", d.getId(), e.getMessage());
            }
        }
        log.info("求购待支付超时关闭：检查 {} 条，关闭 {} 条", stale.size(), closed);
    }
}
