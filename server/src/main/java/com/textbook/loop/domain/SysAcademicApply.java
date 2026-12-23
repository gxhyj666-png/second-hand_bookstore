package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * sys_academic_apply
 */
@Data
@TableName("sys_academic_apply")
public class SysAcademicApply implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 申请人 ID */
    private Long userId;

    /** 申请学校 ID */
    private Long schoolId;

    /** 申请二级学院 ID；校级教务为 0 */
    private Long collegeId;

    /** SCHOOL 校级 / COLLEGE 院级 */
    private String level;

    /** 真实姓名 */
    private String realName;

    /** 联系电话 */
    private String phone;

    /** 申请理由 */
    private String reason;

    /** PENDING/APPROVED/REJECTED */
    private String status;

    /** 审核备注 */
    private String reviewRemark;

    /** 审核管理员 ID */
    private Long reviewedBy;

    /** 审核时间 */
    private LocalDateTime reviewedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
