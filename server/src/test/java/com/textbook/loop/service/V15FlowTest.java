package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.common.XlsxUtil;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.SysAcademicApply;
import com.textbook.loop.domain.SysCourse;
import com.textbook.loop.domain.SysCourseGrade;
import com.textbook.loop.domain.SysCourseTextbook;
import com.textbook.loop.domain.SysGrade;
import com.textbook.loop.domain.SysSchoolCollege;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.dto.AcademicBindingReq;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.SysAcademicApplyMapper;
import com.textbook.loop.mapper.SysCourseGradeMapper;
import com.textbook.loop.mapper.SysCourseMapper;
import com.textbook.loop.mapper.SysCourseTextbookMapper;
import com.textbook.loop.mapper.SysGradeMapper;
import com.textbook.loop.mapper.SysSchoolCollegeMapper;
import com.textbook.loop.mapper.SysTextbookMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.5 教务端改造：两级教务申请与数据域、课程适用年级与教材绑定 CRUD、xlsx 模板导入、
 * 教材被商品引用禁删、学校介绍富文本清洗与多标签。
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock",
        "app.pay-provider=mock",
        "app.wechat-mch-id=",
        "app.wechat-app-id=",
        "app.wechat-serial-no=",
        "app.wechat-api-v3-key=",
        "app.wechat-private-key-path="
})
@ActiveProfiles("test")
class V15FlowTest {

    private static final long ADMIN = 1L;
    private static final long SCHOOL_ID = 1L;
    private static final AtomicInteger SEQ = new AtomicInteger(10000);

    @Autowired
    private AcademicService academicService;
    @Autowired
    private AcademicApplyService applyService;
    @Autowired
    private AdminService adminService;
    @Autowired
    private SchoolService schoolService;
    @Autowired
    private UserRoleService roleService;
    @Autowired
    private SysUserMapper userMapper;
    @Autowired
    private SysSchoolCollegeMapper collegeMapper;
    @Autowired
    private SysGradeMapper gradeMapper;
    @Autowired
    private SysCourseMapper courseMapper;
    @Autowired
    private SysTextbookMapper textbookMapper;
    @Autowired
    private SysCourseTextbookMapper mappingMapper;
    @Autowired
    private SysCourseGradeMapper courseGradeMapper;
    @Autowired
    private SysAcademicApplyMapper applyMapper;
    @Autowired
    private BizListingMapper listingMapper;

    private Long newUser(String nickname) {
        SysUser u = new SysUser();
        u.setNickname(nickname);
        u.setPhone("1390000" + String.format("%04d", SEQ.incrementAndGet()));
        u.setRole("STUDENT");
        u.setCreditScore(100);
        u.setVerifyState("UNVERIFIED");
        u.setStatus("NORMAL");
        u.setIdVerified(0);
        u.setStudentVerified(0);
        u.setFaceVerified(0);
        u.setSchoolId(SCHOOL_ID);
        userMapper.insert(u);
        return u.getId();
    }

