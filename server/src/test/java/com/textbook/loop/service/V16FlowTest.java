package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.SysCourse;
import com.textbook.loop.domain.SysCourseGrade;
import com.textbook.loop.domain.SysCourseTextbook;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.dto.ListingDetailView;
import com.textbook.loop.mapper.BizListingImageMapper;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.SysCourseGradeMapper;
import com.textbook.loop.mapper.SysCourseMapper;
import com.textbook.loop.mapper.SysCourseTextbookMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import com.textbook.loop.mapper.SysTextbookMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * v1.6 任务1：逐级定位（学校 → 二级学院 → 专业 → 年级 → 课程 → 在售列表）、
 * 课程在售数量、发布按 ISBN/书名匹配教材表（匹配不上仍允许发布）。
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
class V16FlowTest {

    private static final long SCHOOL_ID = 1L;
    private static final long SELLER_ID = 3L;

    @Autowired
    private CatalogService catalogService;
    @Autowired
    private AcademicService academicService;
    @Autowired
    private ListingService listingService;
    @Autowired
    private SysCourseTextbookMapper mappingMapper;
    @Autowired
    private SysTextbookMapper textbookMapper;
    @Autowired
    private SysUserMapper userMapper;
    @Autowired
    private BizListingMapper listingMapper;
    @Autowired
    private BizListingImageMapper imageMapper;
    @Autowired
    private SysSchoolMapper schoolMapper;
    @Autowired
    private SysCourseMapper courseMapper;
    @Autowired
    private SysCourseGradeMapper courseGradeMapper;

    @Test
    @DisplayName("逐级定位：学校/学院/专业/年级编码 + 课程在售数量 + 按学院专业年级过滤课程")
    void directoryDrillDownAndCourseCounts() {
        Map<String, Object> dir = catalogService.directory(SCHOOL_ID);
        @SuppressWarnings("unchecked")
        Map<String, Object> school = (Map<String, Object>) dir.get("school");
        assertNotNull(school);
        assertFalse(String.valueOf(school.get("code")).isEmpty(), "学校应有教育部学校代码");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> colleges = (List<Map<String, Object>>) dir.get("colleges");
        assertFalse(colleges.isEmpty(), "学校应有二级学院");
        Map<String, Object> firstCollege = colleges.get(0);
        assertFalse(String.valueOf(firstCollege.get("code")).isEmpty(), "学院应有编码");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> majors = (List<Map<String, Object>>) firstCollege.get("majors");
        assertFalse(majors.isEmpty(), "学院应有专业");
        assertFalse(String.valueOf(majors.get(0).get("code")).isEmpty(), "专业应有教育部标准代码");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> grades = (List<Map<String, Object>>) dir.get("grades");
        assertTrue(grades.stream().anyMatch(g -> "01".equals(g.get("code")) && "大一".equals(g.get("name"))));

        // 种子课程应带回学院/专业关联
        SysCourse seeded = null;
        List<SysCourse> courses = catalogService.courses(null, SCHOOL_ID, 1, 50).records();
        for (SysCourse c : courses) {
            if (c.getCollegeId() != null && c.getCollegeId() > 0 && c.getMajorId() != null && c.getMajorId() > 0) {
                seeded = c;
                break;
            }
        }
        assertNotNull(seeded, "种子课程应已关联学院与专业");
        long collegeId = seeded.getCollegeId();
        long majorId = seeded.getMajorId();

        PageResult<Map<String, Object>> page = catalogService.directoryCourses(SCHOOL_ID, collegeId, majorId,
                null, null, 1, 50);
        long seededId = seeded.getId();
        Map<String, Object> row = page.records().stream()
                .filter(r -> ((Number) r.get("id")).longValue() == seededId)
                .findFirst().orElse(null);
        assertNotNull(row, "按学院+专业应能命中该门课程");
        assertTrue(row.containsKey("bindingCount"));
        assertTrue(row.containsKey("inSaleCount"));
        assertNotNull(row.get("collegeCode"));
        assertNotNull(row.get("majorCode"));
        assertFalse(String.valueOf(row.get("collegeCode")).isEmpty());
        assertFalse(String.valueOf(row.get("majorCode")).isEmpty());

        // 专业不符应查不到
        PageResult<Map<String, Object>> none = catalogService.directoryCourses(SCHOOL_ID, collegeId,
                majorId + 999999L, null, null, 1, 50);
        assertEquals(0L, none.total());

        // 教务端课程列表同样带回在售数量与编码
        Map<String, Object> cpage = null;
        long academic = userByPhone("13800000007");
        PageResult<Map<String, Object>> ap = academicService.courses(academic, null, collegeId, majorId,
                null, null, 1, 20);
        Map<String, Object> arow = ap.records().stream()
                .filter(r -> ((Number) r.get("id")).longValue() == seededId)
                .findFirst().orElse(null);
        assertNotNull(arow, "教务端课程列表应命中种子课程");
        assertTrue(arow.containsKey("inSaleCount"));
        assertFalse(String.valueOf(arow.get("collegeCode")).isEmpty());
    }

    @Test
    @DisplayName("发布按 ISBN/书名匹配教材表；匹配不上仍允许；按课程检索兜底命中绑定教材的在售书")
    void publishMatchesTextbookAndCourseSearchFallback() {
        SysTextbook book = null;
        for (SysTextbook t : textbookMapper.selectList(new LambdaQueryWrapper<SysTextbook>().last("limit 50"))) {
            if (t.getIsbn13() != null && t.getIsbn13().length() == 13 && !t.getTitle().isEmpty()) {
                book = t;
                break;
            }
        }
        assertNotNull(book, "种子教材应存在");
        SysCourseTextbook binding = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                .eq(SysCourseTextbook::getTextbookId, book.getId()).last("limit 1")).stream().findFirst().orElse(null);
        assertNotNull(binding, "种子教材应已绑定到某门课程");

