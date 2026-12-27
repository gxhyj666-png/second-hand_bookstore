package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizChannel;
import com.textbook.loop.domain.BizChannelFollow;
import com.textbook.loop.domain.BizChannelPost;
import com.textbook.loop.domain.BizChannelPostComment;
import com.textbook.loop.domain.BizChannelPostCommentHide;
import com.textbook.loop.domain.BizChannelPostCommentLike;
import com.textbook.loop.domain.BizChannelPostLike;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizChannelFollowMapper;
import com.textbook.loop.mapper.BizChannelMapper;
import com.textbook.loop.mapper.BizChannelPostCommentHideMapper;
import com.textbook.loop.mapper.BizChannelPostCommentLikeMapper;
import com.textbook.loop.mapper.BizChannelPostCommentMapper;
import com.textbook.loop.mapper.BizChannelPostLikeMapper;
import com.textbook.loop.mapper.BizChannelPostMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 校园广场（类似 QQ 频道）：公共频道 + 每所已录入学校自动拥有的学校频道。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>公共频道（school_id=0）聚合「其他学校频道」近 30 天有点赞/评论的优质动态；</li>
 *   <li>每个用户默认拥有公共频道 + 自己学校的频道（账号 school_id 决定，自动、不可退出），
 *       还可手动加入其他已启用的学校频道；</li>
 *   <li>学校频道只允许本校用户或已加入该频道的用户发布；公共频道不能直接发布。</li>
 * </ul>
 */
@Service
public class PlazaService {

    /** 公共频道聚合动态的时间窗口（天）。 */
    private static final int PUBLIC_FEED_DAYS = 30;
    private static final int MAX_POST_CONTENT = 500;
    private static final int MAX_COMMENT_CONTENT = 300;
    private static final int MAX_IMAGES = 9;
    private static final int MAX_PAGE_SIZE = 50;

    private final BizChannelMapper channelMapper;
    private final BizChannelPostMapper postMapper;
    private final BizChannelFollowMapper followMapper;
    private final BizChannelPostLikeMapper likeMapper;
    private final BizChannelPostCommentMapper commentMapper;
    private final BizChannelPostCommentLikeMapper commentLikeMapper;
    private final BizChannelPostCommentHideMapper commentHideMapper;
    private final SysSchoolMapper schoolMapper;
    private final SysUserMapper userMapper;
    private final AiContentService aiContentService;

    public PlazaService(BizChannelMapper channelMapper, BizChannelPostMapper postMapper,
                        BizChannelFollowMapper followMapper, BizChannelPostLikeMapper likeMapper,
                        BizChannelPostCommentMapper commentMapper,
                        BizChannelPostCommentLikeMapper commentLikeMapper,
                        BizChannelPostCommentHideMapper commentHideMapper,
                        SysSchoolMapper schoolMapper, SysUserMapper userMapper,
                        AiContentService aiContentService) {
        this.channelMapper = channelMapper;
        this.postMapper = postMapper;
        this.followMapper = followMapper;
        this.likeMapper = likeMapper;
        this.commentMapper = commentMapper;
        this.commentLikeMapper = commentLikeMapper;
        this.commentHideMapper = commentHideMapper;
        this.schoolMapper = schoolMapper;
        this.userMapper = userMapper;
        this.aiContentService = aiContentService;
    }

    // ------------------------------------------------------------------ 频道与学校同步

    /** 公共频道（school_id=0），不存在时懒创建。 */
    public BizChannel publicChannel() {
        BizChannel c = channelMapper.selectOne(new LambdaQueryWrapper<BizChannel>()
                .eq(BizChannel::getSchoolId, 0L)
                .last("limit 1"));
        if (c != null) {
            return c;
        }
        c = new BizChannel();
        c.setSchoolId(0L);
        c.setName("公共频道");
        c.setType("PUBLIC");
        c.setIntro("聚合各校频道的近期优质内容");
        c.setStatus("ENABLED");
        c.setSortNo(0);
        try {
            channelMapper.insert(c);
        } catch (DuplicateKeyException e) {
            c = channelMapper.selectOne(new LambdaQueryWrapper<BizChannel>()
                    .eq(BizChannel::getSchoolId, 0L)
                    .last("limit 1"));
        }
        return c;
    }

