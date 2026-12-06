package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizPromoNote;
import com.textbook.loop.mapper.BizPromoNoteMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** 推广手记：运营撰写 → 平台审核（APPROVED 才公开）→ 用户端展示。 */
@Service
public class PromoNoteService {

    private final BizPromoNoteMapper noteMapper;

    public PromoNoteService(BizPromoNoteMapper noteMapper) {
        this.noteMapper = noteMapper;
    }

    @Transactional
    public BizPromoNote create(Long operatorId, String title, String content, String coverUrl) {
        if (title == null || title.isBlank()) {
            throw BizException.badRequest("请填写手记标题");
        }
        if (content == null || content.isBlank()) {
            throw BizException.badRequest("请填写手记内容");
        }
        if (content.length() > 2000) {
            throw BizException.badRequest("手记内容不能超过 2000 字");
        }
        BizPromoNote n = new BizPromoNote();
        n.setOperatorId(operatorId);
        n.setTitle(title.trim());
        n.setContent(content.trim());
        n.setCoverUrl(coverUrl == null ? "" : coverUrl.trim());
        n.setStatus("PENDING");
        n.setRejectReason("");
        noteMapper.insert(n);
        return n;
    }

    @Transactional
    public BizPromoNote update(Long operatorId, Long id, String title, String content, String coverUrl) {
        BizPromoNote n = require(id);
        if (!n.getOperatorId().equals(operatorId)) {
            throw BizException.forbidden("只能编辑自己的手记");
        }
        if ("APPROVED".equals(n.getStatus())) {
            throw BizException.conflict("已通过审核的手记不能直接修改，请联系管理员下架");
        }
        if (title != null && !title.isBlank()) {
            n.setTitle(title.trim());
        }
        if (content != null && !content.isBlank()) {
            n.setContent(content.trim());
        }
        if (coverUrl != null) {
            n.setCoverUrl(coverUrl.trim());
        }
        n.setStatus("PENDING");
        n.setRejectReason("");
        noteMapper.updateById(n);
        return n;
    }

    @Transactional
    public void delete(Long operatorId, Long id) {
        BizPromoNote n = require(id);
        if (!n.getOperatorId().equals(operatorId)) {
            throw BizException.forbidden("只能删除自己的手记");
        }
        noteMapper.deleteById(id);
    }

    public PageResult<BizPromoNote> publicList(long page, long size) {
        Page<BizPromoNote> result = noteMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizPromoNote>()
                        .eq(BizPromoNote::getStatus, "APPROVED")
                        .orderByDesc(BizPromoNote::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    public PageResult<BizPromoNote> mine(Long operatorId, long page, long size) {
        Page<BizPromoNote> result = noteMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizPromoNote>()
                        .eq(BizPromoNote::getOperatorId, operatorId)
                        .orderByDesc(BizPromoNote::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    public PageResult<BizPromoNote> adminList(String status, long page, long size) {
        Page<BizPromoNote> result = noteMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizPromoNote>()
                        .eq(status != null && !status.isBlank(), BizPromoNote::getStatus, status)
                        .orderByDesc(BizPromoNote::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    @Transactional
    public BizPromoNote review(Long adminId, Long id, boolean approved, String reason) {
        BizPromoNote n = require(id);
        if (!"PENDING".equals(n.getStatus())) {
            throw BizException.conflict("该手记不在待审核状态：" + n.getStatus());
        }
        n.setStatus(approved ? "APPROVED" : "REJECTED");
        n.setRejectReason(approved ? "" : (reason == null || reason.isBlank() ? "内容不符合发布规范" : reason.trim()));
        noteMapper.updateById(n);
        return n;
    }

    public List<BizPromoNote> latest(int limit) {
        return noteMapper.selectList(new LambdaQueryWrapper<BizPromoNote>()
                .eq(BizPromoNote::getStatus, "APPROVED")
                .orderByDesc(BizPromoNote::getId)
                .last("limit " + Math.max(1, Math.min(limit, 20))));
    }

    private BizPromoNote require(Long id) {
        BizPromoNote n = noteMapper.selectById(id);
        if (n == null) {
            throw BizException.notFound("手记不存在");
        }
        return n;
    }
}
