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
 * sys_course_grade
 */
@Data
@TableName("sys_course_grade")
public class SysCourseGrade implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 课程 ID */
    private Long courseId;

    /** 年级 ID */
    private Long gradeId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