    /** 为所有已录入学校补齐学校频道，并同步改名/启停；被删学校的频道置 DISABLED。 */
    public void syncAllSchoolChannels() {
        publicChannel();
        List<SysSchool> schools = schoolMapper.selectList(new LambdaQueryWrapper<>());
        List<BizChannel> channels = channelMapper.selectList(new LambdaQueryWrapper<BizChannel>()
                .gt(BizChannel::getSchoolId, 0L));
        Map<Long, BizChannel> bySchool = new HashMap<>();
        for (BizChannel c : channels) {
            bySchool.put(c.getSchoolId(), c);
        }
        Set<Long> alive = new HashSet<>();
        for (SysSchool s : schools) {
            if (s.getId() == null) {
                continue;
            }
            alive.add(s.getId());
            String name = safeName(s.getName());
            String status = "ENABLED".equals(s.getStatus()) ? "ENABLED" : "DISABLED";
            BizChannel c = bySchool.get(s.getId());
            if (c == null) {
                BizChannel n = new BizChannel();
                n.setSchoolId(s.getId());
                n.setName(name);
                n.setType("SCHOOL");
                n.setIntro(trimTo(name + "的校园频道，分享学习与校园生活", 255));
                n.setStatus(status);
                n.setSortNo(0);
                try {
                    channelMapper.insert(n);
                } catch (DuplicateKeyException ignore) {
                    // 并发建频道，唯一键兜底
                }
            } else if (!Objects.equals(c.getName(), name) || !Objects.equals(c.getStatus(), status)) {
                c.setName(name);
                c.setStatus(status);
                channelMapper.updateById(c);
            }
        }
        for (BizChannel c : channels) {
            if (!alive.contains(c.getSchoolId()) && !"DISABLED".equals(c.getStatus())) {
                c.setStatus("DISABLED");
                channelMapper.updateById(c);
            }
        }
    }

    /** 学校新增/编辑时同步其专属频道（命名 = 学校名，状态跟随学校启停）。 */
    public BizChannel syncSchoolChannel(SysSchool s) {
        if (s == null || s.getId() == null) {
            return null;
        }
        String name = safeName(s.getName());
        String status = "ENABLED".equals(s.getStatus()) ? "ENABLED" : "DISABLED";
        BizChannel c = channelMapper.selectOne(new LambdaQueryWrapper<BizChannel>()
                .eq(BizChannel::getSchoolId, s.getId())
                .last("limit 1"));
        if (c == null) {
            c = new BizChannel();
            c.setSchoolId(s.getId());
            c.setName(name);
            c.setType("SCHOOL");
            c.setIntro(trimTo(name + "的校园频道，分享学习与校园生活", 255));
            c.setStatus(status);
            c.setSortNo(0);
            try {
                channelMapper.insert(c);
            } catch (DuplicateKeyException e) {
                c = channelMapper.selectOne(new LambdaQueryWrapper<BizChannel>()
                        .eq(BizChannel::getSchoolId, s.getId())
                        .last("limit 1"));
            }
            return c;
        }
        if (!Objects.equals(c.getName(), name) || !Objects.equals(c.getStatus(), status)) {
            c.setName(name);
            c.setStatus(status);
            channelMapper.updateById(c);
        }
        return c;
    }

    /** 学校被删除时停用其频道（保留历史动态）。 */
    public void disableSchoolChannel(Long schoolId) {
        if (schoolId == null) {
            return;
        }
        BizChannel c = channelMapper.selectOne(new LambdaQueryWrapper<BizChannel>()
                .eq(BizChannel::getSchoolId, schoolId)
                .last("limit 1"));
        if (c != null && !"DISABLED".equals(c.getStatus())) {
            c.setStatus("DISABLED");
            channelMapper.updateById(c);
        }
    }

    // ------------------------------------------------------------------ 频道列表 / 加入 / 退出

    /** 我的频道：公共频道 + 自己学校的频道 + 已加入的其他频道（游客只有公共频道）。 */
    public List<Map<String, Object>> mineChannels(Long userId) {
        syncAllSchoolChannels();
        BizChannel pub = publicChannel();
        List<BizChannel> list = new ArrayList<>();
        list.add(pub);
        Set<Long> added = new HashSet<>();
        added.add(pub.getId());
        SysUser user = userId == null ? null : userMapper.selectById(userId);
        Long schoolId = user == null ? null : user.getSchoolId();
        if (schoolId != null && schoolId > 0) {
            BizChannel own = channelMapper.selectOne(new LambdaQueryWrapper<BizChannel>()
                    .eq(BizChannel::getSchoolId, schoolId)
                    .eq(BizChannel::getStatus, "ENABLED")
                    .last("limit 1"));
            if (own != null && added.add(own.getId())) {
                list.add(own);
            }
        }
        if (userId != null) {
            List<BizChannelFollow> follows = followMapper.selectList(new LambdaQueryWrapper<BizChannelFollow>()
                    .eq(BizChannelFollow::getUserId, userId)
                    .orderByAsc(BizChannelFollow::getId));
            List<Long> ids = follows.stream().map(BizChannelFollow::getChannelId)
                    .filter(id -> id != null && !added.contains(id)).distinct().toList();
            if (!ids.isEmpty()) {
                Map<Long, BizChannel> map = channelMapper.selectBatchIds(ids).stream()
                        .collect(Collectors.toMap(BizChannel::getId, x -> x));
                for (Long id : ids) {
                    BizChannel c = map.get(id);
                    if (c != null && "ENABLED".equals(c.getStatus()) && added.add(id)) {
                        list.add(c);
                    }
                }
            }
        }
        return channelViews(list, userId);
    }

