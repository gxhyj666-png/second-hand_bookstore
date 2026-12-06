package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizWallet;
import com.textbook.loop.domain.BizWalletFlow;
import com.textbook.loop.mapper.BizWalletFlowMapper;
import com.textbook.loop.mapper.BizWalletMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 用户钱包：分销提成 / 运营收益入账，提现时冻结，线下打款后核销。 */
@Service
public class WalletService {

    private final BizWalletMapper walletMapper;
    private final BizWalletFlowMapper flowMapper;

    public WalletService(BizWalletMapper walletMapper, BizWalletFlowMapper flowMapper) {
        this.walletMapper = walletMapper;
        this.flowMapper = flowMapper;
    }

    public BizWallet ensure(Long userId) {
        BizWallet wallet = walletMapper.selectOne(new LambdaQueryWrapper<BizWallet>()
                .eq(BizWallet::getUserId, userId).last("limit 1"));
        if (wallet != null) {
            return wallet;
        }
        wallet = new BizWallet();
        wallet.setUserId(userId);
        wallet.setBalance(BigDecimal.ZERO);
        wallet.setFrozen(BigDecimal.ZERO);
        try {
            walletMapper.insert(wallet);
        } catch (Exception ignore) {
            wallet = walletMapper.selectOne(new LambdaQueryWrapper<BizWallet>()
                    .eq(BizWallet::getUserId, userId).last("limit 1"));
        }
        return wallet;
    }

    public Map<String, Object> summary(Long userId) {
        BizWallet wallet = ensure(userId);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("balance", money(wallet.getBalance()));
        map.put("frozen", money(wallet.getFrozen()));
        map.put("available", money(wallet.getBalance().subtract(wallet.getFrozen())));
        map.put("flows", flows(userId, 1, 10).records());
        return map;
    }

    @Transactional
    public void credit(Long userId, BigDecimal amount, String type, String refType, Long refId, String remark) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        BizWallet wallet = ensure(userId);
        wallet.setBalance(money(wallet.getBalance().add(amount)));
        walletMapper.updateById(wallet);
        flow(userId, type, amount, wallet.getBalance(), refType, refId, remark);
    }

    /** 退款冲正：允许余额为负，账要平；后续入账先抵消负数。 */
    @Transactional
    public void debit(Long userId, BigDecimal amount, String type, String refType, Long refId, String remark) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        BizWallet wallet = ensure(userId);
        wallet.setBalance(money(wallet.getBalance().subtract(amount)));
        walletMapper.updateById(wallet);
        flow(userId, type, amount.negate(), wallet.getBalance(), refType, refId, remark);
    }

    @Transactional
    public void freeze(Long userId, BigDecimal amount, Long withdrawId) {
        BizWallet wallet = ensure(userId);
        if (wallet.getBalance().compareTo(amount) < 0) {
            throw BizException.badRequest("可提现余额不足");
        }
        wallet.setBalance(money(wallet.getBalance().subtract(amount)));
        wallet.setFrozen(money(wallet.getFrozen().add(amount)));
        walletMapper.updateById(wallet);
        flow(userId, "WITHDRAW_APPLY", amount.negate(), wallet.getBalance(), "WITHDRAW", withdrawId, "提现申请冻结");
    }

    @Transactional
    public void payOut(Long userId, BigDecimal amount, Long withdrawId) {
        BizWallet wallet = ensure(userId);
        wallet.setFrozen(money(wallet.getFrozen().subtract(amount)));
        walletMapper.updateById(wallet);
        flow(userId, "WITHDRAW_PAID", amount.negate(), wallet.getBalance(), "WITHDRAW", withdrawId, "提现打款");
    }

    @Transactional
    public void unfreeze(Long userId, BigDecimal amount, Long withdrawId) {
        BizWallet wallet = ensure(userId);
        wallet.setFrozen(money(wallet.getFrozen().subtract(amount)));
        wallet.setBalance(money(wallet.getBalance().add(amount)));
        walletMapper.updateById(wallet);
        flow(userId, "WITHDRAW_REFUND", amount, wallet.getBalance(), "WITHDRAW", withdrawId, "提现驳回退回");
    }

    public PageResult<BizWalletFlow> flows(Long userId, long page, long size) {
        Page<BizWalletFlow> result = flowMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizWalletFlow>()
                        .eq(BizWalletFlow::getUserId, userId)
                        .orderByDesc(BizWalletFlow::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    private void flow(Long userId, String type, BigDecimal amount, BigDecimal balanceAfter,
                      String refType, Long refId, String remark) {
        BizWalletFlow f = new BizWalletFlow();
        f.setUserId(userId);
        f.setType(type);
        f.setAmount(money(amount));
        f.setBalanceAfter(money(balanceAfter));
        f.setRefType(refType == null ? "" : refType);
        f.setRefId(refId == null ? 0L : refId);
        f.setRemark(remark == null ? "" : remark);
        f.setCreatedAt(LocalDateTime.now());
        flowMapper.insert(f);
    }

    private BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    public List<BizWalletFlow> recent(Long userId, int limit) {
        return flowMapper.selectList(new LambdaQueryWrapper<BizWalletFlow>()
                .eq(BizWalletFlow::getUserId, userId)
                .orderByDesc(BizWalletFlow::getId)
                .last("limit " + Math.max(1, Math.min(limit, 50))));
    }
}
