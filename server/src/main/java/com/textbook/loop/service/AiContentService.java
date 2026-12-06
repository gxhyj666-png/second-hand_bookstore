package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.SysContentAudit;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.SysContentAuditMapper;
import com.textbook.loop.common.PageResult;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 内容审查门面：AI 能力 provider 化（app.ai-provider=RULE / LLM）。
 *
 * <p>RULE 版用敏感词表分级：高危直接拒绝（REJECT），中危标记人工复核（REVIEW），
 * 其余 PASS。每次审查都落 sys_content_audit，后台可查、可复核。接真实模型时只替换
 * {@link #classify(String)}，业务调用方不变。</p>
 */
@Service
public class AiContentService {

    /** 高危：违法/灰产，直接拒绝发布 */
    private static final List<String> HIGH_RISK = List.of(
            "代考", "替考", "枪手", "办证", "假证", "赌博", "博彩", "色情", "裸聊",
            "毒品", "枪支", "刷单", "高利贷", "诈骗", "洗钱", "违禁品");
    /** 中危：疑似脱离平台交易，标记人工复核 */
    private static final List<String> MID_RISK = List.of(
            "私下转账", "先打款", "脱离平台", "加微信付款", "绕过平台", "定金直付");

    private final SysContentAuditMapper auditMapper;
    private final BizListingMapper listingMapper;
    private final AppProps props;

    public AiContentService(SysContentAuditMapper auditMapper, BizListingMapper listingMapper, AppProps props) {
        this.auditMapper = auditMapper;
        this.listingMapper = listingMapper;
        this.props = props;
    }

    public record AuditResult(String status, String riskLevel, String reason) {
    }

    /** 审查并落库；bizId 允许为 0（发布前审查），保存后由调用方回填也无妨。 */
    public AuditResult audit(String bizType, Long bizId, Long userId, String content) {
        AuditResult r = classify(content);
        SysContentAudit a = new SysContentAudit();
        a.setBizType(bizType);
        a.setBizId(bizId == null ? 0L : bizId);
        a.setUserId(userId == null ? 0L : userId);
        a.setContent(truncate(content, 500));
        a.setRiskLevel(r.riskLevel());
        a.setReason(r.reason());
        a.setStatus(r.status());
        a.setCreatedAt(LocalDateTime.now());
        auditMapper.insert(a);
        return r;
    }

    /** 只判不落库：发布前拒绝高危内容，避免先落一条 bizId=0 的重复审核记录。 */
    public void assertAllowed(String content) {
        AuditResult r = classify(content);
        if ("REJECT".equals(r.status())) {
            throw BizException.badRequest("内容含违规信息（" + r.reason() + "），请修改后再提交");
        }
    }

    /** 发布/编辑前调用：高危直接 40000，中危放行但留痕等人工复核。 */
    public void checkOrReject(String bizType, Long bizId, Long userId, String content) {
        AuditResult r = audit(bizType, bizId, userId, content);
        if ("REJECT".equals(r.status())) {
            throw BizException.badRequest("内容含违规信息（" + r.reason() + "），请修改后再提交");
        }
    }

    public AuditResult classify(String content) {
        String text = content == null ? "" : content;
        String provider = props.getAiProvider() == null ? "RULE" : props.getAiProvider().trim().toUpperCase();
        // LLM 通道预留给真实模型；未实现时按规则版兜底，避免线上直接不可用
        for (String w : HIGH_RISK) {
            if (text.contains(w)) {
                return new AuditResult("REJECT", "HIGH", "命中高危词：" + w);
            }
        }
        List<String> hits = new ArrayList<>();
        for (String w : MID_RISK) {
            if (text.contains(w)) {
                hits.add(w);
            }
        }
        if (!hits.isEmpty()) {
            return new AuditResult("REVIEW", "MID", "疑似风险词：" + String.join("、", hits));
        }
        return new AuditResult("PASS", "LOW", "");
    }

    public PageResult<SysContentAudit> list(String status, long page, long size) {
        LambdaQueryWrapper<SysContentAudit> q = new LambdaQueryWrapper<SysContentAudit>()
                .eq(status != null && !status.isBlank(), SysContentAudit::getStatus, status)
                .orderByDesc(SysContentAudit::getId);
        Page<SysContentAudit> p = auditMapper.selectPage(new Page<>(page, size), q);
        return new PageResult<>(p.getRecords(), p.getTotal(), page, size);
    }

    public void review(Long adminId, Long id, boolean approved, String reason) {
        SysContentAudit a = auditMapper.selectById(id);
        if (a == null) {
            throw BizException.notFound("审核记录不存在");
        }
        a.setStatus(approved ? "PASS" : "REJECT");
        a.setReason(approved ? "" : truncate(reason, 200));
        auditMapper.updateById(a);
        if (!approved && "LISTING".equals(a.getBizType()) && a.getBizId() > 0) {
            // 人工判违规：商品直接下架，避免只改审核表、前台还挂着
            BizListing listing = listingMapper.selectById(a.getBizId());
            if (listing != null) {
                listing.setStatus("REJECTED");
                listing.setRejectReason(truncate(reason, 200));
                listingMapper.updateById(listing);
            }
        }
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}

