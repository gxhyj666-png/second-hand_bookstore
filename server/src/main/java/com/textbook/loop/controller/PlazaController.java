package com.textbook.loop.controller;

import com.textbook.loop.common.ApiResponse;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.security.UserContext;
import com.textbook.loop.service.PlazaService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 校园广场（QQ 频道式）：公共频道 + 学校专属频道，支持加入频道、发动态、点赞、评论。 */
@RestController
@RequestMapping("/v1/plaza")
public class PlazaController {

    private final PlazaService plazaService;

    public PlazaController(PlazaService plazaService) {
        this.plazaService = plazaService;
    }

    public record PostReq(Long channelId, String content, List<String> images) {
    }

    public record CommentReq(String content, Long parentId) {
    }

    /** 我的频道：公共频道 + 自己学校的频道 + 已加入的频道（游客仅公共频道）。 */
    @GetMapping("/channels/mine")
    public ApiResponse<List<Map<String, Object>>> mineChannels() {
        return ApiResponse.ok(plazaService.mineChannels(UserContext.currentUserIdOrNull()));
    }

    /** 发现频道：全部已启用的学校频道。 */
    @GetMapping("/channels")
    public ApiResponse<List<Map<String, Object>>> channels() {
        return ApiResponse.ok(plazaService.discoverChannels(UserContext.currentUserIdOrNull()));
    }

    @PostMapping("/channels/{id}/follow")
    public ApiResponse<Map<String, Object>> follow(@PathVariable Long id) {
        return ApiResponse.ok(plazaService.follow(UserContext.requireUserId(), id));
    }

    @DeleteMapping("/channels/{id}/follow")
    public ApiResponse<Map<String, Object>> unfollow(@PathVariable Long id) {
        return ApiResponse.ok(plazaService.unfollow(UserContext.requireUserId(), id));
    }

    /** 动态分页：channelId 为空/公共频道 → 公共频道聚合流；否则为该学校频道动态。 */
    @GetMapping("/posts")
    public ApiResponse<PageResult<Map<String, Object>>> posts(@RequestParam(required = false) Long channelId,
                                                              @RequestParam(defaultValue = "1") long page,
                                                              @RequestParam(defaultValue = "10") long size) {
        return ApiResponse.ok(plazaService.posts(UserContext.currentUserIdOrNull(), channelId, page, size));
    }

    /** 动态详情：每次进入详情页累加一次浏览量。 */
    @GetMapping("/posts/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(plazaService.detail(UserContext.currentUserIdOrNull(), id));
    }

    @PostMapping("/posts")
    public ApiResponse<Map<String, Object>> publish(@RequestBody PostReq req) {
        Long userId = UserContext.requireUserId();
        return ApiResponse.ok(plazaService.publish(userId,
                req == null ? null : req.channelId(),
                req == null ? null : req.content(),
                req == null ? null : req.images()));
    }

    @DeleteMapping("/posts/{id}")
    public ApiResponse<Void> deletePost(@PathVariable Long id) {
        plazaService.deletePost(UserContext.requireUserId(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/posts/{id}/like")
    public ApiResponse<Map<String, Object>> like(@PathVariable Long id) {
        return ApiResponse.ok(plazaService.like(UserContext.requireUserId(), id));
    }

    @DeleteMapping("/posts/{id}/like")
    public ApiResponse<Map<String, Object>> unlike(@PathVariable Long id) {
        return ApiResponse.ok(plazaService.unlike(UserContext.requireUserId(), id));
    }

    /** 评论分页：一级评论分页返回，每条评论附带 replies 回复列表；当前用户隐藏过的评论不返回。 */
    @GetMapping("/posts/{id}/comments")
    public ApiResponse<PageResult<Map<String, Object>>> comments(@PathVariable Long id,
                                                                 @RequestParam(defaultValue = "1") long page,
                                                                 @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(plazaService.comments(UserContext.currentUserIdOrNull(), id, page, size));
    }

    /** 发表评论（parentId 为空）或回复某条评论（parentId 为目标评论 ID）。 */
    @PostMapping("/posts/{id}/comments")
    public ApiResponse<Map<String, Object>> comment(@PathVariable Long id, @RequestBody CommentReq req) {
        Long userId = UserContext.requireUserId();
        return ApiResponse.ok(plazaService.comment(userId, id,
                req == null ? null : req.content(),
                req == null ? null : req.parentId()));
    }

    @PostMapping("/posts/{id}/comments/{commentId}/like")
    public ApiResponse<Map<String, Object>> likeComment(@PathVariable Long id, @PathVariable Long commentId) {
        return ApiResponse.ok(plazaService.likeComment(UserContext.requireUserId(), id, commentId));
    }

    @DeleteMapping("/posts/{id}/comments/{commentId}/like")
    public ApiResponse<Map<String, Object>> unlikeComment(@PathVariable Long id, @PathVariable Long commentId) {
        return ApiResponse.ok(plazaService.unlikeComment(UserContext.requireUserId(), id, commentId));
    }

    /** 不看这条评论：仅对当前用户隐藏。 */
    @PostMapping("/posts/{id}/comments/{commentId}/hide")
    public ApiResponse<Map<String, Object>> hideComment(@PathVariable Long id, @PathVariable Long commentId) {
        return ApiResponse.ok(plazaService.hideComment(UserContext.requireUserId(), id, commentId));
    }
}
