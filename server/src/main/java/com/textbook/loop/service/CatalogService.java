package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.*;
import com.textbook.loop.dto.CourseTextbookView;
import com.textbook.loop.mapper.*;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 课程—教材知识库与检索推荐。
 */
@Service
public class CatalogService {

    private final SysCourseMapper courseMapper;
    private final SysTextbookMapper textbookMapper;
    private final SysCourseTextbookMapper mappingMapper;
    private final BizListingMapper listingMapper;
    private final BizOrdersMapper ordersMapper;
    private final BizFavoriteMapper favoriteMapper;
    private final SysSchoolMapper schoolMapper;
    private final SysSchoolCollegeMapper collegeMapper;
    private final SysSchoolMajorMapper majorMapper;
    private final SysGradeMapper gradeMapper;
    private final SysCourseGradeMapper courseGradeMapper;

    public CatalogService(SysCourseMapper courseMapper, SysTextbookMapper textbookMapper,
                          SysCourseTextbookMapper mappingMapper, BizListingMapper listingMapper,
                          BizOrdersMapper ordersMapper, BizFavoriteMapper favoriteMapper,
                          SysSchoolMapper schoolMapper, SysSchoolCollegeMapper collegeMapper,
                          SysSchoolMajorMapper majorMapper, SysGradeMapper gradeMapper,
                          SysCourseGradeMapper courseGradeMapper) {
        this.courseMapper = courseMapper;
        this.textbookMapper = textbookMapper;
        this.mappingMapper = mappingMapper;
        this.listingMapper = listingMapper;
        this.ordersMapper = ordersMapper;
        this.favoriteMapper = favoriteMapper;
        this.schoolMapper = schoolMapper;
        this.collegeMapper = collegeMapper;
        this.majorMapper = majorMapper;
        this.gradeMapper = gradeMapper;
        this.courseGradeMapper = courseGradeMapper;
    }

