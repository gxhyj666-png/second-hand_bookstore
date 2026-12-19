package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizWallet;
import com.textbook.loop.domain.BizWithdraw;
import com.textbook.loop.mapper.BizWithdrawMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** 提现：申请冻结余额 → 管理员线下打款（PAID）或驳回（退回余额）。 */
@Service
public class WithdrawService {

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final List<String> ACCOUNT_TYPES = List.of("ALIPAY", "WECHAT", "BANK");

    private final BizWithdrawMapper withdrawMapper;
    private final WalletService walletService;
    private final AppProps props;

    public WithdrawService(BizWithdrawMapper withdrawMapper, WalletService walletService, AppProps props) {
        this.withdrawMapper = withdrawMapper;
        this.walletService = walletService;
        this.props = props;
    }

    @Transactional
    public BizWithdraw create(Long userId, BigDecimal amount, String accountType, String accountName, String accountNo) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.badRequest("请输入提现金额");
        }
        BigDecimal amt = amount.setScale(2, RoundingMode.HALF_UP);
        if (amt.compareTo(BigDecimal.valueOf(props.getWithdrawMinAmount())) < 0) {
            throw BizException.badRequest("单笔提现金额不能低于 " + props.getWithdrawMinAmount() + " 元");
        }
        String type = accountType == null ? "ALIPAY" : accountType.trim().toUpperCase();
        if (!ACCOUNT_TYPES.contains(type)) {
            throw BizException.badRequest("提现账户类型不支持：" + accountType);
        }
        if (accountName == null || accountName.isBlank() || accountNo == null || accountNo.isBlank()) {
            throw BizException.badRequest("请填写提现账户姓名与账号");
        }
        BizWallet wallet = walletService.ensure(userId);
        BigDecimal available = wallet.getBalance().subtract(wallet.getFrozen());
        if (available.compareTo(amt) < 0) {
            throw BizException.badRequest("可提现余额不足，当前可提 " + available.setScale(2, RoundingMode.HALF_UP) + " 元");
        }
        LocalDateTime now = LocalDateTime.now();
        BizWithdraw w = new BizWithdraw();
        w.setWithdrawNo("WD" + now.format(NO_FMT) + String.format("%06d", RANDOM.nextInt(1_000_000)));
        w.setUserId(userId);
        w.setAmount(amt);
        w.setAccountType(type);
        w.setAccountName(accountName.trim());
        w.setAccountNo(accountNo.trim());
        w.setStatus("PENDING");
        w.setRemark("");
        w.setAppliedAt(now);
        withdrawMapper.insert(w);
        walletService.freeze(userId, amt, w.getId());
        return w;
    }

    public PageResult<BizWithdraw> mine(Long userId, long page, long size) {
        return mine(userId, null, page, size);
    }

    /** v1.4 运营端提现记录：支持按状态筛选。 */
    public PageResult<BizWithdraw> mine(Long userId, String status, long page, long size) {
        Page<BizWithdraw> result = withdrawMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizWithdraw>()
                        .eq(BizWithdraw::getUserId, userId)
                        .eq(status != null && !status.isBlank(), BizWithdraw::getStatus,
                                status == null ? null : status.trim().toUpperCase())
                        .orderByDesc(BizWithdraw::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    public PageResult<BizWithdraw> adminList(String status, long page, long size) {
        Page<BizWithdraw> result = withdrawMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizWithdraw>()
                        .eq(status != null && !status.isBlank(), BizWithdraw::getStatus, status)
                        .orderByDesc(BizWithdraw::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    public Map<String, Object> stats() {
        long pending = withdrawMapper.selectCount(new LambdaQueryWrapper<BizWithdraw>()
                .eq(BizWithdraw::getStatus, "PENDING"));
        BigDecimal pendingAmount = withdrawMapper.selectObjs(new LambdaQueryWrapper<BizWithdraw>()
                        .select(BizWithdraw::getAmount)
                        .eq(BizWithdraw::getStatus, "PENDING"))
                .stream().filter(v -> v != null)
                .map(v -> new BigDecimal(v.toString()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long paid = withdrawMapper.selectCount(new LambdaQueryWrapper<BizWithdraw>()
                .eq(BizWithdraw::getStatus, "PAID"));
        BigDecimal paidAmount = withdrawMapper.selectObjs(new LambdaQueryWrapper<BizWithdraw>()
                        .select(BizWithdraw::getAmount)
                        .eq(BizWithdraw::getStatus, "PAID"))
                .stream().filter(v -> v != null)
                .map(v -> new BigDecimal(v.toString()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return Map.of("pending", pending, "pendingAmount", pendingAmount.setScale(2, RoundingMode.HALF_UP),
                "paid", paid, "paidAmount", paidAmount.setScale(2, RoundingMode.HALF_UP));
    }

    @Transactional
    public BizWithdraw pay(Long adminId, Long id) {
        BizWithdraw w = require(id);
        if (!"PENDING".equals(w.getStatus())) {
            throw BizException.conflict("该提现单当前状态不可打款：" + w.getStatus());
        }
        w.setStatus("PAID");
        w.setPaidAt(LocalDateTime.now());
        w.setRemark("已线下打款（操作人 " + adminId + "）");
        withdrawMapper.updateById(w);
        walletService.payOut(w.getUserId(), w.getAmount(), w.getId());
        return w;
    }

    @Transactional
    public BizWithdraw reject(Long adminId, Long id, String reason) {
        BizWithdraw w = require(id);
        if (!"PENDING".equals(w.getStatus())) {
            throw BizException.conflict("该提现单当前状态不可驳回：" + w.getStatus());
        }
        w.setStatus("REJECTED");
        w.setRemark(reason == null || reason.isBlank() ? "提现被驳回" : reason.trim());
        withdrawMapper.updateById(w);
        walletService.unfreeze(w.getUserId(), w.getAmount(), w.getId());
        return w;
    }

    private BizWithdraw require(Long id) {
        BizWithdraw w = withdrawMapper.selectById(id);
        if (w == null) {
            throw BizException.notFound("提现单不存在");
        }
        return w;
    }
}
