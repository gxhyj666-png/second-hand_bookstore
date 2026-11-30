package com.textbook.loop.common;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 学校字典：桂林航天工业学院二级学院与本科专业，以及按学制推算的可选年级。
 *
 * <p>数据来源：学校招生网「专业介绍」栏目（{@code https://zsw.guat.edu.cn/zyjs.htm}）
 * 2025 年口径，11 个二级学院、41 个本科专业；专业名只保留规范名称，
 * 招生批次说明（本科 / 中外合作办学 / 民族班 / 精准专项）一律去掉。</p>
 *
 * <p>年级规则：本校为本科四年制，可选年级 = 当前年份及往前 3 年（共 4 个），
 * 例如 2026 年可选 2026 级、2025 级、2024 级、2023 级；专科三年制则由
 * {@code app.school-level=JUNIOR} 切到往前 2 年（共 3 个）。这样学生身份
 * 始终落在「还在读」的年份区间内，不会出现 2013 级这类早已毕业的年级。</p>
 */
public final class SchoolCatalog {

    /** 学校名称（种子数据与资料页展示用）。 */
    public static final String SCHOOL_NAME = "桂林航天工业学院";

    /** 本科四年制。 */
    public static final String LEVEL_UNDERGRADUATE = "UNDERGRADUATE";
    /** 专科三年制。 */
    public static final String LEVEL_JUNIOR = "JUNIOR";

    /** 一个二级学院及其本科专业。 */
    public record College(String name, List<String> majors) {
    }

    /** 11 个二级学院 / 41 个本科专业，顺序与招生网「专业介绍」一致。 */
    public static final List<College> COLLEGES = List.of(
            new College("管理学院", List.of(
                    "工业工程", "物流管理", "物流工程", "大数据管理与应用", "财务管理", "人力资源管理")),
            new College("航空服务与旅游管理学院", List.of(
                    "旅游管理与服务教育", "航空服务艺术与管理", "播音与主持艺术", "酒店管理")),
            new College("机电工程学院", List.of(
                    "智能制造工程", "机械电子工程", "材料成型及控制工程", "机械设计制造及其自动化")),
            new College("人工智能学院", List.of(
                    "人工智能", "通信工程", "电子信息工程", "自动化", "测控技术与仪器")),
            new College("汽车工程学院", List.of(
                    "新能源汽车工程", "车辆工程", "汽车服务工程")),
            new College("能源与建筑环境学院", List.of(
                    "建筑环境与能源应用工程", "能源与动力工程", "工程管理", "安全工程")),
            new College("计算机科学与工程学院", List.of(
                    "软件工程", "计算机科学与技术", "空间信息与数字技术", "物联网工程")),
            new College("外语外贸学院", List.of(
                    "商务英语", "汉语国际教育", "国际商务")),
            new College("传媒与艺术设计学院", List.of(
                    "数字媒体艺术", "视觉传达设计", "产品设计")),
            new College("理学院", List.of(
                    "数据科学与大数据技术")),
            new College("航空宇航学院", List.of(
                    "无人驾驶航空器系统工程", "飞行器质量与可靠性", "飞行器制造工程", "飞行器动力工程")));

    private SchoolCatalog() {
    }

    /** 学制年数：专科三年制 3，其余按本科四年制 4。 */
    public static int yearSpan(String level) {
        return LEVEL_JUNIOR.equalsIgnoreCase(level) ? 3 : 4;
    }

    /** 学制中文名，用于页面提示。 */
    public static String levelLabel(String level) {
        return LEVEL_JUNIOR.equalsIgnoreCase(level) ? "专科三年制" : "本科四年制";
    }

    /** 可选的入学年份，从当前年份往前推 {@code span - 1} 年，最新在前。 */
    public static List<String> gradeYears(int span, int currentYear) {
        int size = Math.max(1, span);
        List<String> years = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            years.add(String.valueOf(currentYear - i));
        }
        return years;
    }

    /** 可选的年级标签（{@code 2023级} 形式），与 {@link #gradeYears} 一一对应。 */
    public static List<String> gradeLabels(int span, int currentYear) {
        List<String> labels = new ArrayList<>();
        for (String year : gradeYears(span, currentYear)) {
            labels.add(year + "级");
        }
        return labels;
    }

    /** 去掉首尾空白与结尾的「级」，只留四位年份；非法输入原样返回交给调用方判断。 */
    public static String normalizeGrade(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.endsWith("级")) {
            value = value.substring(0, value.length() - 1).trim();
        }
        return value;
    }

    /** 年级是否落在「当前年份往前 span 年」的区间内（空值视为未填写，放行）。 */
    public static boolean validGrade(String raw, int span, int currentYear) {
        String value = normalizeGrade(raw);
        if (value.isEmpty()) {
            return true;
        }
        return gradeYears(span, currentYear).contains(value);
    }

    /** 当前学制下可选年级的中文提示，例如「2026级、2025级、2024级、2023级」。 */
    public static String gradeHint(int span, int currentYear) {
        return String.join("、", gradeLabels(span, currentYear));
    }

    /** 学院下拉数据：[{ name, majors: [...] }]。 */
    public static List<Map<String, Object>> collegeOptions() {
        List<Map<String, Object>> options = new ArrayList<>(COLLEGES.size());
        for (College college : COLLEGES) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", college.name());
            item.put("majors", college.majors());
            options.add(item);
        }
        return options;
    }

    /** 当前年份（抽成方法方便单测注入固定年份）。 */
    public static int currentYear() {
        return LocalDate.now().getYear();
    }
}