    /**
     * v1.6 逐级找书目录：学校（教育部学校代码）+ 学院（编码）+ 专业（教育部专业代码）+ 年级（编码）。
     * 用户端「找书」与教务端「教材与课程绑定」共用同一份层级数据。
     */
    public Map<String, Object> directory(Long schoolId) {
        SysSchool school = schoolId != null && schoolId > 0 ? schoolMapper.selectById(schoolId) : null;
        if (school == null) {
            List<SysSchool> first = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>()
                    .eq(SysSchool::getStatus, "ENABLED").orderByAsc(SysSchool::getId).last("limit 1"));
            school = first.isEmpty() ? null : first.get(0);
        }
        long sid = school == null ? 0L : school.getId();
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> s = new LinkedHashMap<>();
        if (school != null) {
            s.put("id", school.getId());
            s.put("name", school.getName());
            s.put("code", school.getCode() == null ? "" : school.getCode());
            s.put("level", school.getLevel());
            s.put("city", school.getCity());
            s.put("province", school.getProvince());
        }
        out.put("school", s);
        List<Map<String, Object>> colleges = new ArrayList<>();
        List<SysSchoolCollege> cList = sid <= 0 ? List.of()
                : collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                        .eq(SysSchoolCollege::getSchoolId, sid)
                        .orderByAsc(SysSchoolCollege::getSortNo)
                        .orderByAsc(SysSchoolCollege::getId));
        List<SysSchoolMajor> mList = sid <= 0 ? List.of()
                : majorMapper.selectList(new LambdaQueryWrapper<SysSchoolMajor>()
                        .eq(SysSchoolMajor::getSchoolId, sid)
                        .orderByAsc(SysSchoolMajor::getSortNo)
                        .orderByAsc(SysSchoolMajor::getId));
        Map<Long, List<Map<String, Object>>> byCollege = new LinkedHashMap<>();
        for (SysSchoolMajor m : mList) {
            Map<String, Object> mm = new LinkedHashMap<>();
            mm.put("id", m.getId());
            mm.put("code", m.getCode() == null ? "" : m.getCode());
            mm.put("name", m.getName());
            byCollege.computeIfAbsent(m.getCollegeId(), k -> new ArrayList<>()).add(mm);
        }
        for (SysSchoolCollege c : cList) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("code", c.getCode() == null ? "" : c.getCode());
            row.put("name", c.getName());
            row.put("majors", byCollege.getOrDefault(c.getId(), List.of()));
            colleges.add(row);
        }
        out.put("colleges", colleges);
        List<Map<String, Object>> grades = new ArrayList<>();
        if (sid > 0) {
            for (SysGrade g : gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                    .in(SysGrade::getSchoolId, 0L, sid)
                    .eq(SysGrade::getStatus, "ENABLED")
                    .orderByAsc(SysGrade::getSort)
                    .orderByAsc(SysGrade::getId))) {
                Map<String, Object> gm = new LinkedHashMap<>();
                gm.put("id", g.getId());
                gm.put("code", g.getCode() == null ? "" : g.getCode());
                gm.put("name", g.getName());
                gm.put("schoolId", g.getSchoolId());
                grades.add(gm);
            }
        }
        out.put("grades", grades);
        return out;
    }

    /**
     * v1.6 逐级找书的课程列表：按学校 / 学院 / 专业 / 年级 / 关键词筛选，
     * 每门课带绑定教材数与在售商品数（在售数 = 直接挂该课程的在售 + 未挂课程但教材属于该课程绑定的在售）。
     */
    public PageResult<Map<String, Object>> directoryCourses(Long schoolId, Long collegeId, Long majorId,
                                                             Long gradeId, String keyword, long page, long size) {
        long p = Math.max(1, page);
        int sz = (int) Math.max(1, Math.min(size, 50));
        LambdaQueryWrapper<SysCourse> q = new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getStatus, "ENABLED")
                .eq(schoolId != null && schoolId > 0, SysCourse::getSchoolId, schoolId)
                .eq(collegeId != null && collegeId > 0, SysCourse::getCollegeId, collegeId)
                .eq(majorId != null && majorId > 0, SysCourse::getMajorId, majorId)
                .and(keyword != null && !keyword.isBlank(), w -> w
                        .like(SysCourse::getName, keyword)
                        .or().like(SysCourse::getCode, keyword)
                        .or().like(SysCourse::getTeacher, keyword));
        if (gradeId != null && gradeId > 0) {
            List<Long> gCourseIds = courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                            .eq(SysCourseGrade::getGradeId, gradeId))
                    .stream().map(SysCourseGrade::getCourseId).toList();
            if (gCourseIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, p, sz);
            }
            q.in(SysCourse::getId, gCourseIds);
        }
        q.orderByDesc(SysCourse::getCreatedAt).orderByDesc(SysCourse::getId);
        Page<SysCourse> pg = courseMapper.selectPage(Page.of(p, sz), q);
        List<SysCourse> courses = pg.getRecords();
        if (courses.isEmpty()) {
            return new PageResult<>(List.of(), pg.getTotal(), p, sz);
        }
        List<Long> courseIds = courses.stream().map(SysCourse::getId).toList();
        List<SysCourseTextbook> bindings = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                .in(SysCourseTextbook::getCourseId, courseIds));
        Map<Long, List<Long>> bookIdsByCourse = new LinkedHashMap<>();
        Map<Long, Integer> bindingCount = new LinkedHashMap<>();
        Set<Long> allBookIds = new LinkedHashSet<>();
        for (SysCourseTextbook b : bindings) {
            bookIdsByCourse.computeIfAbsent(b.getCourseId(), k -> new ArrayList<>()).add(b.getTextbookId());
            bindingCount.merge(b.getCourseId(), 1, Integer::sum);
            allBookIds.add(b.getTextbookId());
        }
        Map<Long, Integer> inSaleByCourse = new LinkedHashMap<>();
        Map<Long, Integer> inSaleByBook = new LinkedHashMap<>();
        LambdaQueryWrapper<BizListing> lq = new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getStatus, "ON_SALE")
                .eq(schoolId != null && schoolId > 0, BizListing::getSchoolId, schoolId)
                .and(w -> {
                    w.in(BizListing::getCourseId, courseIds);
                    if (!allBookIds.isEmpty()) {
                        w.or(x -> x.eq(BizListing::getCourseId, 0L).in(BizListing::getTextbookId, allBookIds));
                    }
                });
        for (BizListing l : listingMapper.selectList(lq)) {
            long cid = l.getCourseId() == null ? 0L : l.getCourseId();
            if (cid > 0) {
                inSaleByCourse.merge(cid, 1, Integer::sum);
            } else if (l.getTextbookId() != null && l.getTextbookId() > 0) {
                inSaleByBook.merge(l.getTextbookId(), 1, Integer::sum);
            }
        }
        Map<Long, List<Long>> gradeIdsByCourse = new LinkedHashMap<>();
        for (SysCourseGrade cg : courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                .in(SysCourseGrade::getCourseId, courseIds))) {
            gradeIdsByCourse.computeIfAbsent(cg.getCourseId(), k -> new ArrayList<>()).add(cg.getGradeId());
        }
        Set<Long> allGradeIds = new LinkedHashSet<>();
        gradeIdsByCourse.values().forEach(allGradeIds::addAll);
        Map<Long, SysGrade> gradesById = new HashMap<>();
        if (!allGradeIds.isEmpty()) {
            for (SysGrade g : gradeMapper.selectBatchIds(allGradeIds)) {
                gradesById.put(g.getId(), g);
            }
        }
        // 逐级定位：课程行带学院/专业的编码与名称（编码优先从目录表取，目录缺失时为空串）
        Set<Long> collegeIds = new LinkedHashSet<>();
        Set<Long> majorIds = new LinkedHashSet<>();
        for (SysCourse c : courses) {
            if (c.getCollegeId() != null && c.getCollegeId() > 0) {
                collegeIds.add(c.getCollegeId());
            }
            if (c.getMajorId() != null && c.getMajorId() > 0) {
                majorIds.add(c.getMajorId());
            }
        }
        Map<Long, SysSchoolCollege> collegeMap = new HashMap<>();
        if (!collegeIds.isEmpty()) {
            for (SysSchoolCollege col : collegeMapper.selectBatchIds(collegeIds)) {
                if (col != null) {
                    collegeMap.put(col.getId(), col);
                }
            }
        }
        Map<Long, SysSchoolMajor> majorMap = new HashMap<>();
        if (!majorIds.isEmpty()) {
            for (SysSchoolMajor mj : majorMapper.selectBatchIds(majorIds)) {
                if (mj != null) {
                    majorMap.put(mj.getId(), mj);
                }
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysCourse c : courses) {
            SysSchoolCollege college = c.getCollegeId() != null && c.getCollegeId() > 0
                    ? collegeMap.get(c.getCollegeId()) : null;
            SysSchoolMajor major = c.getMajorId() != null && c.getMajorId() > 0
                    ? majorMap.get(c.getMajorId()) : null;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("schoolId", c.getSchoolId());
            row.put("code", c.getCode());
            row.put("name", c.getName());
            row.put("collegeId", c.getCollegeId() == null ? 0L : c.getCollegeId());
            row.put("college", c.getCollege() == null ? "" : c.getCollege());
            row.put("collegeCode", college == null || college.getCode() == null ? "" : college.getCode());
            row.put("collegeName", college == null ? "" : college.getName());
            row.put("majorId", c.getMajorId() == null ? 0L : c.getMajorId());
            row.put("major", c.getMajor() == null ? "" : c.getMajor());
            row.put("majorCode", major == null || major.getCode() == null ? "" : major.getCode());
            row.put("majorName", major == null ? "" : major.getName());
            row.put("term", c.getTerm() == null ? "" : c.getTerm());
            row.put("teacher", c.getTeacher() == null ? "" : c.getTeacher());
            row.put("credit", c.getCredit());
            List<Long> gids = gradeIdsByCourse.getOrDefault(c.getId(), List.of());
            List<String> gnames = new ArrayList<>();
            List<String> gcodes = new ArrayList<>();
            for (Long gid : gids) {
                SysGrade g = gradesById.get(gid);
                if (g != null) {
                    gnames.add(g.getName());
                    gcodes.add(g.getCode() == null ? "" : g.getCode());
                }
            }
            row.put("gradeIds", gids);
            row.put("gradeNames", gnames);
            row.put("gradeCodes", gcodes);
            row.put("bindingCount", bindingCount.getOrDefault(c.getId(), 0));
            int inSale = inSaleByCourse.getOrDefault(c.getId(), 0);
            for (Long bid : new LinkedHashSet<>(bookIdsByCourse.getOrDefault(c.getId(), List.of()))) {
                inSale += inSaleByBook.getOrDefault(bid, 0);
            }
            row.put("inSaleCount", inSale);
            rows.add(row);
        }
        return new PageResult<>(rows, pg.getTotal(), p, sz);
    }

    public PageResult<SysCourse> courses(String keyword, long page, long size) {
        return courses(keyword, null, page, size);
    }

    /** 按学校过滤课程；schoolId 为空表示不限定校区。 */
    public PageResult<SysCourse> courses(String keyword, Long schoolId, long page, long size) {
        LambdaQueryWrapper<SysCourse> q = new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getStatus, "ENABLED")
                .eq(schoolId != null && schoolId > 0, SysCourse::getSchoolId, schoolId)
                .and(keyword != null && !keyword.isBlank(), w -> w
                        .like(SysCourse::getName, keyword)
                        .or().like(SysCourse::getCode, keyword)
                        .or().like(SysCourse::getTeacher, keyword))
                .orderByAsc(SysCourse::getId);
        return PageResult.of(courseMapper.selectPage(Page.of(page, size), q));
    }

    public SysCourse course(Long id) {
        SysCourse c = courseMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("课程不存在");
        }
        return c;
    }

    /**
     * 课程指定/参考教材：这是"版本歧义"治理的核心数据源。
     */
    public List<CourseTextbookView> courseTextbooks(Long courseId) {
        List<SysCourseTextbook> mappings = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                .eq(SysCourseTextbook::getCourseId, courseId)
                .orderByAsc(SysCourseTextbook::getBindType)
                .orderByAsc(SysCourseTextbook::getId));
        if (mappings.isEmpty()) {
            return List.of();
        }
        Map<Long, SysTextbook> books = textbookMapper.selectBatchIds(
                        mappings.stream().map(SysCourseTextbook::getTextbookId).toList()).stream()
                .collect(Collectors.toMap(SysTextbook::getId, b -> b));
        return mappings.stream().map(m -> {
            SysTextbook b = books.get(m.getTextbookId());
            if (b == null) {
                return null;
            }
            return new CourseTextbookView(m.getId(), m.getCourseId(), b.getId(), b.getTitle(), b.getAuthor(),
                    b.getPublisher(), b.getEdition(), b.getIsbn13(), b.getPrice(), b.getCoverUrl(),
                    m.getBindType(), m.getTeacher(), m.getSemester(), m.getSource());
        }).filter(Objects::nonNull).toList();
    }

    public PageResult<SysTextbook> textbooks(String keyword, String isbn, long page, long size) {
        return textbooks(keyword, isbn, null, page, size);
    }

    /**
     * 按学校过滤教材：教材本身是全局 ISBN 维度，学校的教材清单来自「该校课程 → 课程绑定教材」的映射，
     * 所以先取课程 id 再取 textbook_id；该校还没绑过任何教材时返回空页，而不是把全网教材倒出去。
     */
    public PageResult<SysTextbook> textbooks(String keyword, String isbn, Long schoolId, long page, long size) {
        List<Long> textbookIds = null;
        if (schoolId != null && schoolId > 0) {
            List<Long> courseIds = courseMapper.selectList(new LambdaQueryWrapper<SysCourse>()
                            .eq(SysCourse::getSchoolId, schoolId)
                            .eq(SysCourse::getStatus, "ENABLED"))
                    .stream().map(SysCourse::getId).toList();
            if (courseIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, page, size);
            }
            textbookIds = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                            .in(SysCourseTextbook::getCourseId, courseIds))
                    .stream().map(SysCourseTextbook::getTextbookId).distinct().toList();
            if (textbookIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, page, size);
            }
        }
        LambdaQueryWrapper<SysTextbook> q = new LambdaQueryWrapper<SysTextbook>()
                .eq(SysTextbook::getStatus, "ENABLED")
                .in(textbookIds != null, SysTextbook::getId, textbookIds)
                .eq(isbn != null && !isbn.isBlank(), SysTextbook::getIsbn13, isbn)
                .and(keyword != null && !keyword.isBlank(), w -> w
                        .like(SysTextbook::getTitle, keyword)
                        .or().like(SysTextbook::getAuthor, keyword)
                        .or().like(SysTextbook::getPublisher, keyword))
                .orderByAsc(SysTextbook::getId);
        return PageResult.of(textbookMapper.selectPage(Page.of(page, size), q));
    }

    public SysTextbook textbook(Long id) {
        SysTextbook b = textbookMapper.selectById(id);
        if (b == null) {
            throw BizException.notFound("教材不存在");
        }
        return b;
    }

    /**
     * 定价参考：取当前在售与该教材历史成交价，给出 min / max / avg / 样本数与建议价（均价 8 折）。
     */
    public Map<String, Object> priceIndex(Long textbookId) {
        List<BigDecimal> prices = new ArrayList<>();
        listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                        .eq(BizListing::getTextbookId, textbookId)
                        .in(BizListing::getStatus, "ON_SALE", "LOCKED", "SOLD")
                        .orderByDesc(BizListing::getId)
                        .last("limit 200"))
                .forEach(l -> {
                    if (l.getPrice() != null) {
                        prices.add(l.getPrice());
                    }
                });

        Map<String, Object> result = new LinkedHashMap<>();
        if (prices.isEmpty()) {
            SysTextbook b = textbook(textbookId);
            BigDecimal list = b.getPrice() == null ? BigDecimal.ZERO : b.getPrice();
            result.put("min", list.multiply(new BigDecimal("0.30")).setScale(2, RoundingMode.HALF_UP));
            result.put("max", list.multiply(new BigDecimal("0.60")).setScale(2, RoundingMode.HALF_UP));
            result.put("avg", list.multiply(new BigDecimal("0.45")).setScale(2, RoundingMode.HALF_UP));
            result.put("count", 0);
            result.put("suggest", list.multiply(new BigDecimal("0.40")).setScale(2, RoundingMode.HALF_UP));
            result.put("basis", "LIST_PRICE");
            return result;
        }
        BigDecimal min = prices.stream().min(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        BigDecimal max = prices.stream().max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
        BigDecimal sum = prices.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal avg = sum.divide(new BigDecimal(prices.size()), 2, RoundingMode.HALF_UP);
        result.put("min", min);
        result.put("max", max);
        result.put("avg", avg);
        result.put("count", prices.size());
        result.put("suggest", avg.multiply(new BigDecimal("0.90")).setScale(2, RoundingMode.HALF_UP));
        result.put("basis", "MARKET");
        return result;
    }

    private Long bookIdOrThrow(Long id) {
        if (textbookMapper.selectById(id) == null) {
            throw BizException.notFound("教材不存在");
        }
        return id;
    }

    /**
     * 推荐：
     * 1) 已登录：按"收藏/买过的教材所在课程"召回同课程在售商品（ItemCF 的简化版，冷启动直接用课程热度）；
     * 2) 未登录或召回为空：按浏览量取热门在售商品。
     */
    public List<BizListing> recommend(Long userId, int limit) {
        return recommend(userId, null, limit);
    }

    /** 推荐带上学校过滤：切到某校后只看到本校在售商品。 */
    public List<BizListing> recommend(Long userId, Long schoolId, int limit) {
        int size = Math.min(Math.max(limit, 1), 30);
        List<Long> courseIds = new ArrayList<>();
        if (userId != null) {
            List<Long> listingIds = favoriteMapper.selectList(new LambdaQueryWrapper<BizFavorite>()
                            .eq(BizFavorite::getUserId, userId).last("limit 100"))
                    .stream().map(BizFavorite::getListingId).toList();
            if (!listingIds.isEmpty()) {
                listingMapper.selectBatchIds(listingIds).forEach(l -> {
                    if (l.getCourseId() != null) {
                        courseIds.add(l.getCourseId());
                    }
                });
            }
            ordersMapper.selectList(new LambdaQueryWrapper<BizOrders>()
                            .eq(BizOrders::getBuyerId, userId).last("limit 100"))
                    .forEach(o -> {
                        BizListing l = listingMapper.selectById(o.getListingId());
                        if (l != null && l.getCourseId() != null) {
                            courseIds.add(l.getCourseId());
                        }
                    });
        }
        List<Long> distinctCourses = courseIds.stream().distinct().toList();
        if (!distinctCourses.isEmpty()) {
            List<BizListing> byCourse = listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                    .eq(BizListing::getStatus, "ON_SALE")
                    .eq(schoolId != null && schoolId > 0, BizListing::getSchoolId, schoolId)
                    .in(BizListing::getCourseId, distinctCourses)
                    .ne(userId != null, BizListing::getSellerId, userId)
                    .orderByDesc(BizListing::getViewCount)
                    .orderByDesc(BizListing::getPublishedAt)
                    .last("limit " + size));
            if (!byCourse.isEmpty()) {
                return byCourse;
            }
        }
        return listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getStatus, "ON_SALE")
                .eq(schoolId != null && schoolId > 0, BizListing::getSchoolId, schoolId)
                .ne(userId != null, BizListing::getSellerId, userId)
                .orderByDesc(BizListing::getViewCount)
                .orderByDesc(BizListing::getPublishedAt)
                .last("limit " + size));
    }
}
