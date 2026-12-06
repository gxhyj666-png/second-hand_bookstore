package com.textbook.loop.domain;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * biz_recycle_demand
 */
@Data
@TableName("biz_recycle_demand")
public class BizRecycleDemand implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 发布人 */
    private Long publisherId;

    private Long merchantId;

    private Long schoolId;

    private Long textbookId;

    private String title;

    /** 可接受的最低品相 */
    private String conditionLevel;

    private BigDecimal price;

    /** 计划收书数量 */
    private Integer quota;

    private Integer taken;

    /** OPEN/CLOSED */
    private String status;

    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
