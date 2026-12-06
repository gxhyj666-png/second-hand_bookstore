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
 * sys_content_audit
 */
@Data
@TableName("sys_content_audit")
public class SysContentAudit implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** LISTING/REVIEW/PROMO_NOTE */
    private String bizType;

    private Long bizId;

    private Long userId;

    private String content;

    /** LOW/MID/HIGH */
    private String riskLevel;

    private String reason;

    /** PASS/REVIEW/REJECT */
    private String status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
