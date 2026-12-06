package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * biz_referral
 */
@Data
@TableName("biz_referral")
public class BizReferral implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 直接邀请人 */
    private Long inviterId;

    /** 被邀请人 */
    private Long inviteeId;

    private String code;

    private LocalDateTime boundAt;
}
