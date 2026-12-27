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
 * biz_channel
 */
@Data
@TableName("biz_channel")
public class BizChannel implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属学校 ID；0 表示公共频道 */
    private Long schoolId;

    /** 频道名称 */
    private String name;

    /** PUBLIC 公共 / SCHOOL 学校 */
    private String type;

    /** 频道简介 */
    private String intro;

    /** ENABLED / DISABLED */
    private String status;

    /** 排序号，越小越靠前 */
    private Integer sortNo;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
