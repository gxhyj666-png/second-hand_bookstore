package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * biz_channel_post_comment
 */
@Data
@TableName("biz_channel_post_comment")
public class BizChannelPostComment implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 动态 ID */
    private Long postId;

    /** 评论者用户 ID */
    private Long userId;

    /** 评论内容 */
    private String content;

    /** 根评论 ID：0 为一级评论，非 0 为该评论下的回复 */
    private Long parentId;

    /** 被回复用户 ID（回复楼中楼时记录，回复一级评论为 0） */
    private Long replyToUserId;

    /** 评论点赞数 */
    private Integer likeCount;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