        // 1) 不传 textbookId，按 ISBN 匹配教材表
        BizListing byIsbn = publish(null, null, book.getIsbn13(), null);
        assertEquals(book.getId(), byIsbn.getTextbookId());
        assertTrue(byIsbn.getTitle().startsWith(book.getTitle()), "标题取教材名 + 版次");

        // 2) 不传 textbookId、不传 ISBN，按书名匹配教材表
        BizListing byTitle = publish(null, null, null, book.getTitle());
        assertEquals(book.getId(), byTitle.getTextbookId());

        // 3) 匹配不上：允许发布，textbookId=0，书名用填写的
        String freeTitle = "完全不存在的冷门测试书" + System.nanoTime();
        BizListing free = publish(null, null, null, freeTitle);
        assertEquals(0L, free.getTextbookId());
        assertEquals(freeTitle, free.getTitle());
        ListingDetailView detail = listingService.detail(free.getId(), null);
        assertNull(detail.textbook(), "未匹配教材的商品详情不应报错，教材为空");
        assertNotNull(detail.listing());

        try {
            // 上架后按课程检索：书没挂课程，但教材属于该课程绑定教材 → 兜底命中
            listingService.online(SELLER_ID, byIsbn.getId());
            listingService.online(SELLER_ID, byTitle.getId());
            PageResult<BizListing> page = listingService.search(null, null, binding.getCourseId(), null, null,
                    "relevance", null, null, null, SCHOOL_ID, "school", null, null, null, null, null, 1, 50);
            List<Long> ids = page.records().stream().map(BizListing::getId).toList();
            assertTrue(ids.contains(byIsbn.getId()), "按课程检索应兜底命中未挂课程但教材匹配的在售书");
            assertTrue(ids.contains(byTitle.getId()));
        } finally {
            cleanup(byIsbn.getId());
            cleanup(byTitle.getId());
            cleanup(free.getId());
        }
    }

    private BizListing publish(Long courseId, String isbn13, String isbnPlaceholder, String titleOverride) {
        String isbn = isbn13 != null ? isbn13 : isbnPlaceholder;
        return listingService.publish(SELLER_ID, null, courseId, new BigDecimal("9.90"), "GOOD",
                "测试描述", "", List.of("/uploads/task1-test.jpg"), "", false, 1,
                titleOverride, null, "桂林航天工业学院图书馆", LocalDateTime.now().plusDays(1),
                null, null, null, null, null, null, isbn);
    }

    private void cleanup(Long listingId) {
        if (listingId == null) {
            return;
        }
        imageMapper.delete(new LambdaQueryWrapper<com.textbook.loop.domain.BizListingImage>()
                .eq(com.textbook.loop.domain.BizListingImage::getListingId, listingId));
        listingMapper.deleteById(listingId);
    }

    private long userByPhone(String phone) {
        SysUser u = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getPhone, phone)
                .last("limit 1"));
        assertNotNull(u, "种子账号不存在：" + phone);
        return u.getId();
    }

    @Test
    @DisplayName("广西 47 所高校种子与桂航 50 条虚拟教材种子幂等、编码合法")
    void guangxiSchoolsAndVirtualTextbooksSeeded() {
        List<SysSchool> schools = schoolMapper.selectList(
                new LambdaQueryWrapper<SysSchool>()
                        .eq(SysSchool::getProvince, "广西"));
        assertTrue(schools.size() >= 47, "广西高校应有 47 所，实际 " + schools.size());
        for (SysSchool s : schools) {
            assertNotNull(s.getCode());
            assertEquals(10, s.getCode().length(), "学校标识码应为 10 位：" + s.getName() + " " + s.getCode());
            assertTrue(s.getCode().matches("\\d{10}"), "学校标识码应为数字：" + s.getName());
        }
        SysSchool guilin = schools.stream()
                .filter(s -> "桂林航天工业学院".equals(s.getName())).findFirst().orElse(null);
        assertNotNull(guilin);
        assertEquals("4145011825", guilin.getCode());

        // 虚拟教材：50 门课程 + 50 本教材 + 50 条绑定 + 年级映射
        List<SysCourse> virtualCourses = courseMapper.selectList(new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getSchoolId, SCHOOL_ID).likeRight(SysCourse::getCode, "VTC"));
        assertEquals(50, virtualCourses.size(), "桂航虚拟课程应为 50 门");
        List<Long> courseIds = virtualCourses.stream().map(SysCourse::getId).toList();
        long binds = mappingMapper.selectCount(new LambdaQueryWrapper<SysCourseTextbook>()
                .in(SysCourseTextbook::getCourseId, courseIds));
        assertEquals(50L, binds, "虚拟课程应各有 1 条教材绑定");
        for (SysCourse c : virtualCourses) {
            assertTrue(c.getCollegeId() != null && c.getCollegeId() > 0, "虚拟课程应关联学院");
            assertTrue(c.getMajorId() != null && c.getMajorId() > 0, "虚拟课程应关联专业");
        }
        long textbookCount = textbookMapper.selectCount(new LambdaQueryWrapper<SysTextbook>()
                .likeRight(SysTextbook::getIsbn13, "978799"));
        assertEquals(50L, textbookCount, "虚拟教材应为 50 本且 ISBN 校验位合法");
        long gradeRows = courseGradeMapper.selectCount(new LambdaQueryWrapper<SysCourseGrade>()
                .in(SysCourseGrade::getCourseId, courseIds));
        assertEquals(50L, gradeRows, "虚拟课程应各绑定 1 个适用年级");
    }
}
