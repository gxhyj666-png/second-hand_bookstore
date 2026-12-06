package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizPromoNote;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.PromoNoteService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 运营推广手记：运营写、平台审、公众看。 */
@RestController
@RequestMapping("/v1")
public class PromoNoteController {

    private final PromoNoteService promoNoteService;

    public PromoNoteController(PromoNoteService promoNoteService) {
        this.promoNoteService = promoNoteService;
    }

    public record NoteReq(String title, String content, String coverUrl) {
    }

    public record ReviewReq(Boolean approved, String reason) {
    }

    @GetMapping("/promo-notes")
    public ApiResponse<PageResult<BizPromoNote>> publicList(@RequestParam(defaultValue = "1") long page,
                                                            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(promoNoteService.publicList(page, size));
    }

    @GetMapping("/promo-notes/latest")
    public ApiResponse<List<BizPromoNote>> latest(@RequestParam(defaultValue = "3") int limit) {
        return ApiResponse.ok(promoNoteService.latest(limit));
    }

    @GetMapping("/promo-notes/mine")
    public ApiResponse<PageResult<BizPromoNote>> mine(@RequestParam(defaultValue = "1") long page,
                                                      @RequestParam(defaultValue = "20") long size) {
        UserContext.requireOperator();
        return ApiResponse.ok(promoNoteService.mine(UserContext.requireUserId(), page, size));
    }

    @PostMapping("/promo-notes")
    public ApiResponse<BizPromoNote> create(@RequestBody NoteReq req) {
        UserContext.requireOperator();
        return ApiResponse.ok(promoNoteService.create(UserContext.requireUserId(), req.title(), req.content(),
                req.coverUrl()));
    }

    @PutMapping("/promo-notes/{id}")
    public ApiResponse<BizPromoNote> update(@PathVariable Long id, @RequestBody NoteReq req) {
        UserContext.requireOperator();
        return ApiResponse.ok(promoNoteService.update(UserContext.requireUserId(), id, req.title(), req.content(),
                req.coverUrl()));
    }

    @DeleteMapping("/promo-notes/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        UserContext.requireOperator();
        promoNoteService.delete(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/admin/promo-notes")
    public ApiResponse<PageResult<BizPromoNote>> adminList(@RequestParam(required = false) String status,
                                                           @RequestParam(defaultValue = "1") long page,
                                                           @RequestParam(defaultValue = "20") long size) {
        UserContext.requireAdmin();
        return ApiResponse.ok(promoNoteService.adminList(status, page, size));
    }

    @PostMapping("/admin/promo-notes/{id}/review")
    public ApiResponse<BizPromoNote> review(@PathVariable Long id, @RequestBody ReviewReq req) {
        UserContext.requireAdmin();
        return ApiResponse.ok(promoNoteService.review(UserContext.requireUserId(), id,
                req != null && Boolean.TRUE.equals(req.approved()), req == null ? null : req.reason()));
    }
}
