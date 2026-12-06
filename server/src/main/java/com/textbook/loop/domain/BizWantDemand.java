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
 * biz_want_demand
 */
@Data
@TableName("biz_want_demand")
public class BizWantDemand implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long buyerId;

    /** 所属学校 */
    private Long schoolId;

    /** 关联教材，0 表示手填 */
    private Long textbookId;

    /** 求购书名 */
    private String title;

    private BigDecimal priceMin;

    private BigDecimal priceMax;

    /** 求购册数（服务费按册计） */
    private Integer quantity;

    /** OPEN/MATCHED/CLOSED */
    private String status;

    private String note;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