    private SysSchoolCollege firstCollege() {
        List<SysSchoolCollege> list = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, SCHOOL_ID).orderByAsc(SysSchoolCollege::getSortNo));
        assertFalse(list.isEmpty(), "学校 1 应有二级学院种子");
        return list.get(0);
    }

    @Test
    @DisplayName("教务申请：提交/重复拦截/管理员审批/校级与院级数据域")
    void academicApplyAndCollegeScope() {
        // 校级教务
        Long schoolUser = newUser("教务甲");
        Map<String, Object> apply = applyService.submit(schoolUser, SCHOOL_ID, null, "SCHOOL",
                "张三", "13800000098", "负责本校教务");
        long applyId = ((Number) apply.get("id")).longValue();
        assertEquals("PENDING", apply.get("status"));
        assertEquals(40900, assertThrows(BizException.class, () -> applyService.submit(
                schoolUser, SCHOOL_ID, null, "SCHOOL", "张三", "13800000098", "重复")).getCode());
        assertThrows(BizException.class, () -> applyService.submit(
                schoolUser, SCHOOL_ID, null, "BAD", "张三", "13800000098", "级别非法"));
        assertThrows(BizException.class, () -> applyService.submit(
                schoolUser, SCHOOL_ID, null, "COLLEGE", "张三", "13800000098", "院级没选学院"));

        PageResult<Map<String, Object>> page = applyService.adminList("PENDING", "张三", 1, 20);
        assertTrue(page.records().stream().anyMatch(r -> ((Number) r.get("id")).longValue() == applyId));
        assertNotNull(page.records().stream().filter(r -> ((Number) r.get("id")).longValue() == applyId)
                .findFirst().orElseThrow().get("schoolName"));

        String rejectRemarkError = assertThrows(BizException.class,
                () -> applyService.review(ADMIN, applyId, false, "")).getMessage();
        assertTrue(rejectRemarkError.contains("驳回") || rejectRemarkError.contains("原因"));
        applyService.review(ADMIN, applyId, true, "资料齐全");
        assertEquals(40900, assertThrows(BizException.class,
                () -> applyService.review(ADMIN, applyId, true, "重复审批")).getCode());

        SysUser reloaded = userMapper.selectById(schoolUser);
        assertTrue(roleService.has(schoolUser, "ACADEMIC"));
        assertEquals(SCHOOL_ID, reloaded.getSchoolId());
        assertEquals("SCHOOL", reloaded.getAcademicLevel());
        assertEquals(0L, reloaded.getAcademicCollegeId());
        Map<String, Object> ctx = academicService.context(schoolUser, null, null);
        assertEquals("SCHOOL", ctx.get("level"));
        assertEquals(Boolean.FALSE, ctx.get("restricted"));
        assertEquals("", ctx.get("collegeName"));

        // 院级教务
        SysSchoolCollege college = firstCollege();
        Long collegeUser = newUser("教务乙");
        Map<String, Object> apply2 = applyService.submit(collegeUser, SCHOOL_ID, college.getId(), "COLLEGE",
                "李四", "13800000097", "负责本院教务");
        long apply2Id = ((Number) apply2.get("id")).longValue();
        assertEquals("PENDING", apply2.get("status"));
        // 学院与学校不匹配应被拒绝
        assertThrows(BizException.class, () -> applyService.submit(
                newUser("教务丙"), SCHOOL_ID, -123L, "COLLEGE", "王五", "13800000096", "学院不存在"));
        applyService.review(ADMIN, apply2Id, true, "");
        SysUser reloaded2 = userMapper.selectById(collegeUser);
        assertEquals("COLLEGE", reloaded2.getAcademicLevel());
        assertEquals(college.getId(), reloaded2.getAcademicCollegeId());
        Map<String, Object> ctx2 = academicService.context(collegeUser, null, null);
        assertEquals("COLLEGE", ctx2.get("level"));
        assertEquals(Boolean.TRUE, ctx2.get("restricted"));
        assertEquals(college.getName(), ctx2.get("collegeName"));
        assertEquals(1, ((List<?>) ctx2.get("colleges")).size());

        // 院级教务不能改学校级设置，也看不到其他学院
        assertEquals(40300, assertThrows(BizException.class, () -> academicService.addCollege(
                collegeUser, null, "院级新学院")).getCode());
        assertEquals(40300, assertThrows(BizException.class, () -> academicService.updateSchool(
                collegeUser, null, "<p>改</p>", null, null, null)).getCode());
        assertEquals(40300, assertThrows(BizException.class, () -> academicService.addGrade(
                collegeUser, null, "院级新年级", 99)).getCode());
        List<Map<String, Object>> colleges = academicService.colleges(collegeUser, null);
        assertEquals(1, colleges.size());
        assertEquals(college.getId(), ((Number) colleges.get(0).get("id")).longValue());

        // 驳回流程：记录原因，可重新申请
        Long rejected = newUser("教务丁");
        long rejId = ((Number) applyService.submit(rejected, SCHOOL_ID, null, "SCHOOL",
                "赵六", "13800000095", "").get("id")).longValue();
        Map<String, Object> rejRow = applyService.review(ADMIN, rejId, false, "身份材料不足");
        assertEquals("REJECTED", rejRow.get("status"));
        assertEquals("身份材料不足", rejRow.get("reviewRemark"));
        assertFalse(roleService.has(rejected, "ACADEMIC"));
        SysAcademicApply stored = applyMapper.selectById(rejId);
        assertEquals("REJECTED", stored.getStatus());

        // 已是教务身份不能再申请
        assertEquals(40900, assertThrows(BizException.class, () -> applyService.submit(
                schoolUser, SCHOOL_ID, null, "SCHOOL", "张三", "13800000098", "")).getCode());
    }

    @Test
    @DisplayName("课程适用年级 + 教材绑定：新增/按年级筛选/修改/删除只删关系")
    void bindingCrudAndGradeFilter() {
        // 用种子里已有的学校级教务（13800000007）
        Long academic = userByPhone("13800000007");
        SysGrade grade = gradeMapper.selectOne(new LambdaQueryWrapper<SysGrade>()
                .eq(SysGrade::getSchoolId, 0L).eq(SysGrade::getName, "大二").last("limit 1"));
        assertNotNull(grade, "平台通用年级「大二」应存在");
        SysGrade grade2 = gradeMapper.selectOne(new LambdaQueryWrapper<SysGrade>()
                .eq(SysGrade::getSchoolId, 0L).eq(SysGrade::getName, "研一").last("limit 1"));
        assertNotNull(grade2, "平台通用年级「研一」应存在");

        String code = "TST" + SEQ.incrementAndGet();
        AcademicBindingReq req = new AcademicBindingReq();
        req.setCourseCode(code);
        req.setCourseName("测试课程");
        req.setCollege("人工智能学院");
        req.setTerm("2025秋");
        req.setTeacher("测试老师");
        req.setCredit(new BigDecimal("2.0"));
        req.setTextbookId(1L);
        req.setGradeIds(List.of(grade.getId(), grade2.getId()));
        req.setBindType("REQUIRED");
        Map<String, Object> created = academicService.saveBinding(academic, null, req);
        long bindingId = ((Number) created.get("bindingId")).longValue();
        long courseId = ((Number) created.get("courseId")).longValue();
        assertEquals(2, ((List<?>) created.get("gradeIds")).size());

        // 重复绑定同一课程 + 教材
        assertEquals(40900, assertThrows(BizException.class,
                () -> academicService.saveBinding(academic, null, req)).getCode());

        // 按年级筛选：该年级能看到，其他年级看不到
        PageResult<Map<String, Object>> byGrade = academicService.bindings(academic, null, null,
                grade.getId(), code, 1, 20);
        assertTrue(byGrade.records().stream().anyMatch(r -> ((Number) r.get("bindingId")).longValue() == bindingId));
        PageResult<Map<String, Object>> otherGrade = academicService.bindings(academic, null, null,
                grade.getId() + 9000L, null, 1, 20);
        assertTrue(otherGrade.records().stream().noneMatch(r -> ((Number) r.get("bindingId")).longValue() == bindingId));
        // 最新课程按学期倒序（2026春 排在 2025秋 之前）
        String codeB = code + "B";
        AcademicBindingReq req2 = new AcademicBindingReq();
        req2.setCourseCode(codeB);
        req2.setCourseName("测试课程B");
        req2.setCollege("人工智能学院");
        req2.setTerm("2026春");
        req2.setTextbookId(2L);
        req2.setGradeIds(List.of(grade.getId()));
        Map<String, Object> created2 = academicService.saveBinding(academic, null, req2);
        long bindingId2 = ((Number) created2.get("bindingId")).longValue();
        PageResult<Map<String, Object>> sorted = academicService.bindings(academic, null, null,
                null, code, 1, 20);
        List<Map<String, Object>> rows = sorted.records();
        assertEquals(2, rows.size());
        assertEquals(codeB, rows.get(0).get("courseCode"));
        assertEquals("2026春", rows.get(0).get("term"));
        assertEquals(bindingId2, ((Number) rows.get(0).get("bindingId")).longValue());
        assertEquals(code, rows.get(1).get("courseCode"));

        // 修改绑定：更换年级、教材与绑定类型
        AcademicBindingReq upd = new AcademicBindingReq();
        upd.setTextbookId(3L);
        upd.setGradeIds(List.of(grade2.getId()));
        upd.setBindType("REFERENCE");
        upd.setSemester("2026春");
        Map<String, Object> updated = academicService.updateBinding(academic, null, bindingId, upd);
        assertEquals(3L, ((Number) updated.get("textbookId")).longValue());
        assertEquals("REFERENCE", updated.get("bindType"));
        assertEquals(1, ((List<?>) updated.get("gradeIds")).size());
        assertEquals(grade2.getId(), ((Number) ((List<?>) updated.get("gradeIds")).get(0)).longValue());

        // 删除绑定：只删关系，不删教材；课程最后一个绑定删除后清理课程年级关系
        academicService.deleteBinding(academic, null, bindingId);
        assertNull(mappingMapper.selectById(bindingId));
        assertNotNull(textbookMapper.selectById(3L));
        assertNotNull(courseMapper.selectById(courseId));
        academicService.deleteBinding(academic, null, bindingId2);
        assertTrue(courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                        .eq(SysCourseGrade::getCourseId, courseId)).isEmpty(),
                "删除绑定后该课程年级关系应被清理");
    }

    @Test
    @DisplayName("xlsx 模板下载与导入：按课程号/ISBN 幂等建绑定与年级")
    void xlsxTemplateAndImport() throws Exception {
        Long academic = userByPhone("13800000007");
        Map<String, Object> tpl = academicService.bindingTemplate(academic);
        String fileName = String.valueOf(tpl.get("fileName"));
        assertTrue(fileName.endsWith(".xlsx"));
        byte[] bytes = Base64.getDecoder().decode(String.valueOf(tpl.get("contentBase64")));
        List<List<String>> table = XlsxUtil.read(bytes);
        assertFalse(table.isEmpty());
        assertEquals("学校代码", table.get(0).get(0));
        assertEquals(18, table.get(0).size());
        assertFalse(table.get(0).contains("授课教师"), "模板不再包含授课教师列");
        assertTrue(table.get(0).contains("二级学院代码"));
        assertTrue(table.get(0).contains("专业代码"));
        assertTrue(table.get(0).contains("年级代码"));
        assertTrue(table.get(0).contains("年级名称"));

        String code = "XLS" + SEQ.incrementAndGet();
        List<List<String>> rows = List.of(List.of(
                "4145011825", "桂林航天工业学院", "", "人工智能学院", "", "人工智能", "", "大二,研一",
                code, "导入课程", "2026春", "9787040396638", "高等数学（第七版）上册", "同济大学数学系",
                "高等教育出版社", "第七版", "65.80", "必选"));
        byte[] xlsx = XlsxUtil.write("教材与课程绑定", table.get(0), rows);
        Map<String, Object> res = academicService.importBindings(academic, null, "import.xlsx",
                Base64.getEncoder().encodeToString(xlsx));
        assertEquals(1, ((Number) res.get("total")).intValue());
        assertTrue(((List<?>) res.get("failed")).isEmpty(), "第一行应导入成功：" + res);
        assertEquals(1, ((Number) res.get("created")).intValue());

        SysCourse course = courseMapper.selectOne(new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getSchoolId, SCHOOL_ID).eq(SysCourse::getCode, code).last("limit 1"));
        assertNotNull(course, "导入后课程应存在");
        assertEquals("人工智能学院", course.getCollege());
        List<SysCourseGrade> cg = courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                .eq(SysCourseGrade::getCourseId, course.getId()));
        assertEquals(2, cg.size(), "大二/研一 两条年级关系");
        SysCourseTextbook bind = mappingMapper.selectOne(new LambdaQueryWrapper<SysCourseTextbook>()
                .eq(SysCourseTextbook::getCourseId, course.getId()).last("limit 1"));
        assertNotNull(bind);
        assertEquals("REQUIRED", bind.getBindType());

        // 重复导入幂等：不再新增绑定
        Map<String, Object> again = academicService.importBindings(academic, null, "import.xlsx",
                Base64.getEncoder().encodeToString(xlsx));
        assertTrue(((List<?>) again.get("failed")).isEmpty(), "重复导入不应失败：" + again);
        assertEquals(0, ((Number) again.get("created")).intValue());
        assertEquals(1, ((Number) again.get("updated")).intValue());
        assertEquals(1, mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                .eq(SysCourseTextbook::getCourseId, course.getId())).size());

        // 非法 ISBN 行进 failed 但不打断整体
        List<List<String>> badRows = List.of(List.of(
                "4145011825", "桂林航天工业学院", "", "人工智能学院", "", "", "", "",
                "BAD" + SEQ.incrementAndGet(), "坏行", "2026春", "1234567890123", "坏教材",
                "", "", "", "", "必选"));
        byte[] bad = XlsxUtil.write("教材与课程绑定", table.get(0), badRows);
        Map<String, Object> badRes = academicService.importBindings(academic, null, "bad.xlsx",
                Base64.getEncoder().encodeToString(bad));
        assertEquals(1, ((Number) badRes.get("total")).intValue());
        assertEquals(1, ((List<?>) badRes.get("failed")).size());
    }

    @Test
    @DisplayName("学校介绍富文本清洗与多标签、教材被商品引用禁止删除")
    void richTextTagsAndDeleteGuard() {
        Long academic = userByPhone("13800000007");
        String dirty = "<p onclick=\"alert(1)\">简介<script>alert('x')</script>"
                + "<a href=\"javascript:alert(1)\">链接</a>"
                + "<img src=\"https://example.com/a.png\" onerror=\"alert(2)\">"
                + "<a href=\"https://example.com\" target=\"_blank\">正常链接</a></p>";
        Map<String, Object> updated = academicService.updateSchool(academic, null, dirty, null, null, null,
                "985, 211，双一流、 新标签 ，,211");
        String intro = String.valueOf(updated.get("intro"));
        assertTrue(intro.contains("正常链接"));
        assertTrue(intro.contains("https://example.com"));
        assertFalse(intro.toLowerCase().contains("<script"));
        assertFalse(intro.toLowerCase().contains("onclick"));
        assertFalse(intro.toLowerCase().contains("onerror"));
        assertFalse(intro.toLowerCase().contains("javascript:"));
        List<?> tags = (List<?>) updated.get("tagsList");
        assertEquals(List.of("985", "211", "双一流", "新标签"), tags);
        // tags=null 保持原标签
        Map<String, Object> keep = academicService.updateSchool(academic, null, null, null, null, null, null);
        assertEquals(List.of("985", "211", "双一流", "新标签"), keep.get("tagsList"));
        // 超长介绍（1000 字以上）仍允许保存（不限字数）
        String longIntro = "<p>" + "很长的学校介绍".repeat(300) + "</p>";
        Map<String, Object> savedLong = academicService.updateSchool(academic, null, longIntro, null, null, null, null);
        assertTrue(String.valueOf(savedLong.get("intro")).length() > 2000);

        // 被商品引用的教材禁止删除
        SysTextbook usedBook = textbookMapper.selectById(1L);
        assertNotNull(usedBook);
        BizListing l = new BizListing();
        l.setSellerId(3L);
        l.setSchoolId(SCHOOL_ID);
        l.setTextbookId(1L);
        l.setTitle("引用教材 1 的商品");
        l.setPrice(new BigDecimal("9.90"));
        l.setStatus("ON_SALE");
        listingMapper.insert(l);
        BizException ex = assertThrows(BizException.class, () -> adminService.deleteTextbook(ADMIN, 1L));
        assertEquals(40900, ex.getCode());
        assertTrue(ex.getMessage().contains("引用"));
        assertNotNull(textbookMapper.selectById(1L));
        // 清理测试商品，避免影响其他用例
        listingMapper.deleteById(l.getId());

        // 未被商品引用的新教材：删除时连同课程绑定一起清理
        SysTextbook free = new SysTextbook();
        free.setIsbn13("9780000000012");
        free.setTitle("可删除教材");
        free.setAuthor("测试");
        free.setPublisher("测试社");
        free.setPrice(new BigDecimal("10.00"));
        free.setStatus("ENABLED");
        textbookMapper.insert(free);
        adminService.deleteTextbook(ADMIN, free.getId());
        assertNull(textbookMapper.selectById(free.getId()));
    }

    private long userByPhone(String phone) {
        SysUser u = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getPhone, phone)
                .last("limit 1"));
        assertNotNull(u, "种子账号不存在：" + phone);
        return u.getId();
    }
}