    /** 发现频道：所有已启用的学校频道（不含公共频道），带 own/followed 标记。 */
    public List<Map<String, Object>> discoverChannels(Long userId) {
        syncAllSchoolChannels();
        List<BizChannel> list = channelMapper.selectList(new LambdaQueryWrapper<BizChannel>()
                .eq(BizChannel::getType, "SCHOOL")
                .eq(BizChannel::getStatus, "ENABLED")
                .orderByAsc(BizChannel::getSortNo)
                .orderByAsc(BizChannel::getId));
        return channelViews(list, userId);
    }

    @Transactional
    public Map<String, Object> follow(Long userId, Long channelId) {
        BizChannel ch = requireEnabledChannel(channelId);
        if ("PUBLIC".equals(ch.getType())) {
            throw BizException.conflict("公共频道默认展示，无需加入");
        }
        SysUser user = userMapper.selectById(userId);
        if (user != null && user.getSchoolId() != null && user.getSchoolId() > 0
                && user.getSchoolId().equals(ch.getSchoolId())) {
            throw BizException.conflict("自己学校的频道默认已加入");
        }
        long exists = followMapper.selectCount(new LambdaQueryWrapper<BizChannelFollow>()
                .eq(BizChannelFollow::getUserId, userId)
                .eq(BizChannelFollow::getChannelId, ch.getId()));
        if (exists > 0) {
            throw BizException.conflict("已加入该频道");
        }
        BizChannelFollow f = new BizChannelFollow();
        f.setUserId(userId);
        f.setChannelId(ch.getId());
        try {
            followMapper.insert(f);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("已加入该频道");
        }
        return channelViews(List.of(ch), userId).get(0);
    }

    @Transactional
    public Map<String, Object> unfollow(Long userId, Long channelId) {
        BizChannel ch = requireEnabledChannel(channelId);
        if ("PUBLIC".equals(ch.getType())) {
            throw BizException.conflict("公共频道默认展示，不能退出");
        }
        SysUser user = userMapper.selectById(userId);
        if (user != null && user.getSchoolId() != null && user.getSchoolId() > 0
                && user.getSchoolId().equals(ch.getSchoolId())) {
            throw BizException.conflict("自己学校的频道默认已加入，不能退出");
        }
        int deleted = followMapper.delete(new LambdaQueryWrapper<BizChannelFollow>()
                .eq(BizChannelFollow::getUserId, userId)
                .eq(BizChannelFollow::getChannelId, ch.getId()));
        if (deleted == 0) {
            throw BizException.notFound("尚未加入该频道");
        }
        return channelViews(List.of(ch), userId).get(0);
    }

    // ------------------------------------------------------------------ 动态列表与发布

    /**
     * 动态分页：channelId 为空或指向公共频道 → 公共聚合流（其他学校近 30 天有点赞/评论的优质动态，
     * 按 like*3+comment*2 再按时间倒序）；否则为该学校频道的全部动态（时间倒序）。
     */
    public PageResult<Map<String, Object>> posts(Long userId, Long channelId, long page, long size) {
        syncAllSchoolChannels();
        long p = Math.max(1, page);
        long s = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        BizChannel publicCh = publicChannel();
        BizChannel target = null;
        if (channelId != null && channelId > 0 && !channelId.equals(publicCh.getId())) {
            target = channelMapper.selectById(channelId);
            if (target == null || !"ENABLED".equals(target.getStatus())) {
                throw BizException.notFound("频道不存在或已停用");
            }
        }
        Page<BizChannelPost> pg;
        if (target == null) {
            Long userSchoolId = null;
            if (userId != null) {
                SysUser u = userMapper.selectById(userId);
                if (u != null) {
                    userSchoolId = u.getSchoolId();
                }
            }
            List<BizChannel> schoolChannels = channelMapper.selectList(new LambdaQueryWrapper<BizChannel>()
                    .eq(BizChannel::getType, "SCHOOL")
                    .eq(BizChannel::getStatus, "ENABLED")
                    .gt(BizChannel::getSchoolId, 0L));
            List<Long> ids = new ArrayList<>();
            final Long us = userSchoolId;
            for (BizChannel c : schoolChannels) {
                if (us != null && us > 0 && us.equals(c.getSchoolId())) {
                    continue;
                }
                ids.add(c.getId());
            }
            if (ids.isEmpty()) {
                return new PageResult<>(Collections.emptyList(), 0, p, s);
            }
            QueryWrapper<BizChannelPost> qw = new QueryWrapper<>();
            qw.eq("status", "PUBLISHED")
                    .in("channel_id", ids)
                    .ge("created_at", LocalDateTime.now().minusDays(PUBLIC_FEED_DAYS))
                    .apply("(like_count + comment_count) > 0")
                    .orderByDesc("(like_count * 3 + comment_count * 2)", "created_at", "id");
            pg = postMapper.selectPage(new Page<>(p, s), qw);
        } else {
            LambdaQueryWrapper<BizChannelPost> qw = new LambdaQueryWrapper<BizChannelPost>()
                    .eq(BizChannelPost::getChannelId, target.getId())
                    .eq(BizChannelPost::getStatus, "PUBLISHED")
                    .orderByDesc(BizChannelPost::getCreatedAt)
                    .orderByDesc(BizChannelPost::getId);
            pg = postMapper.selectPage(new Page<>(p, s), qw);
        }
        List<Map<String, Object>> views = toPostViews(pg.getRecords(), userId);
        return new PageResult<>(views, pg.getTotal(), pg.getCurrent(), pg.getSize());
    }

