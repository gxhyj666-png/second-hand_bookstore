package com.textbook.loop.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 教务端「教材—课程绑定」新增 / 修改请求：
 * 可以只引用已有 courseId / textbookId，也可以随绑定一起新建课程或教材（课程号 / ISBN 必填）。
 */
@Data
public class AcademicBindingReq {

    private Long courseId;
    private String courseCode;
    private String courseName;
    private Long collegeId;
    private String college;
    private Long majorId;
    private String major;
    private String term;
    private String teacher;
    private BigDecimal credit;

    private Long textbookId;
    private String isbn13;
    private String textbookTitle;
    private String textbookAuthor;
    private String textbookPublisher;
    private String textbookEdition;
    private BigDecimal textbookPrice;
    private String textbookCoverUrl;

    private List<Long> gradeIds;
    private String bindType;
    private String semester;
}
