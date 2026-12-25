package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * sys_school
 */
@Data
@TableName("sys_school")
public class SysSchool implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 学校名称 */
    private String name;

    /** 教育部学校代码 */
    private String code;

    /** 所在城市 */
    private String city;

    /** 所在区县（多校距离排序展示用） */
    private String district;

    /** 所在省份 */
    private String province;

    /** 纬度（GCJ-02，与前端定位同一坐标系） */
    private BigDecimal latitude;

    /** 经度（GCJ-02） */
    private BigDecimal longitude;

    /** 招生批次：本科一批/本科二批/专科批 */
    private String batch;

    /** 办学层次 UNDERGRADUATE/JUNIOR */
    private String level;

    /** 学校标签，逗号分隔 985/211/双一流 */
    private String tags;

    /** 在校生规模（用于渗透率测算） */
    private Integer studentNum;

    /** 学校介绍（富文本 HTML，支持图片与链接） */
    private String intro;

    /** 校长 */
    private String president;

    /** 详细地址 */
    private String address;

    /** ENABLED/DISABLED */
    private String status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