    /** 动态详情：每次请求累加一次浏览量（view_count + 1），返回与列表一致的结构。 */
    @Transactional
    public Map<String, Object> detail(Long userId, Long postId) {
        requirePost(postId);
        postMapper.update(null, new LambdaUpdateWrapper<BizChannelPost>()
                .eq(BizChannelPost::getId, postId)
                .setSql("view_count = view_count + 1"));
        BizChannelPost p = requirePost(postId);
        return toPostViews(List.of(p), userId).get(0);
    }

    @Transactional
    public Map<String, Object> publish(Long userId, Long channelId, String content, List<String> images) {
        if (channelId == null || channelId <= 0) {
            throw BizException.badRequest("请选择要发布到的频道");
        }
        BizChannel ch = requireEnabledChannel(channelId);
        if ("PUBLIC".equals(ch.getType())) {
            throw BizException.badRequest("公共频道仅展示各校优质内容，请先切换到学校频道发布");
        }
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.unauthorized("请先登录");
        }
        boolean own = user.getSchoolId() != null && user.getSchoolId() > 0
                && user.getSchoolId().equals(ch.getSchoolId());
        if (!own) {
            long followed = followMapper.selectCount(new LambdaQueryWrapper<BizChannelFollow>()
                    .eq(BizChannelFollow::getUserId, userId)
                    .eq(BizChannelFollow::getChannelId, ch.getId()));
            if (followed == 0) {
                throw BizException.forbidden("请先加入该频道再发布");
            }
        }
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw BizException.badRequest("动态内容不能为空");
        }
        if (text.length() > MAX_POST_CONTENT) {
            throw BizException.badRequest("动态内容不能超过 " + MAX_POST_CONTENT + " 字");
        }
        String imgStr = normalizeImages(images);
        aiContentService.assertAllowed(text);
        BizChannelPost post = new BizChannelPost();
        post.setChannelId(ch.getId());
        post.setAuthorId(userId);
        post.setContent(text);
        post.setImages(imgStr);
        post.setViewCount(0);
        post.setLikeCount(0);
        post.setCommentCount(0);
        post.setStatus("PUBLISHED");
        postMapper.insert(post);
        aiContentService.audit("CHANNEL_POST", post.getId(), userId, text);
        return toPostViews(List.of(post), userId).get(0);
    }

    @Transactional
    public void deletePost(Long userId, Long postId) {
        BizChannelPost p = postId == null ? null : postMapper.selectById(postId);
        if (p == null || !"PUBLISHED".equals(p.getStatus())) {
            throw BizException.notFound("动态不存在或已删除");
        }
        if (!Objects.equals(p.getAuthorId(), userId)) {
            throw BizException.forbidden("只能删除自己的动态");
        }
        p.setStatus("DELETED");
        postMapper.updateById(p);
    }

    // ------------------------------------------------------------------ 点赞 / 评论

    @Transactional
    public Map<String, Object> like(Long userId, Long postId) {
        requirePost(postId);
        boolean inserted = false;
        try {
            BizChannelPostLike l = new BizChannelPostLike();
            l.setPostId(postId);
            l.setUserId(userId);
            likeMapper.insert(l);
            inserted = true;
        } catch (DuplicateKeyException e) {
            // 幂等：已经点过赞，不重复计数
        }
        if (inserted) {
            postMapper.update(null, new LambdaUpdateWrapper<BizChannelPost>()
                    .eq(BizChannelPost::getId, postId)
                    .setSql("like_count = like_count + 1"));
        }
        return likeState(userId, postId);
    }

    @Transactional
    public Map<String, Object> unlike(Long userId, Long postId) {
        requirePost(postId);
        int n = likeMapper.delete(new LambdaQueryWrapper<BizChannelPostLike>()
                .eq(BizChannelPostLike::getPostId, postId)
                .eq(BizChannelPostLike::getUserId, userId));
        if (n > 0) {
            postMapper.update(null, new LambdaUpdateWrapper<BizChannelPost>()
                    .eq(BizChannelPost::getId, postId)
                    .setSql("like_count = case when like_count > 0 then like_count - 1 else 0 end"));
        }
        return likeState(userId, postId);
    }

    /**
     * 评论分页：只分页一级评论（parent_id=0），每条一级评论挂载该楼下的全部回复；
     * 当前登录用户隐藏（不看）过的评论不返回，游客不过滤。
     */
    public PageResult<Map<String, Object>> comments(Long userId, Long postId, long page, long size) {
        requirePost(postId);
        long p = Math.max(1, page);
        long s = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Set<Long> hiddenIds = hiddenCommentIds(userId);
        LambdaQueryWrapper<BizChannelPostComment> rootWrapper = new LambdaQueryWrapper<BizChannelPostComment>()
                .eq(BizChannelPostComment::getPostId, postId)
                .eq(BizChannelPostComment::getParentId, 0L)
                .orderByAsc(BizChannelPostComment::getCreatedAt)
                .orderByAsc(BizChannelPostComment::getId);
        if (!hiddenIds.isEmpty()) {
            rootWrapper.notIn(BizChannelPostComment::getId, hiddenIds);
        }
        Page<BizChannelPostComment> pg = commentMapper.selectPage(new Page<>(p, s), rootWrapper);
        List<BizChannelPostComment> roots = pg.getRecords();
        List<Map<String, Object>> rows = toCommentViews(roots, userId);
        Map<Long, Map<String, Object>> rootViews = new HashMap<>();
        for (Map<String, Object> m : rows) {
            m.put("replies", new ArrayList<Map<String, Object>>());
            m.put("replyCount", 0);
            rootViews.put((Long) m.get("id"), m);
        }
        if (!roots.isEmpty()) {
            List<Long> rootIds = roots.stream().map(BizChannelPostComment::getId).toList();
            List<BizChannelPostComment> replyList = commentMapper.selectList(
                    new LambdaQueryWrapper<BizChannelPostComment>()
                            .eq(BizChannelPostComment::getPostId, postId)
                            .in(BizChannelPostComment::getParentId, rootIds)
                            .orderByAsc(BizChannelPostComment::getCreatedAt)
                            .orderByAsc(BizChannelPostComment::getId));
            if (!hiddenIds.isEmpty()) {
                replyList = replyList.stream().filter(r -> !hiddenIds.contains(r.getId())).toList();
            }
            Map<Long, List<BizChannelPostComment>> byParent = replyList.stream()
                    .collect(Collectors.groupingBy(BizChannelPostComment::getParentId,
                            LinkedHashMap::new, Collectors.toList()));
            for (Map.Entry<Long, List<BizChannelPostComment>> e : byParent.entrySet()) {
                Map<String, Object> rootView = rootViews.get(e.getKey());
                if (rootView == null) {
                    continue;
                }
                List<Map<String, Object>> replyViews = toCommentViews(e.getValue(), userId);
                rootView.put("replies", replyViews);
                rootView.put("replyCount", replyViews.size());
            }
        }
        return new PageResult<>(rows, pg.getTotal(), pg.getCurrent(), pg.getSize());
    }

    /**
     * 发表评论或回复。targetCommentId 为空/0 表示对动态发一级评论；
     * 指向一级评论时在其楼下回复（replyToUserId=0）；指向回复时挂到同一根评论下并记录被回复者。
     */
    @Transactional
    public Map<String, Object> comment(Long userId, Long postId, String content, Long targetCommentId) {
        requirePost(postId);
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw BizException.badRequest("评论内容不能为空");
        }
        if (text.length() > MAX_COMMENT_CONTENT) {
            throw BizException.badRequest("评论内容不能超过 " + MAX_COMMENT_CONTENT + " 字");
        }
        long parentId = 0L;
        long replyToUserId = 0L;
        if (targetCommentId != null && targetCommentId > 0) {
            BizChannelPostComment target = requireComment(postId, targetCommentId);
            long targetParent = target.getParentId() == null ? 0L : target.getParentId();
            if (targetParent > 0) {
                parentId = targetParent;
                replyToUserId = target.getUserId() == null ? 0L : target.getUserId();
            } else {
                parentId = target.getId();
            }
        }
        aiContentService.assertAllowed(text);
        BizChannelPostComment c = new BizChannelPostComment();
        c.setPostId(postId);
        c.setUserId(userId);
        c.setContent(text);
        c.setParentId(parentId);
        c.setReplyToUserId(replyToUserId);
        c.setLikeCount(0);
        commentMapper.insert(c);
        postMapper.update(null, new LambdaUpdateWrapper<BizChannelPost>()
                .eq(BizChannelPost::getId, postId)
                .setSql("comment_count = comment_count + 1"));
        aiContentService.audit("CHANNEL_COMMENT", c.getId(), userId, text);
        return toCommentViews(List.of(c), userId).get(0);
    }

    @Transactional
    public Map<String, Object> likeComment(Long userId, Long postId, Long commentId) {
        requirePost(postId);
        requireComment(postId, commentId);
        boolean inserted = false;
        try {
            BizChannelPostCommentLike l = new BizChannelPostCommentLike();
            l.setCommentId(commentId);
            l.setUserId(userId);
            commentLikeMapper.insert(l);
            inserted = true;
        } catch (DuplicateKeyException e) {
            // 幂等：已经点过赞，不重复计数
        }
        if (inserted) {
            commentMapper.update(null, new LambdaUpdateWrapper<BizChannelPostComment>()
                    .eq(BizChannelPostComment::getId, commentId)
                    .setSql("like_count = like_count + 1"));
        }
        return commentLikeState(userId, commentId);
    }

    @Transactional
    public Map<String, Object> unlikeComment(Long userId, Long postId, Long commentId) {
        requirePost(postId);
        requireComment(postId, commentId);
        int n = commentLikeMapper.delete(new LambdaQueryWrapper<BizChannelPostCommentLike>()
                .eq(BizChannelPostCommentLike::getCommentId, commentId)
                .eq(BizChannelPostCommentLike::getUserId, userId));
        if (n > 0) {
            commentMapper.update(null, new LambdaUpdateWrapper<BizChannelPostComment>()
                    .eq(BizChannelPostComment::getId, commentId)
                    .setSql("like_count = case when like_count > 0 then like_count - 1 else 0 end"));
        }
        return commentLikeState(userId, commentId);
    }

    /** 不看这条评论：仅对当前用户隐藏（幂等），不影响其他用户。 */
    @Transactional
    public Map<String, Object> hideComment(Long userId, Long postId, Long commentId) {
        requirePost(postId);
        requireComment(postId, commentId);
        try {
            BizChannelPostCommentHide h = new BizChannelPostCommentHide();
            h.setCommentId(commentId);
            h.setUserId(userId);
            commentHideMapper.insert(h);
        } catch (DuplicateKeyException e) {
            // 幂等：已经隐藏过
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("commentId", commentId);
        m.put("hidden", true);
        return m;
    }

    // ------------------------------------------------------------------ 内部工具

    private BizChannel requireEnabledChannel(Long channelId) {
        BizChannel ch = channelId == null ? null : channelMapper.selectById(channelId);
        if (ch == null || !"ENABLED".equals(ch.getStatus())) {
            throw BizException.notFound("频道不存在或已停用");
        }
        return ch;
    }

    private BizChannelPost requirePost(Long postId) {
        BizChannelPost p = postId == null ? null : postMapper.selectById(postId);
        if (p == null || !"PUBLISHED".equals(p.getStatus())) {
            throw BizException.notFound("动态不存在或已删除");
        }
        return p;
    }

    private BizChannelPostComment requireComment(Long postId, Long commentId) {
        BizChannelPostComment c = commentId == null ? null : commentMapper.selectById(commentId);
        if (c == null || !Objects.equals(c.getPostId(), postId)) {
            throw BizException.notFound("评论不存在或已删除");
        }
        return c;
    }

    private Set<Long> hiddenCommentIds(Long userId) {
        if (userId == null) {
            return Set.of();
        }
        return commentHideMapper.selectList(new LambdaQueryWrapper<BizChannelPostCommentHide>()
                        .eq(BizChannelPostCommentHide::getUserId, userId))
                .stream().map(BizChannelPostCommentHide::getCommentId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private Map<String, Object> commentLikeState(Long userId, Long commentId) {
        BizChannelPostComment c = commentMapper.selectById(commentId);
        long liked = commentLikeMapper.selectCount(new LambdaQueryWrapper<BizChannelPostCommentLike>()
                .eq(BizChannelPostCommentLike::getCommentId, commentId)
                .eq(BizChannelPostCommentLike::getUserId, userId));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("commentId", commentId);
        m.put("liked", liked > 0);
        m.put("likeCount", c == null || c.getLikeCount() == null ? 0 : c.getLikeCount());
        return m;
    }

    private Map<String, Object> likeState(Long userId, Long postId) {
        BizChannelPost p = postMapper.selectById(postId);
        long liked = likeMapper.selectCount(new LambdaQueryWrapper<BizChannelPostLike>()
                .eq(BizChannelPostLike::getPostId, postId)
                .eq(BizChannelPostLike::getUserId, userId));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("postId", postId);
        m.put("liked", liked > 0);
        m.put("likeCount", p == null || p.getLikeCount() == null ? 0 : p.getLikeCount());
        return m;
    }

    private List<Map<String, Object>> channelViews(List<BizChannel> channels, Long userId) {
        if (channels == null || channels.isEmpty()) {
            return List.of();
        }
        List<Long> ids = channels.stream().map(BizChannel::getId).filter(Objects::nonNull).toList();
        Long userSchoolId = null;
        Set<Long> followedIds = new HashSet<>();
        if (userId != null) {
            SysUser u = userMapper.selectById(userId);
            if (u != null) {
                userSchoolId = u.getSchoolId();
            }
            List<BizChannelFollow> follows = followMapper.selectList(new LambdaQueryWrapper<BizChannelFollow>()
                    .eq(BizChannelFollow::getUserId, userId));
            for (BizChannelFollow f : follows) {
                followedIds.add(f.getChannelId());
            }
        }
        Set<Long> schoolIds = channels.stream().map(BizChannel::getSchoolId)
                .filter(x -> x != null && x > 0).collect(Collectors.toSet());
        Map<Long, SysSchool> schoolMap = schoolIds.isEmpty() ? Map.of()
                : schoolMapper.selectBatchIds(schoolIds).stream()
                .collect(Collectors.toMap(SysSchool::getId, x -> x));
        Map<Long, Integer> postCount = new HashMap<>();
        Map<Long, LocalDateTime> lastPost = new HashMap<>();
        if (!ids.isEmpty()) {
            List<BizChannelPost> stats = postMapper.selectList(new LambdaQueryWrapper<BizChannelPost>()
                    .select(BizChannelPost::getChannelId, BizChannelPost::getCreatedAt)
                    .eq(BizChannelPost::getStatus, "PUBLISHED")
                    .in(BizChannelPost::getChannelId, ids));
            for (BizChannelPost p : stats) {
                if (p.getChannelId() == null) {
                    continue;
                }
                postCount.merge(p.getChannelId(), 1, Integer::sum);
                LocalDateTime t = p.getCreatedAt();
                if (t != null && (lastPost.get(p.getChannelId()) == null
                        || lastPost.get(p.getChannelId()).isBefore(t))) {
                    lastPost.put(p.getChannelId(), t);
                }
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        final Long us = userSchoolId;
        for (BizChannel c : channels) {
            boolean isSchool = "SCHOOL".equals(c.getType());
            boolean own = isSchool && us != null && us > 0 && us.equals(c.getSchoolId());
            boolean followed = own || followedIds.contains(c.getId());
            boolean canPost = isSchool && "ENABLED".equals(c.getStatus()) && followed;
            SysSchool sc = c.getSchoolId() != null && c.getSchoolId() > 0 ? schoolMap.get(c.getSchoolId()) : null;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("schoolId", c.getSchoolId() == null ? 0L : c.getSchoolId());
            m.put("name", c.getName());
            m.put("type", c.getType());
            m.put("intro", c.getIntro() == null ? "" : c.getIntro());
            m.put("status", c.getStatus());
            m.put("sortNo", c.getSortNo() == null ? 0 : c.getSortNo());
            m.put("schoolName", sc == null ? "" : nz(sc.getName()));
            m.put("city", sc == null ? "" : nz(sc.getCity()));
            m.put("province", sc == null ? "" : nz(sc.getProvince()));
            m.put("district", sc == null ? "" : nz(sc.getDistrict()));
            m.put("own", own);
            m.put("followed", followed);
            m.put("canPost", canPost);
            m.put("postCount", postCount.getOrDefault(c.getId(), 0));
            m.put("lastPostAt", lastPost.get(c.getId()));
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> toPostViews(List<BizChannelPost> posts, Long userId) {
        if (posts == null || posts.isEmpty()) {
            return List.of();
        }
        Set<Long> authorIds = posts.stream().map(BizChannelPost::getAuthorId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> channelIds = posts.stream().map(BizChannelPost::getChannelId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, SysUser> users = authorIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(authorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, x -> x));
        Map<Long, BizChannel> channels = channelIds.isEmpty() ? Map.of()
                : channelMapper.selectBatchIds(channelIds).stream()
                .collect(Collectors.toMap(BizChannel::getId, x -> x));
        Set<Long> schoolIds = channels.values().stream().map(BizChannel::getSchoolId)
                .filter(x -> x != null && x > 0).collect(Collectors.toSet());
        Map<Long, SysSchool> schools = schoolIds.isEmpty() ? Map.of()
                : schoolMapper.selectBatchIds(schoolIds).stream()
                .collect(Collectors.toMap(SysSchool::getId, x -> x));
        Set<Long> likedIds = new HashSet<>();
        if (userId != null) {
            List<Long> postIds = posts.stream().map(BizChannelPost::getId).toList();
            List<BizChannelPostLike> likes = likeMapper.selectList(new LambdaQueryWrapper<BizChannelPostLike>()
                    .eq(BizChannelPostLike::getUserId, userId)
                    .in(BizChannelPostLike::getPostId, postIds));
            for (BizChannelPostLike l : likes) {
                likedIds.add(l.getPostId());
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizChannelPost p : posts) {
            BizChannel ch = channels.get(p.getChannelId());
            SysSchool sc = ch == null ? null : schools.get(ch.getSchoolId());
            SysUser au = users.get(p.getAuthorId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("channelId", p.getChannelId());
            m.put("channelName", ch == null ? "" : nz(ch.getName()));
            m.put("channelType", ch == null ? "" : nz(ch.getType()));
            m.put("channelSchoolId", ch == null || ch.getSchoolId() == null ? 0L : ch.getSchoolId());
            m.put("schoolName", sc == null ? "" : nz(sc.getName()));
            m.put("authorId", p.getAuthorId());
            String nickname = au == null ? "" : nz(au.getNickname());
            m.put("authorNickname", nickname.isBlank() ? "同学" : nickname);
            m.put("authorAvatar", au == null ? "" : nz(au.getAvatar()));
            m.put("content", p.getContent() == null ? "" : p.getContent());
            m.put("images", parseImages(p.getImages()));
            m.put("viewCount", p.getViewCount() == null ? 0 : p.getViewCount());
            m.put("likeCount", p.getLikeCount() == null ? 0 : p.getLikeCount());
            m.put("commentCount", p.getCommentCount() == null ? 0 : p.getCommentCount());
            m.put("liked", likedIds.contains(p.getId()));
            m.put("own", userId != null && Objects.equals(userId, p.getAuthorId()));
            m.put("createdAt", p.getCreatedAt());
            rows.add(m);
        }
        return rows;
    }

    private List<Map<String, Object>> toCommentViews(List<BizChannelPostComment> comments, Long userId) {
        if (comments == null || comments.isEmpty()) {
            return List.of();
        }
        Set<Long> userIds = new HashSet<>();
        for (BizChannelPostComment c : comments) {
            if (c.getUserId() != null) {
                userIds.add(c.getUserId());
            }
            if (c.getReplyToUserId() != null && c.getReplyToUserId() > 0) {
                userIds.add(c.getReplyToUserId());
            }
        }
        Map<Long, SysUser> users = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, x -> x));
        List<Long> commentIds = comments.stream().map(BizChannelPostComment::getId)
                .filter(Objects::nonNull).toList();
        Set<Long> likedIds = new HashSet<>();
        if (userId != null && !commentIds.isEmpty()) {
            likedIds = commentLikeMapper.selectList(new LambdaQueryWrapper<BizChannelPostCommentLike>()
                            .eq(BizChannelPostCommentLike::getUserId, userId)
                            .in(BizChannelPostCommentLike::getCommentId, commentIds))
                    .stream().map(BizChannelPostCommentLike::getCommentId).collect(Collectors.toSet());
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizChannelPostComment c : comments) {
            SysUser u = users.get(c.getUserId());
            boolean hasReplyTo = c.getReplyToUserId() != null && c.getReplyToUserId() > 0;
            SysUser ru = hasReplyTo ? users.get(c.getReplyToUserId()) : null;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("postId", c.getPostId());
            m.put("userId", c.getUserId());
            String nickname = u == null ? "" : nz(u.getNickname());
            m.put("nickname", nickname.isBlank() ? "同学" : nickname);
            m.put("avatar", u == null ? "" : nz(u.getAvatar()));
            m.put("content", c.getContent() == null ? "" : c.getContent());
            m.put("parentId", c.getParentId() == null ? 0L : c.getParentId());
            m.put("replyToUserId", hasReplyTo ? c.getReplyToUserId() : 0L);
            String replyNickname = ru == null ? "" : nz(ru.getNickname());
            m.put("replyToNickname", replyNickname.isBlank() ? "" : replyNickname);
            m.put("likeCount", c.getLikeCount() == null ? 0 : c.getLikeCount());
            m.put("liked", likedIds.contains(c.getId()));
            m.put("own", userId != null && Objects.equals(userId, c.getUserId()));
            m.put("createdAt", c.getCreatedAt());
            rows.add(m);
        }
        return rows;
    }

    private String normalizeImages(List<String> images) {
        if (images == null || images.isEmpty()) {
            return "";
        }
        List<String> clean = new ArrayList<>();
        for (String s : images) {
            if (s == null) {
                continue;
            }
            String t = s.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (t.length() > 500) {
                throw BizException.badRequest("图片地址过长");
            }
            if (!(t.startsWith("/") || t.startsWith("http://") || t.startsWith("https://"))) {
                throw BizException.badRequest("图片地址不合法");
            }
            if (clean.contains(t)) {
                continue;
            }
            if (clean.size() >= MAX_IMAGES) {
                throw BizException.badRequest("最多上传 " + MAX_IMAGES + " 张图片");
            }
            clean.add(t);
        }
        return String.join(",", clean);
    }

    private List<String> parseImages(String images) {
        if (images == null || images.isBlank()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (String s : images.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) {
                list.add(t);
            }
        }
        return list;
    }

    private static String safeName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            n = "学校频道";
        }
        return n.length() > 60 ? n.substring(0, 60) : n;
    }

    private static String trimTo(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
