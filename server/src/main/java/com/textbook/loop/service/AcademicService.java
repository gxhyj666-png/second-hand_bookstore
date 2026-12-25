package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.common.RichTextSanitizer;
import com.textbook.loop.common.XlsxUtil;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.SysCourse;
import com.textbook.loop.domain.SysCourseGrade;
import com.textbook.loop.domain.SysCourseTextbook;
import com.textbook.loop.domain.SysGrade;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysSchoolCollege;
import com.textbook.loop.domain.SysSchoolMajor;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.domain.SysVerifyRecord;
import com.textbook.loop.dto.AcademicBindingReq;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizOrdersMapper;
import com.textbook.loop.mapper.SysCourseGradeMapper;
import com.textbook.loop.mapper.SysCourseMapper;
import com.textbook.loop.mapper.SysCourseTextbookMapper;
import com.textbook.loop.mapper.SysGradeMapper;
import com.textbook.loop.mapper.SysSchoolCollegeMapper;
import com.textbook.loop.mapper.SysSchoolMajorMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import com.textbook.loop.mapper.SysTextbookMapper;
import com.textbook.loop.mapper.SysUserMapper;
import com.textbook.loop.mapper.SysVerifyRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 教务端：只看本校数据。
 *
 * <p>权限由 {@code UserContext.requireAcademic()} 把关，这里再用 {@link #schoolIdOf} 把
 * 「教务账号绑定的学校」钉死——请求参数里的 schoolId 只对平台管理员生效，
 * 教务员改不了自己的校区，避免一个教务员审批别校学生。</p>
 */
@Service
public class AcademicService {

    private static final long MAX_SIZE = 50;

    private final SysUserMapper userMapper;
    private final SysVerifyRecordMapper verifyMapper;
    private final SysSchoolMapper schoolMapper;
    private final SysSchoolCollegeMapper collegeMapper;
    private final SysSchoolMajorMapper majorMapper;
    private final SysCourseMapper courseMapper;
    private final SysCourseTextbookMapper mappingMapper;
    private final SysTextbookMapper textbookMapper;
    private final BizListingMapper listingMapper;
    private final BizOrdersMapper ordersMapper;
    private final UserRoleService userRoleService;
    private final AdminService adminService;
    private final CatalogService catalogService;
    private final SysGradeMapper gradeMapper;
    private final SysCourseGradeMapper courseGradeMapper;

    public AcademicService(SysUserMapper userMapper, SysVerifyRecordMapper verifyMapper,
                           SysSchoolMapper schoolMapper, SysSchoolCollegeMapper collegeMapper,
                           SysSchoolMajorMapper majorMapper, SysCourseMapper courseMapper,
                           SysCourseTextbookMapper mappingMapper, SysTextbookMapper textbookMapper,
                           BizListingMapper listingMapper, BizOrdersMapper ordersMapper,
                           UserRoleService userRoleService, AdminService adminService,
                           CatalogService catalogService, SysGradeMapper gradeMapper,
                           SysCourseGradeMapper courseGradeMapper) {
        this.gradeMapper = gradeMapper;
        this.courseGradeMapper = courseGradeMapper;
        this.userMapper = userMapper;
        this.verifyMapper = verifyMapper;
        this.schoolMapper = schoolMapper;
        this.collegeMapper = collegeMapper;
        this.majorMapper = majorMapper;
        this.courseMapper = courseMapper;
        this.mappingMapper = mappingMapper;
        this.textbookMapper = textbookMapper;
        this.listingMapper = listingMapper;
        this.ordersMapper = ordersMapper;
        this.userRoleService = userRoleService;
        this.adminService = adminService;
        this.catalogService = catalogService;
    }

    /** 教务账号只能用自己绑定的学校；平台管理员（无 ACADEMIC 身份）可以传 schoolId 看任意学校。 */
    public long schoolIdOf(Long userId, Long requested) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.unauthorized("请先登录");
        }
        boolean academic = userRoleService.has(userId, "ACADEMIC");
        if (academic) {
            if (user.getSchoolId() == null || user.getSchoolId() <= 0) {
                throw BizException.conflict("教务账号未绑定学校，请联系平台管理员");
            }
            return user.getSchoolId();
        }
        if (requested != null && requested <= 0) {
            throw BizException.badRequest("schoolId 必须大于 0");
        }
        if (requested != null) {
            return requested;
        }
        if (user.getSchoolId() != null && user.getSchoolId() > 0) {
            return user.getSchoolId();
        }
        return defaultSchoolId();
    }

    private long defaultSchoolId() {
        List<SysSchool> schools = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>()
                .eq(SysSchool::getStatus, "ENABLED").orderByAsc(SysSchool::getId).last("limit 1"));
        return schools.isEmpty() ? 1L : schools.get(0).getId();
    }

    // ------------------------------------------------------------------ 两级教务数据域（校级 / 院级）

    /** 数据域：校级（collegeScoped=false）看全校；院级（restricted=true）只看绑定学院。 */
    private static final class Scope {
        long schoolId;
        long collegeId;
        String collegeName = "";
        boolean collegeScoped;
        String level = "SCHOOL";
        boolean restricted;
    }

    private Scope scopeOf(Long userId, Long requestedSchoolId, Long requestedCollegeId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.unauthorized("请先登录");
        }
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        Scope scope = new Scope();
        scope.schoolId = schoolId;
        boolean academic = userRoleService.has(userId, "ACADEMIC");
        if (academic && "COLLEGE".equalsIgnoreCase(user.getAcademicLevel())) {
            long cid = user.getAcademicCollegeId() == null ? 0L : user.getAcademicCollegeId();
            if (cid <= 0) {
                throw BizException.conflict("院级教务未绑定二级学院，请联系平台管理员");
            }
            SysSchoolCollege college = collegeMapper.selectById(cid);
            if (college == null || !college.getSchoolId().equals(schoolId)) {
                throw BizException.conflict("院级教务绑定的二级学院不存在，请联系平台管理员");
            }
            scope.collegeId = cid;
            scope.collegeName = college.getName();
            scope.collegeScoped = true;
            scope.level = "COLLEGE";
            scope.restricted = true;
            return scope;
        }
        if (requestedCollegeId != null && requestedCollegeId > 0) {
            SysSchoolCollege college = collegeMapper.selectById(requestedCollegeId);
            if (college == null || !college.getSchoolId().equals(schoolId)) {
                throw BizException.notFound("学院不存在");
            }
            scope.collegeId = college.getId();
            scope.collegeName = college.getName();
            scope.collegeScoped = true;
        }
        return scope;
    }

    /** 院级教务不能改学校级设置（学院设置 / 学校年级 / 学校信息），平台管理员不受限。 */
    private void requireSchoolLevel(Long userId, String message) {
        SysUser user = userMapper.selectById(userId);
        if (user != null && userRoleService.has(userId, "ACADEMIC")
                && "COLLEGE".equalsIgnoreCase(user.getAcademicLevel())) {
            throw BizException.forbidden(message);
        }
    }

    private List<SysCourse> coursesOf(Scope scope) {
        return courseMapper.selectList(new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getSchoolId, scope.schoolId)
                .eq(scope.collegeScoped, SysCourse::getCollege, scope.collegeName));
    }

    private List<Long> courseIdsOf(Scope scope) {
        return coursesOf(scope).stream().map(SysCourse::getId).toList();
    }

    private List<Long> listingsOf(Scope scope) {
        LambdaQueryWrapper<BizListing> q = new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getSchoolId, scope.schoolId);
        if (scope.collegeScoped) {
            List<Long> courseIds = courseIdsOf(scope);
            if (courseIds.isEmpty()) {
                return List.of();
            }
            q.in(BizListing::getCourseId, courseIds);
        }
        return listingMapper.selectList(q).stream().map(BizListing::getId).toList();
    }

    private List<Long> verifyUserIds(Scope scope) {
        return userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getSchoolId, scope.schoolId)
                        .eq(scope.collegeScoped, SysUser::getCollege, scope.collegeName)
                        .in(SysUser::getRole, "STUDENT", "LEADER"))
                .stream().map(SysUser::getId).toList();
    }

    /** 当前教务的数据域上下文：学校、级别、学院；前端各页标题与学院筛选都用它。 */
    public Map<String, Object> context(Long userId, Long requestedSchoolId, Long requestedCollegeId) {
        Scope scope = scopeOf(userId, requestedSchoolId, requestedCollegeId);
        SysSchool school = requireSchool(scope.schoolId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schoolId", scope.schoolId);
        out.put("schoolName", school.getName());
        out.put("schoolCode", school.getCode() == null ? "" : school.getCode());
        out.put("level", scope.level);
        out.put("restricted", scope.restricted);
        out.put("collegeId", scope.collegeId);
        out.put("collegeName", scope.collegeName);
        List<Map<String, Object>> colleges = new ArrayList<>();
        List<SysSchoolCollege> list = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, scope.schoolId)
                .eq(scope.restricted, SysSchoolCollege::getId, scope.collegeId)
                .orderByAsc(SysSchoolCollege::getSortNo)
                .orderByAsc(SysSchoolCollege::getId));
        List<SysSchoolMajor> allMajors = majorMapper.selectList(new LambdaQueryWrapper<SysSchoolMajor>()
                .eq(SysSchoolMajor::getSchoolId, scope.schoolId)
                .orderByAsc(SysSchoolMajor::getSortNo)
                .orderByAsc(SysSchoolMajor::getId));
        for (SysSchoolCollege c : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", c.getId());
            item.put("code", c.getCode() == null ? "" : c.getCode());
            item.put("name", c.getName());
            List<Map<String, Object>> majors = new ArrayList<>();
            for (SysSchoolMajor m : allMajors) {
                if (!c.getId().equals(m.getCollegeId())) {
                    continue;
                }
                Map<String, Object> mi = new LinkedHashMap<>();
                mi.put("id", m.getId());
                mi.put("code", m.getCode() == null ? "" : m.getCode());
                mi.put("name", m.getName());
                majors.add(mi);
            }
            item.put("majors", majors);
            colleges.add(item);
        }
        out.put("colleges", colleges);
        return out;
    }

    /** 总览：本校学生数、待审认证、在售商品、成交单数与金额、平台服务费。 */
    public Map<String, Object> overview(Long userId, Long requestedSchoolId) {
        return overview(userId, requestedSchoolId, null);
    }

    public Map<String, Object> overview(Long userId, Long requestedSchoolId, Long requestedCollegeId) {
        Scope scope = scopeOf(userId, requestedSchoolId, requestedCollegeId);
        long schoolId = scope.schoolId;
        SysSchool school = schoolMapper.selectById(schoolId);

        long students = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getSchoolId, schoolId)
                .eq(SysUser::getRole, "STUDENT")
                .eq(scope.collegeScoped, SysUser::getCollege, scope.collegeName));
        long pendingVerifies = 0;
        List<Long> verifyUserIds = verifyUserIds(scope);
        if (!verifyUserIds.isEmpty()) {
            pendingVerifies = verifyMapper.selectCount(new LambdaQueryWrapper<SysVerifyRecord>()
                    .eq(SysVerifyRecord::getVerifyType, "STUDENT")
                    .eq(SysVerifyRecord::getStatus, "PENDING")
                    .in(SysVerifyRecord::getUserId, verifyUserIds));
        }
        LambdaQueryWrapper<BizListing> listingQ = new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getSchoolId, schoolId)
                .eq(BizListing::getStatus, "ON_SALE");
        if (scope.collegeScoped) {
            List<Long> courseIds = courseIdsOf(scope);
            if (courseIds.isEmpty()) {
                listingQ.eq(BizListing::getId, -1L);
            } else {
                listingQ.in(BizListing::getCourseId, courseIds);
            }
        }
        long onSale = listingMapper.selectCount(listingQ);

        List<Long> listingIds = listingsOf(scope);
        long orders = 0;
        BigDecimal gmv = BigDecimal.ZERO;
        BigDecimal fee = BigDecimal.ZERO;
        if (!listingIds.isEmpty()) {
            List<BizOrders> rows = ordersMapper.selectList(new LambdaQueryWrapper<BizOrders>()
                    .in(BizOrders::getListingId, listingIds)
                    .in(BizOrders::getStatus, "COMPLETED", "WAIT_VERIFY", "MEET_PENDING", "PENDING_PAY"));
            orders = rows.size();
            for (BizOrders o : rows) {
                if ("COMPLETED".equals(o.getStatus()) && o.getAmount() != null) {
                    gmv = gmv.add(o.getAmount());
                }
                if (o.getCommission() != null && !"REFUNDED".equals(o.getFeeStatus())) {
                    fee = fee.add(o.getCommission());
                }
            }
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("schoolId", schoolId);
        map.put("schoolName", school == null ? "" : school.getName());
        map.put("city", school == null ? "" : school.getCity());
        map.put("level", scope.level);
        map.put("restricted", scope.restricted);
        map.put("collegeId", scope.collegeId);
        map.put("collegeName", scope.collegeName);
        map.put("collegeCount", scope.restricted ? 1L : collegeMapper.selectCount(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)));
        map.put("studentCount", students);
        map.put("pendingVerifies", pendingVerifies);
        map.put("onSaleListings", onSale);
        map.put("orderCount", orders);
        map.put("gmv", gmv.setScale(2, RoundingMode.HALF_UP));
        map.put("platformFee", fee.setScale(2, RoundingMode.HALF_UP));
        return map;
    }

    /** 学生认证审核队列：只列本校学生的认证记录。 */
    public PageResult<Map<String, Object>> verifies(Long userId, Long requestedSchoolId, String status,
                                                    long page, long size) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        List<Long> userIds = verifyUserIds(scope);
        if (userIds.isEmpty()) {
            return new PageResult<>(List.of(), 0, page, size);
        }
        Page<SysVerifyRecord> result = verifyMapper.selectPage(Page.of(page, clampSize(size)),
                new LambdaQueryWrapper<SysVerifyRecord>()
                        .eq(SysVerifyRecord::getVerifyType, "STUDENT")
                        .eq(status != null && !status.isBlank(), SysVerifyRecord::getStatus, status)
                        .in(SysVerifyRecord::getUserId, userIds)
                        .orderByDesc(SysVerifyRecord::getId));
        if (result.getRecords().isEmpty()) {
            return new PageResult<>(List.of(), result.getTotal(), page, size);
        }
        Map<Long, SysUser> users = userMapper.selectBatchIds(
                        result.getRecords().stream().map(SysVerifyRecord::getUserId).distinct().toList())
                .stream().collect(Collectors.toMap(SysUser::getId, Function.identity()));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysVerifyRecord record : result.getRecords()) {
            SysUser student = users.get(record.getUserId());
            if (student == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("recordId", record.getId());
            row.put("userId", student.getId());
            row.put("realName", student.getRealName());
            row.put("nickname", student.getNickname());
            row.put("phone", maskPhone(student.getPhone()));
            row.put("studentNo", student.getStudentNo());
            row.put("college", student.getCollege());
            row.put("major", student.getMajor());
            row.put("grade", student.getGrade());
            row.put("idVerified", student.getIdVerified());
            row.put("verifyState", student.getVerifyState());
            row.put("status", record.getStatus());
            row.put("provider", record.getProvider());
            row.put("submittedAt", record.getCreatedAt());
            row.put("studentCardCover", student.getStudentCardCover());
            row.put("studentCardInfo", student.getStudentCardInfo());
            rows.add(row);
        }
        return new PageResult<>(rows, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 教务审核学生认证：复用平台的通过/驳回逻辑，但只允许操作本校学生。 */
    @Transactional
    public void reviewVerify(Long userId, Long targetUserId, boolean approved, String reason) {
        SysUser target = userMapper.selectById(targetUserId);
        if (target == null) {
            throw BizException.notFound("用户不存在");
        }
        Scope scope = scopeOf(userId, null, null);
        if (target.getSchoolId() == null || !target.getSchoolId().equals(scope.schoolId)) {
            throw BizException.forbidden("只能审核本校学生的认证");
        }
        if (scope.restricted && (target.getCollege() == null || !target.getCollege().equals(scope.collegeName))) {
            throw BizException.forbidden("只能审核本学院学生的认证");
        }
        adminService.verifyStudent(userId, targetUserId, approved, reason);
        // 学生的审核结论同步回认证记录，列表按 PENDING / PASS / REJECT 筛选才对得上
        SysVerifyRecord latest = verifyMapper.selectOne(new LambdaQueryWrapper<SysVerifyRecord>()
                .eq(SysVerifyRecord::getUserId, targetUserId)
                .eq(SysVerifyRecord::getVerifyType, "STUDENT")
                .orderByDesc(SysVerifyRecord::getId)
                .last("limit 1"));
        if (latest != null) {
            latest.setStatus(approved ? "PASS" : "REJECT");
            latest.setResult(reason == null || reason.isBlank()
                    ? (approved ? "教务审核通过" : "教务审核驳回")
                    : reason);
            verifyMapper.updateById(latest);
        }
    }

    /** 本院系列表（含专业），教务端维护院校专业用。 */
    public List<Map<String, Object>> colleges(Long userId, Long requestedSchoolId) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        long schoolId = scope.schoolId;
        List<SysSchoolCollege> colleges = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)
                .eq(scope.restricted, SysSchoolCollege::getId, scope.collegeId)
                .orderByAsc(SysSchoolCollege::getSortNo)
                .orderByAsc(SysSchoolCollege::getId));
        List<SysSchoolMajor> majors = majorMapper.selectList(new LambdaQueryWrapper<SysSchoolMajor>()
                .eq(SysSchoolMajor::getSchoolId, schoolId)
                .orderByAsc(SysSchoolMajor::getSortNo)
                .orderByAsc(SysSchoolMajor::getId));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysSchoolCollege college : colleges) {
            List<Map<String, Object>> items = majors.stream()
                    .filter(m -> m.getCollegeId().equals(college.getId()))
                    .map(m -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("id", m.getId());
                        item.put("code", m.getCode() == null ? "" : m.getCode());
                        item.put("name", m.getName());
                        return item;
                    }).toList();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", college.getId());
            row.put("code", college.getCode() == null ? "" : college.getCode());
            row.put("name", college.getName());
            row.put("majors", items);
            rows.add(row);
        }
        return rows;
    }

    @Transactional
    public SysSchoolCollege addCollege(Long userId, Long requestedSchoolId, String name) {
        return addCollege(userId, requestedSchoolId, name, null);
    }

    @Transactional
    public SysSchoolCollege addCollege(Long userId, Long requestedSchoolId, String name, String code) {
        requireSchoolLevel(userId, "院级教务不能维护二级学院设置");
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        String clean = requireName(name, "学院名称不能为空");
        if (clean.length() > 64) {
            throw BizException.badRequest("学院名称不能超过64个字符");
        }
        if (collegeMapper.selectCount(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)
                .eq(SysSchoolCollege::getName, clean)) > 0) {
            throw BizException.conflict("学院已存在");
        }
        int sort = nextCollegeSort(schoolId);
        String cleanCode = normalizeCode(code, 32);
        if (cleanCode.isEmpty()) {
            cleanCode = nextCollegeCode(schoolId, sort);
        } else {
            checkCollegeCodeDuplicate(schoolId, cleanCode, null);
        }
        SysSchoolCollege college = new SysSchoolCollege();
        college.setSchoolId(schoolId);
        college.setName(clean);
        college.setCode(cleanCode);
        college.setSortNo(sort);
        collegeMapper.insert(college);
        return college;
    }

    private int nextCollegeSort(long schoolId) {
        List<SysSchoolCollege> all = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)
                .orderByDesc(SysSchoolCollege::getSortNo)
                .last("limit 1"));
        return all.isEmpty() || all.get(0).getSortNo() == null ? 0 : all.get(0).getSortNo() + 1;
    }

    /** 未填学院编码时按排序号自动编号（01、02…，跳过已占用）。 */
    private String nextCollegeCode(long schoolId, int sort) {
        int seq = sort + 1;
        while (true) {
            String candidate = String.format("%02d", seq);
            long dup = collegeMapper.selectCount(new LambdaQueryWrapper<SysSchoolCollege>()
                    .eq(SysSchoolCollege::getSchoolId, schoolId)
                    .eq(SysSchoolCollege::getCode, candidate));
            if (dup == 0) {
                return candidate;
            }
            seq++;
        }
    }

    private void checkCollegeCodeDuplicate(long schoolId, String code, Long selfId) {
        if (code == null || code.isBlank()) {
            return;
        }
        long dup = collegeMapper.selectCount(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)
                .eq(SysSchoolCollege::getCode, code)
                .ne(selfId != null, SysSchoolCollege::getId, selfId));
        if (dup > 0) {
            throw BizException.conflict("学院编码已存在：" + code);
        }
    }

    private static String normalizeCode(String raw, int maxLen) {
        String code = raw == null ? "" : raw.trim();
        if (code.length() > maxLen) {
            throw BizException.badRequest("编码不能超过" + maxLen + "个字符");
        }
        return code;
    }

    @Transactional
    public void renameCollege(Long userId, Long collegeId, String name) {
        renameCollege(userId, collegeId, name, null);
    }

    @Transactional
    public void renameCollege(Long userId, Long collegeId, String name, String code) {
        requireSchoolLevel(userId, "院级教务不能维护二级学院设置");
        SysSchoolCollege college = ownedCollege(userId, collegeId);
        if (name != null && !name.isBlank()) {
            String clean = name.trim();
            if (clean.length() > 64) {
                throw BizException.badRequest("学院名称不能超过64个字符");
            }
            if (!clean.equals(college.getName()) && collegeMapper.selectCount(new LambdaQueryWrapper<SysSchoolCollege>()
                    .eq(SysSchoolCollege::getSchoolId, college.getSchoolId())
                    .eq(SysSchoolCollege::getName, clean).ne(SysSchoolCollege::getId, collegeId)) > 0) {
                throw BizException.conflict("学院已存在");
            }
            college.setName(clean);
        }
        if (code != null) {
            String cleanCode = normalizeCode(code, 32);
            checkCollegeCodeDuplicate(college.getSchoolId(), cleanCode, college.getId());
            college.setCode(cleanCode);
        }
        collegeMapper.updateById(college);
    }

    @Transactional
    public void deleteCollege(Long userId, Long collegeId) {
        requireSchoolLevel(userId, "院级教务不能维护二级学院设置");
        SysSchoolCollege college = ownedCollege(userId, collegeId);
        long majors = majorMapper.selectCount(new LambdaQueryWrapper<SysSchoolMajor>()
                .eq(SysSchoolMajor::getCollegeId, college.getId()));
        if (majors > 0) {
            throw BizException.conflict("该学院下还有专业，请先删除专业");
        }
        collegeMapper.deleteById(college.getId());
    }

    private SysSchoolCollege ownedCollege(Long userId, Long collegeId) {
        SysSchoolCollege college = collegeMapper.selectById(collegeId);
        if (college == null) {
            throw BizException.notFound("学院不存在");
        }
        long schoolId = schoolIdOf(userId, null);
        if (!college.getSchoolId().equals(schoolId)) {
            throw BizException.forbidden("只能维护本校的学院");
        }
        return college;
    }

    @Transactional
    public SysSchoolMajor addMajor(Long userId, Long collegeId, String name) {
        return addMajor(userId, collegeId, name, null);
    }

    @Transactional
    public SysSchoolMajor addMajor(Long userId, Long collegeId, String name, String code) {
        Scope scope = scopeOf(userId, null, null);
        if (scope.restricted && (scope.collegeId <= 0 || !Long.valueOf(scope.collegeId).equals(collegeId))) {
            throw BizException.forbidden("院级教务只能维护本学院的专业");
        }
        SysSchoolCollege college = ownedCollege(userId, collegeId);
        String clean = requireName(name, "专业名称不能为空");
        if (clean.length() > 64) {
            throw BizException.badRequest("专业名称不能超过64个字符");
        }
        if (majorMapper.selectCount(new LambdaQueryWrapper<SysSchoolMajor>()
                .eq(SysSchoolMajor::getCollegeId, collegeId)
                .eq(SysSchoolMajor::getName, clean)) > 0) {
            throw BizException.conflict("专业已存在");
        }
        String cleanCode = normalizeCode(code, 32);
        checkMajorCodeDuplicate(college.getSchoolId(), cleanCode, null);
        SysSchoolMajor major = new SysSchoolMajor();
        major.setSchoolId(college.getSchoolId());
        major.setCollegeId(collegeId);
        major.setName(clean);
        major.setCode(cleanCode);
        major.setSortNo(0);
        majorMapper.insert(major);
        return major;
    }

    private void checkMajorCodeDuplicate(long schoolId, String code, Long selfId) {
        if (code == null || code.isBlank()) {
            return;
        }
        long dup = majorMapper.selectCount(new LambdaQueryWrapper<SysSchoolMajor>()
                .eq(SysSchoolMajor::getSchoolId, schoolId)
                .eq(SysSchoolMajor::getCode, code)
                .ne(selfId != null, SysSchoolMajor::getId, selfId));
        if (dup > 0) {
            throw BizException.conflict("专业代码已存在：" + code);
        }
    }

    /** 修改专业名称 / 教育部专业代码。 */
    @Transactional
    public SysSchoolMajor updateMajor(Long userId, Long majorId, String name, String code) {
        SysSchoolMajor major = majorId == null ? null : majorMapper.selectById(majorId);
        if (major == null) {
            throw BizException.notFound("专业不存在");
        }
        Scope scope = scopeOf(userId, null, null);
        if (!major.getSchoolId().equals(scope.schoolId)) {
            throw BizException.forbidden("只能维护本校的专业");
        }
        if (scope.restricted && (major.getCollegeId() == null || major.getCollegeId() != scope.collegeId)) {
            throw BizException.forbidden("院级教务只能维护本学院的专业");
        }
        if (name != null && !name.isBlank()) {
            String clean = name.trim();
            if (clean.length() > 64) {
                throw BizException.badRequest("专业名称不能超过64个字符");
            }
            if (!clean.equals(major.getName()) && majorMapper.selectCount(new LambdaQueryWrapper<SysSchoolMajor>()
                    .eq(SysSchoolMajor::getCollegeId, major.getCollegeId())
                    .eq(SysSchoolMajor::getName, clean).ne(SysSchoolMajor::getId, majorId)) > 0) {
                throw BizException.conflict("专业已存在");
            }
            major.setName(clean);
        }
        if (code != null) {
            String cleanCode = normalizeCode(code, 32);
            checkMajorCodeDuplicate(major.getSchoolId(), cleanCode, majorId);
            major.setCode(cleanCode);
        }
        majorMapper.updateById(major);
        return major;
    }

    @Transactional
    public void deleteMajor(Long userId, Long majorId) {
        SysSchoolMajor major = majorMapper.selectById(majorId);
        if (major == null) {
            throw BizException.notFound("专业不存在");
        }
        Scope scope = scopeOf(userId, null, null);
        if (!major.getSchoolId().equals(scope.schoolId)) {
            throw BizException.forbidden("只能维护本校的专业");
        }
        if (scope.restricted && (major.getCollegeId() == null || major.getCollegeId() != scope.collegeId)) {
            throw BizException.forbidden("院级教务只能维护本学院的专业");
        }
        majorMapper.deleteById(majorId);
    }

    /** 本校教材（经课程映射），教务端「教材维护」列表。 */
    public PageResult<SysTextbook> textbooks(Long userId, Long requestedSchoolId, String keyword,
                                             long page, long size) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        return catalogService.textbooks(keyword, null, schoolId, page, clampSize(size));
    }

    /**
     * 批量导入教材：一行一本，逗号或制表符分隔，列顺序
     * {@code isbn,title,author,publisher,edition,price,courseCode}，首行表头可省略。
     * 已存在的 ISBN 不覆盖（只补课程绑定），课程号必须是本校课程——宁可失败也不建错关联。
     */
    @Transactional
    public Map<String, Object> importTextbooks(Long userId, Long requestedSchoolId, String csv) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        if (csv == null || csv.isBlank()) {
            throw BizException.badRequest("导入内容为空");
        }
        int created = 0;
        int bound = 0;
        int skipped = 0;
        List<Map<String, Object>> failed = new ArrayList<>();
        String[] lines = csv.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] cols = line.split("[,\\t]");
            if (i == 0 && cols[0].trim().equalsIgnoreCase("isbn")) {
                continue;
            }
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("line", i + 1);
            error.put("raw", line);
            try {
                if (cols.length < 2) {
                    error.put("reason", "列数不足，至少需要 isbn 和书名");
                    failed.add(error);
                    continue;
                }
                String isbn = normalizeIsbn(cols[0]);
                String title = cols[1].trim();
                if (!isValidIsbn13(isbn)) {
                    error.put("reason", "ISBN 不合法（需 13 位且校验位正确）");
                    failed.add(error);
                    continue;
                }
                SysTextbook book = textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                        .eq(SysTextbook::getIsbn13, isbn).last("limit 1"));
                if (book == null) {
                    SysTextbook createdBook = new SysTextbook();
                    createdBook.setIsbn13(isbn);
                    createdBook.setTitle(title);
                    createdBook.setAuthor(cols.length > 2 ? cols[2].trim() : "");
                    createdBook.setPublisher(cols.length > 3 ? cols[3].trim() : "");
                    createdBook.setEdition(cols.length > 4 ? cols[4].trim() : "");
                    createdBook.setPrice(parsePrice(cols.length > 5 ? cols[5].trim() : ""));
                    createdBook.setCategory("通识");
                    createdBook.setCoverUrl("");
                    createdBook.setStatus("ENABLED");
                    textbookMapper.insert(createdBook);
                    created++;
                    book = createdBook;
                } else {
                    skipped++;
                }
                String courseCode = cols.length > 6 ? cols[6].trim() : "";
                if (!courseCode.isEmpty()) {
                    SysCourse course = courseMapper.selectOne(new LambdaQueryWrapper<SysCourse>()
                            .eq(SysCourse::getSchoolId, schoolId)
                            .eq(SysCourse::getCode, courseCode)
                            .last("limit 1"));
                    if (course == null) {
                        error.put("reason", "课程号不存在：" + courseCode);
                        failed.add(error);
                        continue;
                    }
                    if (mappingMapper.selectCount(new LambdaQueryWrapper<SysCourseTextbook>()
                            .eq(SysCourseTextbook::getCourseId, course.getId())
                            .eq(SysCourseTextbook::getTextbookId, book.getId())) == 0) {
                        SysCourseTextbook mapping = new SysCourseTextbook();
                        mapping.setCourseId(course.getId());
                        mapping.setTextbookId(book.getId());
                        mapping.setBindType("REQUIRED");
                        mapping.setTeacher(course.getTeacher());
                        mapping.setSemester(course.getTerm());
                        mapping.setSource("IMPORT");
                        mappingMapper.insert(mapping);
                        bound++;
                    }
                }
            } catch (Exception e) {
                error.put("reason", e.getMessage() == null ? "导入失败" : e.getMessage());
                failed.add(error);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        result.put("bound", bound);
        result.put("skipped", skipped);
        result.put("failed", failed);
        result.put("total", created + skipped + failed.size());
        return result;
    }

    private static String normalizeIsbn(String raw) {
        return raw.trim().replace("-", "").replace(" ", "");
    }

    /** 13 位 EAN-13 校验（同 IsbnService 的口径：先本地校验，绝不把别的书塞进教材库）。 */
    static boolean isValidIsbn13(String isbn) {
        if (isbn == null || !isbn.matches("\\d{13}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = isbn.charAt(i) - '0';
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        int check = (10 - sum % 10) % 10;
        return check == isbn.charAt(12) - '0';
    }

    private static BigDecimal parsePrice(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /** 本校成交明细：教务只想看本校学生卖的订单。 */
    public PageResult<Map<String, Object>> orders(Long userId, Long requestedSchoolId, long page, long size) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        List<Long> listingIds = listingsOf(scope);
        if (listingIds.isEmpty()) {
            return new PageResult<>(List.of(), 0, page, size);
        }
        Page<BizOrders> result = ordersMapper.selectPage(Page.of(page, clampSize(size)),
                new LambdaQueryWrapper<BizOrders>()
                        .in(BizOrders::getListingId, listingIds)
                        .orderByDesc(BizOrders::getId));
        if (result.getRecords().isEmpty()) {
            return new PageResult<>(List.of(), result.getTotal(), page, size);
        }
        Map<Long, BizListing> listings = listingMapper.selectBatchIds(
                        result.getRecords().stream().map(BizOrders::getListingId).distinct().toList())
                .stream().collect(Collectors.toMap(BizListing::getId, Function.identity()));
        Map<Long, SysUser> users = userMapper.selectBatchIds(result.getRecords().stream()
                        .flatMap(o -> java.util.stream.Stream.of(o.getBuyerId(), o.getSellerId()))
                        .distinct().toList())
                .stream().collect(Collectors.toMap(SysUser::getId, Function.identity()));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizOrders order : result.getRecords()) {
            BizListing listing = listings.get(order.getListingId());
            SysUser buyer = users.get(order.getBuyerId());
            SysUser seller = users.get(order.getSellerId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("orderNo", order.getOrderNo());
            row.put("title", listing == null ? "" : listing.getTitle());
            row.put("amount", order.getAmount());
            row.put("commission", order.getCommission());
            row.put("status", order.getStatus());
            row.put("buyer", buyer == null ? "" : buyer.getNickname());
            row.put("seller", seller == null ? "" : seller.getNickname());
            row.put("createdAt", order.getCreatedAt());
            row.put("completedAt", order.getCompletedAt());
            rows.add(row);
        }
        return new PageResult<>(rows, result.getTotal(), result.getCurrent(), result.getSize());
    }

    // ------------------------------------------------------------------ v1.4 学校 / 年级 / 财务

    private SysSchool requireSchool(long schoolId) {
        SysSchool school = schoolMapper.selectById(schoolId);
        if (school == null) {
            throw BizException.notFound("学校不存在");
        }
        return school;
    }

    /** v1.4 获取本校学校信息（含 intro/president/address/studentNum）。 */
    public Map<String, Object> school(Long userId, Long requestedSchoolId) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        return schoolView(requireSchool(schoolId));
    }

    private Map<String, Object> schoolView(SysSchool s) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", s.getId());
        row.put("name", s.getName());
        row.put("code", s.getCode() == null ? "" : s.getCode());
        row.put("province", s.getProvince());
        row.put("city", s.getCity());
        row.put("district", s.getDistrict());
        row.put("level", s.getLevel());
        row.put("batch", s.getBatch());
        row.put("tags", s.getTags());
        row.put("tagsList", tagsOf(s.getTags()));
        row.put("latitude", s.getLatitude());
        row.put("longitude", s.getLongitude());
        row.put("studentNum", s.getStudentNum());
        row.put("status", s.getStatus());
        row.put("intro", s.getIntro() == null ? "" : s.getIntro());
        row.put("president", s.getPresident() == null ? "" : s.getPresident());
        row.put("address", s.getAddress() == null ? "" : s.getAddress());
        return row;
    }

    /** v1.4 更新本校学校信息（null 或空串保持原值）；v1.5 起支持多标签与富文本介绍。 */
    @Transactional
    public Map<String, Object> updateSchool(Long userId, Long requestedSchoolId, String intro, String president,
                                            Integer studentNum, String address) {
        return updateSchool(userId, requestedSchoolId, intro, president, studentNum, address, null);
    }

    @Transactional
    public Map<String, Object> updateSchool(Long userId, Long requestedSchoolId, String intro, String president,
                                            Integer studentNum, String address, String tags) {
        requireSchoolLevel(userId, "院级教务不能修改学校信息");
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        SysSchool s = requireSchool(schoolId);
        if (intro != null && !intro.isBlank()) {
            if (intro.length() > 50000) {
                throw BizException.badRequest("学校介绍内容过长，最多 50000 个字符");
            }
            s.setIntro(RichTextSanitizer.sanitize(intro));
        }
        if (president != null && !president.isBlank()) {
            if (president.length() > 64) {
                throw BizException.badRequest("校长姓名不能超过64个字符");
            }
            s.setPresident(president.trim());
        }
        if (studentNum != null) {
            if (studentNum < 0) {
                throw BizException.badRequest("学生人数不能为负数");
            }
            s.setStudentNum(studentNum);
        }
        if (address != null && !address.isBlank()) {
            if (address.length() > 255) {
                throw BizException.badRequest("详细地址不能超过255个字符");
            }
            s.setAddress(address.trim());
        }
        if (tags != null) {
            s.setTags(RichTextSanitizer.normalizeTags(tags));
        }
        s.setUpdatedAt(LocalDateTime.now());
        schoolMapper.updateById(s);
        return schoolView(s);
    }

    private static List<String> tagsOf(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : raw.split("[,，、;；]")) {
            String t = part.trim();
            if (!t.isEmpty() && !out.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }

    /** v1.4 本校年级 + 平台通用年级。 */
    public List<Map<String, Object>> grades(Long userId, Long requestedSchoolId) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        List<SysGrade> list = gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                .in(SysGrade::getSchoolId, 0L, schoolId)
                .orderByAsc(SysGrade::getSort)
                .orderByAsc(SysGrade::getId));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysGrade g : list) {
            long sid = g.getSchoolId() == null ? 0L : g.getSchoolId();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", g.getId());
            row.put("schoolId", sid);
            row.put("name", g.getName());
            row.put("code", g.getCode() == null ? "" : g.getCode());
            row.put("sort", g.getSort() == null ? 0 : g.getSort());
            row.put("status", g.getStatus());
            row.put("own", sid == schoolId);
            rows.add(row);
        }
        return rows;
    }

    @Transactional
    public Map<String, Object> addGrade(Long userId, Long requestedSchoolId, String name, Integer sort) {
        return addGrade(userId, requestedSchoolId, name, sort, null);
    }

    @Transactional
    public Map<String, Object> addGrade(Long userId, Long requestedSchoolId, String name, Integer sort,
                                        String code) {
        requireSchoolLevel(userId, "院级教务不能维护学校年级");
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        requireSchool(schoolId);
        String n = requireName(name, "年级名称不能为空");
        if (n.length() > 32) {
            throw BizException.badRequest("年级名称不能超过32个字符");
        }
        long dup = gradeMapper.selectCount(new LambdaQueryWrapper<SysGrade>()
                .eq(SysGrade::getSchoolId, schoolId).eq(SysGrade::getName, n));
        if (dup > 0) {
            throw BizException.conflict("年级已存在");
        }
        String cleanCode = normalizeCode(code, 16);
        if (cleanCode.isEmpty()) {
            cleanCode = nextGradeCode(schoolId);
        } else {
            checkGradeCodeDuplicate(schoolId, cleanCode, null);
        }
        SysGrade g = new SysGrade();
        g.setSchoolId(schoolId);
        g.setName(n);
        g.setCode(cleanCode);
        g.setSort(sort == null ? 0 : sort);
        g.setStatus("ENABLED");
        gradeMapper.insert(g);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", g.getId());
        row.put("schoolId", schoolId);
        row.put("name", g.getName());
        row.put("code", g.getCode());
        row.put("sort", g.getSort());
        row.put("status", g.getStatus());
        row.put("own", true);
        return row;
    }

    /** 未填年级编码时取平台+本校已有最大数字编码 +1（平台 01-09 → 本校从 10 起）。 */
    private String nextGradeCode(long schoolId) {
        List<SysGrade> all = gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                .in(SysGrade::getSchoolId, 0L, schoolId));
        int max = 0;
        for (SysGrade g : all) {
            String c = g.getCode();
            if (c == null || c.isBlank()) {
                continue;
            }
            try {
                max = Math.max(max, Integer.parseInt(c.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        String candidate = String.format("%02d", max + 1);
        while (true) {
            long dup = gradeMapper.selectCount(new LambdaQueryWrapper<SysGrade>()
                    .in(SysGrade::getSchoolId, 0L, schoolId).eq(SysGrade::getCode, candidate));
            if (dup == 0) {
                return candidate;
            }
            max++;
            candidate = String.format("%02d", max + 1);
        }
    }

    private void checkGradeCodeDuplicate(long schoolId, String code, Long selfId) {
        if (code == null || code.isBlank()) {
            return;
        }
        long dup = gradeMapper.selectCount(new LambdaQueryWrapper<SysGrade>()
                .in(SysGrade::getSchoolId, 0L, schoolId)
                .eq(SysGrade::getCode, code)
                .ne(selfId != null, SysGrade::getId, selfId));
        if (dup > 0) {
            throw BizException.conflict("年级编码已存在：" + code);
        }
    }

    @Transactional
    public Map<String, Object> updateGrade(Long userId, Long requestedSchoolId, Long id, String name,
                                           Integer sort, String status) {
        return updateGrade(userId, requestedSchoolId, id, name, sort, status, null);
    }

    @Transactional
    public Map<String, Object> updateGrade(Long userId, Long requestedSchoolId, Long id, String name,
                                           Integer sort, String status, String code) {
        requireSchoolLevel(userId, "院级教务不能维护学校年级");
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        SysGrade g = id == null ? null : gradeMapper.selectById(id);
        if (g == null) {
            throw BizException.notFound("年级不存在");
        }
        long owner = g.getSchoolId() == null ? 0L : g.getSchoolId();
        if (owner <= 0) {
            throw BizException.forbidden("平台通用年级不可修改");
        }
        if (owner != schoolId) {
            throw BizException.forbidden("只能修改本校年级");
        }
        if (name != null) {
            String n = name.trim();
            if (n.isEmpty()) {
                throw BizException.badRequest("年级名称不能为空");
            }
            if (n.length() > 32) {
                throw BizException.badRequest("年级名称不能超过32个字符");
            }
            long dup = gradeMapper.selectCount(new LambdaQueryWrapper<SysGrade>()
                    .eq(SysGrade::getSchoolId, schoolId).eq(SysGrade::getName, n).ne(SysGrade::getId, id));
            if (dup > 0) {
                throw BizException.conflict("年级已存在");
            }
            g.setName(n);
        }
        if (sort != null) {
            g.setSort(sort);
        }
        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase();
            if (!"ENABLED".equals(st) && !"DISABLED".equals(st)) {
                throw BizException.badRequest("年级状态只能是 ENABLED 或 DISABLED");
            }
            g.setStatus(st);
        }
        if (code != null) {
            String cleanCode = normalizeCode(code, 16);
            checkGradeCodeDuplicate(schoolId, cleanCode, id);
            g.setCode(cleanCode);
        }
        g.setUpdatedAt(LocalDateTime.now());
        gradeMapper.updateById(g);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", g.getId());
        row.put("schoolId", owner);
        row.put("name", g.getName());
        row.put("code", g.getCode() == null ? "" : g.getCode());
        row.put("sort", g.getSort() == null ? 0 : g.getSort());
        row.put("status", g.getStatus());
        row.put("own", true);
        return row;
    }

    @Transactional
    public void deleteGrade(Long userId, Long requestedSchoolId, Long id) {
        requireSchoolLevel(userId, "院级教务不能维护学校年级");
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        SysGrade g = id == null ? null : gradeMapper.selectById(id);
        if (g == null) {
            throw BizException.notFound("年级不存在");
        }
        long owner = g.getSchoolId() == null ? 0L : g.getSchoolId();
        if (owner <= 0) {
            throw BizException.forbidden("平台通用年级不可删除");
        }
        if (owner != schoolId) {
            throw BizException.forbidden("只能删除本校年级");
        }
        gradeMapper.deleteById(id);
    }

    /** v1.4 本校财务聚合（全部在 Java 内按月分桶）。 */
    public Map<String, Object> finance(Long userId, Long requestedSchoolId, Integer months) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        long schoolId = scope.schoolId;
        SysSchool school = requireSchool(schoolId);
        int n = months == null || months <= 0 ? 6 : Math.min(months, 12);
        java.time.YearMonth thisMonth = java.time.YearMonth.now();
        java.time.YearMonth firstMonth = thisMonth.minusMonths(n - 1);
        LocalDateTime from = firstMonth.atDay(1).atStartOfDay();
        LocalDateTime to = thisMonth.plusMonths(1).atDay(1).atStartOfDay();

        List<String> validStatus = List.of("MEET_PENDING", "WAIT_VERIFY", "WAIT_CONFIRM", "COMPLETED",
                "REFUNDING", "REFUND_AGREED", "REFUNDED", "ARBITRATING");
        List<Long> listingIds = listingsOf(scope);
        List<BizOrders> orders = new ArrayList<>();
        if (!listingIds.isEmpty()) {
            orders = ordersMapper.selectList(new LambdaQueryWrapper<BizOrders>()
                    .in(BizOrders::getListingId, listingIds)
                    .in(BizOrders::getStatus, validStatus)
                    .ge(BizOrders::getCreatedAt, from)
                    .lt(BizOrders::getCreatedAt, to));
        }

        Map<java.time.YearMonth, Map<String, Object>> buckets = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            java.time.YearMonth ym = firstMonth.plusMonths(i);
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("key", ym.toString());
            b.put("label", ym.getYear() + "年" + ym.getMonthValue() + "月");
            b.put("orderCount", 0);
            b.put("gmv", BigDecimal.ZERO);
            b.put("commission", BigDecimal.ZERO);
            b.put("refundAmount", BigDecimal.ZERO);
            b.put("net", BigDecimal.ZERO);
            buckets.put(ym, b);
        }

        int orderCount = 0;
        int paidOrderCount = 0;
        BigDecimal gmv = BigDecimal.ZERO;
        BigDecimal commission = BigDecimal.ZERO;
        BigDecimal refundAmount = BigDecimal.ZERO;

        for (BizOrders o : orders) {
            if (o.getCreatedAt() == null) {
                continue;
            }
            java.time.YearMonth ym = java.time.YearMonth.from(o.getCreatedAt());
            Map<String, Object> b = buckets.get(ym);
            if (b == null) {
                continue;
            }
            BigDecimal amount = o.getAmount() == null ? BigDecimal.ZERO : o.getAmount();
            boolean paid = "PAID".equals(o.getFeeStatus());
            BigDecimal comm = paid && o.getCommission() != null ? o.getCommission() : BigDecimal.ZERO;
            boolean refunded = "REFUNDED".equals(o.getStatus());
            BigDecimal refund = refunded ? amount : BigDecimal.ZERO;

            orderCount++;
            gmv = gmv.add(amount);
            commission = commission.add(comm);
            refundAmount = refundAmount.add(refund);
            if (paid) {
                paidOrderCount++;
            }
            b.put("orderCount", ((Integer) b.get("orderCount")) + 1);
            b.put("gmv", ((BigDecimal) b.get("gmv")).add(amount));
            b.put("commission", ((BigDecimal) b.get("commission")).add(comm));
            b.put("refundAmount", ((BigDecimal) b.get("refundAmount")).add(refund));
            b.put("net", ((BigDecimal) b.get("gmv")).subtract((BigDecimal) b.get("refundAmount")));
        }

        for (Map<String, Object> b : buckets.values()) {
            b.put("gmv", ((BigDecimal) b.get("gmv")).setScale(2, RoundingMode.HALF_UP));
            b.put("commission", ((BigDecimal) b.get("commission")).setScale(2, RoundingMode.HALF_UP));
            b.put("refundAmount", ((BigDecimal) b.get("refundAmount")).setScale(2, RoundingMode.HALF_UP));
            b.put("net", ((BigDecimal) b.get("net")).setScale(2, RoundingMode.HALF_UP));
        }

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("orderCount", orderCount);
        totals.put("paidOrderCount", paidOrderCount);
        totals.put("gmv", gmv.setScale(2, RoundingMode.HALF_UP));
        totals.put("commission", commission.setScale(2, RoundingMode.HALF_UP));
        totals.put("refundAmount", refundAmount.setScale(2, RoundingMode.HALF_UP));
        totals.put("net", gmv.subtract(refundAmount).setScale(2, RoundingMode.HALF_UP));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schoolId", schoolId);
        out.put("schoolName", school.getName());
        out.put("level", scope.level);
        out.put("collegeId", scope.collegeId);
        out.put("collegeName", scope.collegeName);
        out.put("totals", totals);
        out.put("buckets", new ArrayList<>(buckets.values()));
        return out;
    }

    // ------------------------------------------------------------------ v1.5 教材—课程绑定 / 年级 / 导入

    /** 教材—课程绑定列表：按年级筛选课程，行是「课程 + 绑定教材」；课程按最新学期、最新创建时间排序。 */
    public PageResult<Map<String, Object>> bindings(Long userId, Long requestedSchoolId, Long requestedCollegeId,
                                                    Long gradeId, String keyword, long page, long size) {
        return bindings(userId, requestedSchoolId, requestedCollegeId, null, null, gradeId, keyword, page, size);
    }

    /** v1.6：可按专业 / 课程 / 年级筛选（逐级定位后在当前课程里看绑定）。 */
    public PageResult<Map<String, Object>> bindings(Long userId, Long requestedSchoolId, Long requestedCollegeId,
                                                    Long majorId, Long courseId, Long gradeId, String keyword,
                                                    long page, long size) {
        Scope scope = scopeOf(userId, requestedSchoolId, requestedCollegeId);
        List<SysCourse> courses = coursesOf(scope);
        if (courseId != null && courseId > 0) {
            courses = courses.stream().filter(c -> c.getId().equals(courseId)).toList();
        }
        if (majorId != null && majorId > 0) {
            SysSchoolMajor major = majorMapper.selectById(majorId);
            if (major == null || !major.getSchoolId().equals(scope.schoolId)) {
                return new PageResult<>(List.of(), 0, page, size);
            }
            courses = courses.stream().filter(c -> matchesMajor(c, major)).toList();
        }
        if (gradeId != null && gradeId > 0) {
            Set<Long> withGrade = courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                            .eq(SysCourseGrade::getGradeId, gradeId))
                    .stream().map(SysCourseGrade::getCourseId).collect(Collectors.toSet());
            courses = courses.stream().filter(c -> withGrade.contains(c.getId())).toList();
        }
        if (courses.isEmpty()) {
            return new PageResult<>(List.of(), 0, page, size);
        }
        List<Long> courseIds = courses.stream().map(SysCourse::getId).toList();
        List<SysCourseTextbook> binds = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                .in(SysCourseTextbook::getCourseId, courseIds));
        if (binds.isEmpty()) {
            return new PageResult<>(List.of(), 0, page, size);
        }
        Map<Long, SysTextbook> books = textbookMapper.selectBatchIds(
                        binds.stream().map(SysCourseTextbook::getTextbookId).distinct().toList())
                .stream().collect(Collectors.toMap(SysTextbook::getId, Function.identity()));
        Map<Long, List<SysCourseGrade>> gradesByCourse = new LinkedHashMap<>();
        for (SysCourseGrade cg : courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                .in(SysCourseGrade::getCourseId, courseIds))) {
            gradesByCourse.computeIfAbsent(cg.getCourseId(), k -> new ArrayList<>()).add(cg);
        }
        Map<Long, SysGrade> gradeMap = gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                        .in(SysGrade::getSchoolId, 0L, scope.schoolId))
                .stream().collect(Collectors.toMap(SysGrade::getId, Function.identity()));
        Map<Long, List<SysCourseTextbook>> bindsByCourse = binds.stream()
                .sorted(Comparator.comparing(SysCourseTextbook::getId))
                .collect(Collectors.groupingBy(SysCourseTextbook::getCourseId, LinkedHashMap::new, Collectors.toList()));

        List<SysCourse> sortedCourses = new ArrayList<>(courses);
        sortedCourses.sort(Comparator
                .comparing((SysCourse c) -> c.getTerm() == null ? "" : c.getTerm(), Comparator.reverseOrder())
                .thenComparing(c -> c.getCreatedAt() == null ? LocalDateTime.MIN : c.getCreatedAt(),
                        Comparator.reverseOrder())
                .thenComparing(SysCourse::getId, Comparator.reverseOrder()));

        String kw = keyword == null ? "" : keyword.trim().toLowerCase();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysCourse c : sortedCourses) {
            for (SysCourseTextbook b : bindsByCourse.getOrDefault(c.getId(), List.of())) {
                SysTextbook book = books.get(b.getTextbookId());
                List<SysCourseGrade> cgs = gradesByCourse.getOrDefault(c.getId(), List.of());
                List<Long> gids = cgs.stream().map(SysCourseGrade::getGradeId).distinct().toList();
                List<String> gnames = new ArrayList<>();
                List<String> gcodes = new ArrayList<>();
                for (Long gid : gids) {
                    SysGrade g = gradeMap.get(gid);
                    if (g != null) {
                        gnames.add(g.getName());
                        gcodes.add(g.getCode() == null ? "" : g.getCode());
                    }
                }
                if (!kw.isEmpty() && !matchesBindingKeyword(c, book, kw)) {
                    continue;
                }
                rows.add(bindingRow(c, b, book, gids, gnames, gcodes, collegeCodeOf(c), majorCodeOf(c)));
            }
        }
        long realSize = clampSize(size);
        long safePage = Math.max(1, page);
        long total = rows.size();
        long from = (safePage - 1) * realSize;
        List<Map<String, Object>> pageRows = from >= rows.size()
                ? new ArrayList<>() : new ArrayList<>(rows.subList((int) from,
                (int) Math.min(rows.size(), from + realSize)));
        return new PageResult<>(pageRows, total, safePage, realSize);
    }

    private static boolean matchesMajor(SysCourse c, SysSchoolMajor major) {
        if (c.getMajorId() != null && major.getId().equals(c.getMajorId())) {
            return true;
        }
        if (c.getMajor() == null || c.getMajor().isBlank()) {
            return false;
        }
        for (String part : c.getMajor().split("[,，、;；]")) {
            if (part.trim().equals(major.getName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesBindingKeyword(SysCourse c, SysTextbook book, String kw) {
        String hay = ((c.getCode() == null ? "" : c.getCode()) + " "
                + (c.getName() == null ? "" : c.getName()) + " "
                + (c.getTeacher() == null ? "" : c.getTeacher()) + " "
                + (c.getCollege() == null ? "" : c.getCollege()) + " "
                + (book == null ? "" : (book.getTitle() == null ? "" : book.getTitle()) + " "
                + (book.getIsbn13() == null ? "" : book.getIsbn13()) + " "
                + (book.getAuthor() == null ? "" : book.getAuthor()))).toLowerCase();
        return hay.contains(kw);
    }

    private Map<String, Object> bindingRow(SysCourse c, SysCourseTextbook b, SysTextbook book,
                                           List<Long> gradeIds, List<String> gradeNames) {
        return bindingRow(c, b, book, gradeIds, gradeNames, List.of(), "", "");
    }

    private Map<String, Object> bindingRow(SysCourse c, SysCourseTextbook b, SysTextbook book,
                                           List<Long> gradeIds, List<String> gradeNames,
                                           List<String> gradeCodes, String collegeCode, String majorCode) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("bindingId", b.getId());
        row.put("courseId", c.getId());
        row.put("courseCode", c.getCode());
        row.put("courseName", c.getName());
        row.put("college", c.getCollege() == null ? "" : c.getCollege());
        row.put("collegeId", c.getCollegeId() == null ? 0L : c.getCollegeId());
        row.put("collegeCode", collegeCode == null ? "" : collegeCode);
        row.put("major", c.getMajor() == null ? "" : c.getMajor());
        row.put("majorId", c.getMajorId() == null ? 0L : c.getMajorId());
        row.put("majorCode", majorCode == null ? "" : majorCode);
        row.put("term", c.getTerm());
        row.put("teacher", c.getTeacher());
        row.put("credit", c.getCredit());
        row.put("courseCreatedAt", c.getCreatedAt());
        row.put("textbookId", book == null ? null : book.getId());
        row.put("textbookIsbn13", book == null ? "" : book.getIsbn13());
        row.put("textbookTitle", book == null ? "" : book.getTitle());
        row.put("textbookAuthor", book == null ? "" : book.getAuthor());
        row.put("textbookPublisher", book == null ? "" : book.getPublisher());
        row.put("textbookEdition", book == null ? "" : book.getEdition());
        row.put("textbookPrice", book == null ? BigDecimal.ZERO : book.getPrice());
        row.put("textbookCoverUrl", book == null ? "" : book.getCoverUrl());
        row.put("bindType", b.getBindType());
        row.put("semester", b.getSemester());
        row.put("source", b.getSource());
        row.put("gradeIds", gradeIds);
        row.put("gradeNames", gradeNames);
        row.put("gradeCodes", gradeCodes == null ? List.of() : gradeCodes);
        row.put("createdAt", b.getCreatedAt());
        return row;
    }

    private static boolean matchesCourseKeyword(SysCourse c, String kw) {
        String hay = ((c.getCode() == null ? "" : c.getCode()) + " "
                + (c.getName() == null ? "" : c.getName()) + " "
                + (c.getTeacher() == null ? "" : c.getTeacher()) + " "
                + (c.getCollege() == null ? "" : c.getCollege()) + " "
                + (c.getMajor() == null ? "" : c.getMajor())).toLowerCase();
        return hay.contains(kw);
    }

    /** v1.6 逐级定位：学院 / 专业 / 年级筛选后的课程列表，带每门课绑定数与在售数量。 */
    public PageResult<Map<String, Object>> courses(Long userId, Long requestedSchoolId, Long requestedCollegeId,
                                                   Long majorId, Long gradeId, String keyword, long page, long size) {
        Scope scope = scopeOf(userId, requestedSchoolId, requestedCollegeId);
        List<SysCourse> courses = coursesOf(scope);
        if (majorId != null && majorId > 0) {
            SysSchoolMajor major = majorMapper.selectById(majorId);
            if (major == null || !major.getSchoolId().equals(scope.schoolId)) {
                return new PageResult<>(List.of(), 0, page, size);
            }
            courses = courses.stream().filter(c -> matchesMajor(c, major)).toList();
        }
        if (gradeId != null && gradeId > 0) {
            Set<Long> withGrade = courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                            .eq(SysCourseGrade::getGradeId, gradeId))
                    .stream().map(SysCourseGrade::getCourseId).collect(Collectors.toSet());
            courses = courses.stream().filter(c -> withGrade.contains(c.getId())).toList();
        }
        String kw = keyword == null ? "" : keyword.trim().toLowerCase();
        if (!kw.isEmpty()) {
            courses = courses.stream().filter(c -> matchesCourseKeyword(c, kw)).toList();
        }
        List<SysCourse> sorted = new ArrayList<>(courses);
        sorted.sort(Comparator
                .comparing((SysCourse c) -> c.getTerm() == null ? "" : c.getTerm(), Comparator.reverseOrder())
                .thenComparing(c -> c.getCreatedAt() == null ? LocalDateTime.MIN : c.getCreatedAt(),
                        Comparator.reverseOrder())
                .thenComparing(SysCourse::getId, Comparator.reverseOrder()));
        long realSize = clampSize(size);
        long safePage = Math.max(1, page);
        long total = sorted.size();
        long from = (safePage - 1) * realSize;
        List<SysCourse> pageCourses = from >= sorted.size() ? List.of()
                : new ArrayList<>(sorted.subList((int) from, (int) Math.min(sorted.size(), from + realSize)));
        return new PageResult<>(courseRows(scope, pageCourses), total, safePage, realSize);
    }

    /** 单门课程详情：课程信息 + 适用年级 + 绑定教材 + 在售商品（教务点课程进入的页面）。 */
    public Map<String, Object> courseDetail(Long userId, Long requestedSchoolId, Long requestedCollegeId,
                                            Long courseId) {
        Scope scope = scopeOf(userId, requestedSchoolId, requestedCollegeId);
        SysCourse course = courseId == null ? null : courseMapper.selectById(courseId);
        if (course == null) {
            throw BizException.notFound("课程不存在");
        }
        checkCourseInScope(scope, course);
        if (scope.collegeScoped && !matchesCollege(course, scope.collegeId, scope.collegeName)) {
            throw BizException.forbidden("课程不属于该学院");
        }
        Map<String, Object> row = courseRows(scope, List.of(course)).get(0);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("course", row);
        out.put("inSaleCount", row.get("inSaleCount"));
        out.put("bindingCount", row.get("bindingCount"));
        out.put("bindings", bindings(userId, requestedSchoolId, requestedCollegeId, null, course.getId(),
                null, null, 1, 50).records());
        List<BizListing> listings = listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getSchoolId, scope.schoolId)
                .eq(BizListing::getCourseId, course.getId())
                .eq(BizListing::getStatus, "ON_SALE")
                .orderByDesc(BizListing::getId)
                .last("limit 50"));
        List<Map<String, Object>> listingRows = new ArrayList<>();
        for (BizListing l : listings) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", l.getId());
            item.put("title", l.getTitle());
            item.put("price", l.getPrice());
            item.put("conditionLevel", l.getConditionLevel());
            item.put("coverUrl", l.getCoverUrl());
            item.put("status", l.getStatus());
            item.put("sellerId", l.getSellerId());
            item.put("createdAt", l.getCreatedAt());
            listingRows.add(item);
        }
        out.put("listings", listingRows);
        return out;
    }

    private static boolean matchesCollege(SysCourse c, long collegeId, String collegeName) {
        if (c.getCollegeId() != null && c.getCollegeId() > 0 && c.getCollegeId() == collegeId) {
            return true;
        }
        return c.getCollege() != null && c.getCollege().equals(collegeName);
    }

    /** 课程行（含学院/专业编码、适用年级、绑定数、在售数量）。 */
    private List<Map<String, Object>> courseRows(Scope scope, List<SysCourse> list) {
        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> ids = list.stream().map(SysCourse::getId).toList();
        Map<Long, SysSchoolCollege> colleges = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                        .eq(SysSchoolCollege::getSchoolId, scope.schoolId))
                .stream().collect(Collectors.toMap(SysSchoolCollege::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysSchoolMajor> majors = majorMapper.selectList(new LambdaQueryWrapper<SysSchoolMajor>()
                        .eq(SysSchoolMajor::getSchoolId, scope.schoolId))
                .stream().collect(Collectors.toMap(SysSchoolMajor::getId, Function.identity(), (a, b) -> a));
        Map<Long, List<SysCourseGrade>> gradesByCourse = new LinkedHashMap<>();
        for (SysCourseGrade cg : courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                .in(SysCourseGrade::getCourseId, ids))) {
            gradesByCourse.computeIfAbsent(cg.getCourseId(), k -> new ArrayList<>()).add(cg);
        }
        Map<Long, SysGrade> gradeMap = gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                        .in(SysGrade::getSchoolId, 0L, scope.schoolId))
                .stream().collect(Collectors.toMap(SysGrade::getId, Function.identity()));
        Map<Long, Long> inSale = new LinkedHashMap<>();
        for (BizListing l : listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getSchoolId, scope.schoolId)
                .eq(BizListing::getStatus, "ON_SALE")
                .in(BizListing::getCourseId, ids))) {
            inSale.merge(l.getCourseId(), 1L, Long::sum);
        }
        Map<Long, Long> bindCount = new LinkedHashMap<>();
        for (SysCourseTextbook b : mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                .in(SysCourseTextbook::getCourseId, ids))) {
            bindCount.merge(b.getCourseId(), 1L, Long::sum);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysCourse c : list) {
            SysSchoolCollege college = c.getCollegeId() != null && c.getCollegeId() > 0
                    ? colleges.get(c.getCollegeId()) : null;
            if (college == null && c.getCollege() != null) {
                for (SysSchoolCollege k : colleges.values()) {
                    if (k.getName().equals(c.getCollege())) {
                        college = k;
                        break;
                    }
                }
            }
            SysSchoolMajor major = c.getMajorId() != null && c.getMajorId() > 0 ? majors.get(c.getMajorId()) : null;
            if (major == null && c.getMajor() != null && !c.getMajor().isBlank()) {
                String firstName = c.getMajor().split("[,，、;；]")[0].trim();
                for (SysSchoolMajor k : majors.values()) {
                    if (k.getName().equals(firstName)) {
                        major = k;
                        break;
                    }
                }
            }
            List<Long> gids = gradesByCourse.getOrDefault(c.getId(), List.of()).stream()
                    .map(SysCourseGrade::getGradeId).distinct().toList();
            List<String> gnames = new ArrayList<>();
            List<String> gcodes = new ArrayList<>();
            for (Long gid : gids) {
                SysGrade g = gradeMap.get(gid);
                if (g != null) {
                    gnames.add(g.getName());
                    gcodes.add(g.getCode() == null ? "" : g.getCode());
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("code", c.getCode());
            row.put("name", c.getName());
            row.put("schoolId", c.getSchoolId());
            row.put("college", c.getCollege() == null ? "" : c.getCollege());
            row.put("collegeId", college == null ? (c.getCollegeId() == null ? 0L : c.getCollegeId()) : college.getId());
            row.put("collegeCode", college == null || college.getCode() == null ? "" : college.getCode());
            row.put("major", c.getMajor() == null ? "" : c.getMajor());
            row.put("majorId", major == null ? (c.getMajorId() == null ? 0L : c.getMajorId()) : major.getId());
            row.put("majorCode", major == null || major.getCode() == null ? "" : major.getCode());
            row.put("term", c.getTerm());
            row.put("teacher", c.getTeacher());
            row.put("credit", c.getCredit());
            row.put("status", c.getStatus());
            row.put("gradeIds", gids);
            row.put("gradeNames", gnames);
            row.put("gradeCodes", gcodes);
            row.put("bindingCount", bindCount.getOrDefault(c.getId(), 0L));
            row.put("inSaleCount", inSale.getOrDefault(c.getId(), 0L));
            row.put("createdAt", c.getCreatedAt());
            rows.add(row);
        }
        return rows;
    }

    private Map<String, Object> bindingRowById(Long bindingId) {
        SysCourseTextbook b = mappingMapper.selectById(bindingId);
        if (b == null) {
            throw BizException.notFound("绑定关系不存在");
        }
        SysCourse c = courseMapper.selectById(b.getCourseId());
        SysTextbook book = b.getTextbookId() == null ? null : textbookMapper.selectById(b.getTextbookId());
        List<SysCourseGrade> cgs = courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                .eq(SysCourseGrade::getCourseId, b.getCourseId()));
        List<Long> gids = cgs.stream().map(SysCourseGrade::getGradeId).distinct().toList();
        List<SysGrade> grades = gids.isEmpty() ? List.of() : gradeMapper.selectBatchIds(gids);
        Map<Long, SysGrade> gm = grades.stream().collect(Collectors.toMap(SysGrade::getId, Function.identity()));
        List<String> gnames = gids.stream().map(gm::get).filter(x -> x != null).map(SysGrade::getName).toList();
        List<String> gcodes = gids.stream().map(gm::get).filter(x -> x != null)
                .map(x -> x.getCode() == null ? "" : x.getCode()).toList();
        return bindingRow(c, b, book, gids, gnames, gcodes, collegeCodeOf(c), majorCodeOf(c));
    }

    private String collegeCodeOf(SysCourse c) {
        SysSchoolCollege college = c.getCollegeId() != null && c.getCollegeId() > 0
                ? collegeMapper.selectById(c.getCollegeId()) : null;
        if (college == null && c.getCollege() != null && !c.getCollege().isBlank()) {
            List<SysSchoolCollege> rows = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                    .eq(SysSchoolCollege::getSchoolId, c.getSchoolId())
                    .eq(SysSchoolCollege::getName, c.getCollege()).last("limit 1"));
            college = rows.isEmpty() ? null : rows.get(0);
        }
        return college == null || college.getCode() == null ? "" : college.getCode();
    }

    private String majorCodeOf(SysCourse c) {
        SysSchoolMajor major = c.getMajorId() != null && c.getMajorId() > 0
                ? majorMapper.selectById(c.getMajorId()) : null;
        if (major == null && c.getMajor() != null && !c.getMajor().isBlank()) {
            String firstName = c.getMajor().split("[,，、;；]")[0].trim();
            List<SysSchoolMajor> rows = majorMapper.selectList(new LambdaQueryWrapper<SysSchoolMajor>()
                    .eq(SysSchoolMajor::getSchoolId, c.getSchoolId())
                    .eq(SysSchoolMajor::getName, firstName).last("limit 1"));
            major = rows.isEmpty() ? null : rows.get(0);
        }
        return major == null || major.getCode() == null ? "" : major.getCode();
    }

    /** 新增「教材—课程绑定」：课程 / 教材可引用已有，也可随绑定一起创建。 */
    @Transactional
    public Map<String, Object> saveBinding(Long userId, Long requestedSchoolId, AcademicBindingReq req) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        if (req == null) {
            throw BizException.badRequest("请求内容不能为空");
        }
        SysCourse course = resolveCourseForBinding(scope, req, true);
        SysTextbook book = resolveTextbookForBinding(req);
        SysCourseTextbook exist = mappingMapper.selectOne(new LambdaQueryWrapper<SysCourseTextbook>()
                .eq(SysCourseTextbook::getCourseId, course.getId())
                .eq(SysCourseTextbook::getTextbookId, book.getId())
                .last("limit 1"));
        if (exist != null) {
            throw BizException.conflict("该课程已绑定这本教材，请直接修改原绑定");
        }
        SysCourseTextbook binding = new SysCourseTextbook();
        binding.setCourseId(course.getId());
        binding.setTextbookId(book.getId());
        binding.setBindType(normalizeBindType(req.getBindType()));
        binding.setTeacher(req.getTeacher() != null ? req.getTeacher().trim()
                : (course.getTeacher() == null ? "" : course.getTeacher()));
        binding.setSemester(req.getSemester() != null ? req.getSemester().trim()
                : (course.getTerm() == null ? "" : course.getTerm()));
        binding.setSource("MANUAL");
        mappingMapper.insert(binding);
        if (req.getGradeIds() != null) {
            replaceCourseGrades(course.getId(), normalizeGradeIds(scope, req.getGradeIds()));
        }
        return bindingRowById(binding.getId());
    }

    /** 修改「教材—课程绑定」：可同时改课程信息、教材、适用年级、绑定类型。 */
    @Transactional
    public Map<String, Object> updateBinding(Long userId, Long requestedSchoolId, Long bindingId,
                                             AcademicBindingReq req) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        SysCourseTextbook binding = bindingId == null ? null : mappingMapper.selectById(bindingId);
        if (binding == null) {
            throw BizException.notFound("绑定关系不存在");
        }
        if (req == null) {
            throw BizException.badRequest("请求内容不能为空");
        }
        SysCourse course = courseMapper.selectById(binding.getCourseId());
        if (course == null) {
            throw BizException.notFound("课程不存在");
        }
        checkCourseInScope(scope, course);
        if (req.getCourseId() != null && !req.getCourseId().equals(course.getId())) {
            SysCourse target = courseMapper.selectById(req.getCourseId());
            if (target == null) {
                throw BizException.notFound("课程不存在");
            }
            checkCourseInScope(scope, target);
            binding.setCourseId(target.getId());
            course = target;
        } else {
            applyCourseFields(scope, course, req, false);
            if (req.getCourseCode() != null && !req.getCourseCode().isBlank()) {
                course.setCode(validateCourseCode(scope, req.getCourseCode(), course.getId()));
            }
            if (req.getCourseName() != null && !req.getCourseName().isBlank()) {
                String name = req.getCourseName().trim();
                if (name.length() > 64) {
                    throw BizException.badRequest("课程名称不能超过64个字符");
                }
                course.setName(name);
            }
            courseMapper.updateById(course);
        }
        SysTextbook newBook = null;
        if (req.getTextbookId() != null || (req.getIsbn13() != null && !req.getIsbn13().isBlank())
                || (req.getTextbookTitle() != null && !req.getTextbookTitle().isBlank())) {
            newBook = req.getTextbookId() != null ? findTextbookById(req.getTextbookId())
                    : resolveTextbookForBinding(req);
            if (!newBook.getId().equals(binding.getTextbookId())) {
                SysCourseTextbook dup = mappingMapper.selectOne(new LambdaQueryWrapper<SysCourseTextbook>()
                        .eq(SysCourseTextbook::getCourseId, binding.getCourseId())
                        .eq(SysCourseTextbook::getTextbookId, newBook.getId())
                        .ne(SysCourseTextbook::getId, binding.getId())
                        .last("limit 1"));
                if (dup != null) {
                    throw BizException.conflict("该课程已绑定这本教材");
                }
                binding.setTextbookId(newBook.getId());
            }
        }
        if (req.getBindType() != null && !req.getBindType().isBlank()) {
            binding.setBindType(normalizeBindType(req.getBindType()));
        }
        if (req.getTeacher() != null && !req.getTeacher().isBlank()) {
            if (req.getTeacher().length() > 32) {
                throw BizException.badRequest("授课教师不能超过32个字符");
            }
            binding.setTeacher(req.getTeacher().trim());
        }
        if (req.getSemester() != null && !req.getSemester().isBlank()) {
            if (req.getSemester().length() > 16) {
                throw BizException.badRequest("适用学期不能超过16个字符");
            }
            binding.setSemester(req.getSemester().trim());
        }
        mappingMapper.updateById(binding);
        if (req.getGradeIds() != null) {
            replaceCourseGrades(binding.getCourseId(), normalizeGradeIds(scope, req.getGradeIds()));
        }
        return bindingRowById(binding.getId());
    }

    /** 删除「教材—课程绑定」关系：只解绑，不删课程也不删教材（教材库由平台维护）。 */
    @Transactional
    public void deleteBinding(Long userId, Long requestedSchoolId, Long bindingId) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        SysCourseTextbook binding = bindingId == null ? null : mappingMapper.selectById(bindingId);
        if (binding == null) {
            throw BizException.notFound("绑定关系不存在");
        }
        SysCourse course = courseMapper.selectById(binding.getCourseId());
        if (course != null) {
            checkCourseInScope(scope, course);
        }
        mappingMapper.hardDeleteById(bindingId);
        long remain = mappingMapper.selectCount(new LambdaQueryWrapper<SysCourseTextbook>()
                .eq(SysCourseTextbook::getCourseId, binding.getCourseId()));
        if (remain == 0) {
            courseGradeMapper.delete(new LambdaQueryWrapper<SysCourseGrade>()
                    .eq(SysCourseGrade::getCourseId, binding.getCourseId()));
        }
    }

    private void checkCourseInScope(Scope scope, SysCourse course) {
        if (!course.getSchoolId().equals(scope.schoolId)) {
            throw BizException.forbidden("只能维护本校课程");
        }
        if (scope.restricted && (course.getCollege() == null || !course.getCollege().equals(scope.collegeName))) {
            throw BizException.forbidden("只能维护本学院课程");
        }
    }

    private SysCourse resolveCourseForBinding(Scope scope, AcademicBindingReq req, boolean createIfMissing) {
        if (req.getCourseId() != null) {
            SysCourse course = courseMapper.selectById(req.getCourseId());
            if (course == null) {
                throw BizException.notFound("课程不存在");
            }
            checkCourseInScope(scope, course);
            applyCourseFields(scope, course, req, true);
            if (req.getCourseCode() != null && !req.getCourseCode().isBlank()) {
                String code = validateCourseCode(scope, req.getCourseCode(), course.getId());
                course.setCode(code);
            }
            if (req.getCourseName() != null && !req.getCourseName().isBlank()) {
                String name = req.getCourseName().trim();
                if (name.length() > 64) {
                    throw BizException.badRequest("课程名称不能超过64个字符");
                }
                course.setName(name);
            }
            courseMapper.updateById(course);
            return course;
        }
        if (!createIfMissing) {
            throw BizException.badRequest("请选择课程");
        }
        String code = req.getCourseCode() == null ? "" : req.getCourseCode().trim();
        if (code.isEmpty()) {
            throw BizException.badRequest("课程号不能为空");
        }
        if (code.length() > 32) {
            throw BizException.badRequest("课程号不能超过32个字符");
        }
        String name = req.getCourseName() == null ? "" : req.getCourseName().trim();
        if (name.isEmpty()) {
            throw BizException.badRequest("课程名称不能为空");
        }
        if (name.length() > 64) {
            throw BizException.badRequest("课程名称不能超过64个字符");
        }
        long dup = courseMapper.selectCount(new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getSchoolId, scope.schoolId).eq(SysCourse::getCode, code));
        if (dup > 0) {
            throw BizException.conflict("课程号已存在：" + code);
        }
        SysCourse course = new SysCourse();
        course.setSchoolId(scope.schoolId);
        course.setCode(code);
        course.setName(name);
        course.setCollege("");
        course.setCollegeId(0L);
        course.setMajor("");
        course.setMajorId(0L);
        applyCollegeAndMajor(scope, course, req);
        course.setTerm(req.getTerm() == null ? "" : req.getTerm().trim());
        course.setTeacher(req.getTeacher() == null ? "" : req.getTeacher().trim());
        course.setCredit(req.getCredit() == null ? BigDecimal.ZERO : req.getCredit());
        course.setStatus("ENABLED");
        courseMapper.insert(course);
        return course;
    }

    /** 解析并写入课程的学院 / 专业（编码与 id 一起落到 sys_course.college_id / major_id）。 */
    private void applyCollegeAndMajor(Scope scope, SysCourse course, AcademicBindingReq req) {
        if (scope.restricted) {
            course.setCollegeId(scope.collegeId);
            course.setCollege(scope.collegeName);
        } else if (req.getCollegeId() != null && req.getCollegeId() > 0) {
            SysSchoolCollege college = collegeMapper.selectById(req.getCollegeId());
            if (college == null || !college.getSchoolId().equals(scope.schoolId)) {
                throw BizException.notFound("学院不存在");
            }
            course.setCollegeId(college.getId());
            course.setCollege(college.getName());
        } else if (req.getCollege() != null) {
            String name = req.getCollege().trim();
            if (name.length() > 64) {
                throw BizException.badRequest("学院名称不能超过64个字符");
            }
            SysSchoolCollege college = name.isEmpty() ? null : collegeMapper.selectOne(
                    new LambdaQueryWrapper<SysSchoolCollege>()
                            .eq(SysSchoolCollege::getSchoolId, scope.schoolId)
                            .eq(SysSchoolCollege::getName, name).last("limit 1"));
            course.setCollege(name);
            course.setCollegeId(college == null ? 0L : college.getId());
        }
        if (req.getMajorId() != null && req.getMajorId() > 0) {
            SysSchoolMajor major = majorMapper.selectById(req.getMajorId());
            if (major == null || !major.getSchoolId().equals(scope.schoolId)) {
                throw BizException.notFound("专业不存在");
            }
            if (major.getCollegeId() != null && major.getCollegeId() > 0
                    && course.getCollegeId() != null && course.getCollegeId() > 0
                    && !major.getCollegeId().equals(course.getCollegeId())) {
                throw BizException.badRequest("所选专业不属于该二级学院");
            }
            course.setMajorId(major.getId());
            course.setMajor(major.getName());
        } else if (req.getMajor() != null) {
            String name = req.getMajor().trim();
            if (name.length() > 64) {
                throw BizException.badRequest("适用专业不能超过64个字符");
            }
            course.setMajor(name);
            course.setMajorId(0L);
            if (!name.isEmpty()) {
                String first = name.split("[,，、;；]")[0].trim();
                SysSchoolMajor major = first.isEmpty() ? null : majorMapper.selectOne(
                        new LambdaQueryWrapper<SysSchoolMajor>()
                                .eq(SysSchoolMajor::getSchoolId, scope.schoolId)
                                .eq(course.getCollegeId() != null && course.getCollegeId() > 0,
                                        SysSchoolMajor::getCollegeId, course.getCollegeId())
                                .eq(SysSchoolMajor::getName, first).last("limit 1"));
                if (major != null) {
                    course.setMajorId(major.getId());
                }
            }
        }
    }

    private String validateCourseCode(Scope scope, String raw, Long selfId) {
        String code = raw.trim();
        if (code.length() > 32) {
            throw BizException.badRequest("课程号不能超过32个字符");
        }
        long dup = courseMapper.selectCount(new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getSchoolId, scope.schoolId).eq(SysCourse::getCode, code)
                .ne(selfId != null, SysCourse::getId, selfId));
        if (dup > 0) {
            throw BizException.conflict("课程号已存在：" + code);
        }
        return code;
    }

    private void applyCourseFields(Scope scope, SysCourse course, AcademicBindingReq req, boolean withBasic) {
        if (withBasic) {
            applyCollegeAndMajor(scope, course, req);
            if (req.getCredit() != null) {
                course.setCredit(req.getCredit());
            }
        }
        if (req.getTerm() != null) {
            String term = req.getTerm().trim();
            if (term.length() > 16) {
                throw BizException.badRequest("学期不能超过16个字符");
            }
            course.setTerm(term);
        }
        if (req.getTeacher() != null) {
            String teacher = req.getTeacher().trim();
            if (teacher.length() > 32) {
                throw BizException.badRequest("授课教师不能超过32个字符");
            }
            course.setTeacher(teacher);
        }
    }

    private SysTextbook resolveTextbookForBinding(AcademicBindingReq req) {
        if (req.getTextbookId() != null) {
            return findTextbookById(req.getTextbookId());
        }
        String isbn = normalizeIsbn(req.getIsbn13() == null ? "" : req.getIsbn13());
        if (isbn.isEmpty()) {
            throw BizException.badRequest("教材 ISBN 不能为空");
        }
        if (!isValidIsbn13(isbn)) {
            throw BizException.badRequest("教材 ISBN 不合法（需 13 位且校验位正确）");
        }
        SysTextbook exist = textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                .eq(SysTextbook::getIsbn13, isbn).last("limit 1"));
        if (exist != null) {
            return exist;
        }
        String title = req.getTextbookTitle() == null ? "" : req.getTextbookTitle().trim();
        if (title.isEmpty()) {
            throw BizException.badRequest("教材不存在且未填写教材名称");
        }
        if (title.length() > 128) {
            throw BizException.badRequest("教材名称不能超过128个字符");
        }
        SysTextbook book = new SysTextbook();
        book.setIsbn13(isbn);
        book.setTitle(title);
        book.setAuthor(req.getTextbookAuthor() == null ? "" : req.getTextbookAuthor().trim());
        book.setPublisher(req.getTextbookPublisher() == null ? "" : req.getTextbookPublisher().trim());
        book.setEdition(req.getTextbookEdition() == null ? "" : req.getTextbookEdition().trim());
        book.setPrice(req.getTextbookPrice() == null ? BigDecimal.ZERO : req.getTextbookPrice());
        book.setCategory("通识");
        book.setCoverUrl(req.getTextbookCoverUrl() == null ? "" : req.getTextbookCoverUrl().trim());
        book.setStatus("ENABLED");
        textbookMapper.insert(book);
        return book;
    }

    private SysTextbook findTextbookById(Long id) {
        SysTextbook book = textbookMapper.selectById(id);
        if (book == null) {
            throw BizException.notFound("教材不存在");
        }
        return book;
    }

    private static String normalizeBindType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "REQUIRED";
        }
        String s = raw.trim().toUpperCase();
        if ("REFERENCE".equals(s) || "参考".equals(raw.trim())) {
            return "REFERENCE";
        }
        if ("REQUIRED".equals(s) || "指定".equals(raw.trim()) || "必选".equals(raw.trim())) {
            return "REQUIRED";
        }
        throw BizException.badRequest("绑定类型只能是 REQUIRED（指定）或 REFERENCE（参考）");
    }

    private List<Long> normalizeGradeIds(Scope scope, List<Long> gradeIds) {
        if (gradeIds == null || gradeIds.isEmpty()) {
            return List.of();
        }
        Set<Long> clean = new LinkedHashSet<>();
        for (Long id : gradeIds) {
            if (id != null && id > 0) {
                clean.add(id);
            }
        }
        if (clean.isEmpty()) {
            return List.of();
        }
        List<SysGrade> rows = gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                .in(SysGrade::getId, clean).in(SysGrade::getSchoolId, 0L, scope.schoolId));
        if (rows.size() != clean.size()) {
            throw BizException.badRequest("包含不存在的年级");
        }
        return new ArrayList<>(clean);
    }

    private void replaceCourseGrades(Long courseId, List<Long> gradeIds) {
        courseGradeMapper.delete(new LambdaQueryWrapper<SysCourseGrade>()
                .eq(SysCourseGrade::getCourseId, courseId));
        for (Long gid : gradeIds) {
            SysCourseGrade cg = new SysCourseGrade();
            cg.setCourseId(courseId);
            cg.setGradeId(gid);
            courseGradeMapper.insert(cg);
        }
    }

    /** 课程下拉选项（新增绑定对话框用）。 */
    public List<Map<String, Object>> courseOptions(Long userId, Long requestedSchoolId, Long requestedCollegeId) {
        Scope scope = scopeOf(userId, requestedSchoolId, requestedCollegeId);
        List<SysCourse> courses = new ArrayList<>(coursesOf(scope));
        courses.sort(Comparator
                .comparing((SysCourse c) -> c.getTerm() == null ? "" : c.getTerm(), Comparator.reverseOrder())
                .thenComparing(c -> c.getCreatedAt() == null ? LocalDateTime.MIN : c.getCreatedAt(),
                        Comparator.reverseOrder())
                .thenComparing(SysCourse::getId, Comparator.reverseOrder()));
        return courseRows(scope, courses);
    }

    /** 教材下拉选项（全部启用教材，支持关键字）。 */
    public List<Map<String, Object>> textbookOptions(Long userId, String keyword) {
        LambdaQueryWrapper<SysTextbook> q = new LambdaQueryWrapper<SysTextbook>()
                .eq(SysTextbook::getStatus, "ENABLED")
                .orderByDesc(SysTextbook::getId);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            q.and(w -> w.like(SysTextbook::getTitle, kw).or().like(SysTextbook::getIsbn13, kw)
                    .or().like(SysTextbook::getAuthor, kw));
        }
        q.last("limit 100");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SysTextbook b : textbookMapper.selectList(q)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", b.getId());
            row.put("isbn13", b.getIsbn13());
            row.put("title", b.getTitle());
            row.put("author", b.getAuthor());
            row.put("publisher", b.getPublisher());
            row.put("edition", b.getEdition());
            row.put("price", b.getPrice());
            row.put("coverUrl", b.getCoverUrl());
            rows.add(row);
        }
        return rows;
    }

    /** 下载「教材—课程绑定」xlsx 导入模板。 */
    public Map<String, Object> bindingTemplate(Long userId) {
        List<List<String>> rows = new ArrayList<>();
        boolean admin = isAdmin(userId);
        Scope scope = null;
        List<SysSchool> schools;
        if (admin) {
            schools = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>().orderByAsc(SysSchool::getId));
        } else {
            scope = scopeOf(userId, null, null);
            SysSchool s = schoolMapper.selectById(scope.schoolId);
            schools = s == null ? List.of() : List.of(s);
        }
        for (SysSchool school : schools) {
            List<SysSchoolCollege> colleges;
            if (scope != null && scope.restricted) {
                colleges = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                        .eq(SysSchoolCollege::getSchoolId, school.getId())
                        .eq(SysSchoolCollege::getId, scope.collegeId));
            } else {
                colleges = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                        .eq(SysSchoolCollege::getSchoolId, school.getId())
                        .orderByAsc(SysSchoolCollege::getSortNo));
            }
            appendTemplateRows(rows, school, colleges);
        }
        if (rows.isEmpty()) {
            SysSchool first = schools.isEmpty() ? null : schools.get(0);
            String schoolCode = first == null || first.getCode() == null ? "" : first.getCode();
            String schoolName = first == null ? "桂林航天工业学院" : first.getName();
            rows.add(List.of(schoolCode, schoolName, "01", "理学院", "", "", "01", "大一", "MATH101",
                    "高等数学 A（上）", "2026-2027-1", "9787040396638", "高等数学（第七版）上册",
                    "同济大学数学系", "高等教育出版社", "第七版", "65.80", "REQUIRED"));
        }
        byte[] bytes = XlsxUtil.write("教材与课程绑定", TEMPLATE_HEADERS, rows);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fileName", "教材与课程绑定导入模板.xlsx");
        out.put("contentBase64", Base64.getEncoder().encodeToString(bytes));
        return out;
    }

    /** v1.6 模板 18 列：学校/二级学院/专业/年级（编码+名称各一列）+ 课程号起（不含「授课教师」）。 */
    private static final List<String> TEMPLATE_HEADERS = List.of(
            "学校代码", "学校名称", "二级学院代码", "二级学院名称", "专业代码", "专业名称",
            "年级代码", "年级名称", "课程号", "课程名称", "学期", "教材ISBN", "教材名称",
            "作者", "出版社", "版次", "定价", "绑定类型");

    private boolean isAdmin(Long userId) {
        SysUser user = userMapper.selectById(userId);
        return (user != null && "ADMIN".equals(user.getRole())) || userRoleService.has(userId, "ADMIN");
    }

    /** 把某所学校的绑定关系展开成模板行（一绑定一行；同一课程多个年级时年级用逗号分隔）。 */
    private void appendTemplateRows(List<List<String>> rows, SysSchool school, List<SysSchoolCollege> colleges) {
        List<SysCourse> courses = courseMapper.selectList(new LambdaQueryWrapper<SysCourse>()
                .eq(SysCourse::getSchoolId, school.getId()));
        if (courses.isEmpty()) {
            return;
        }
        Map<Long, SysCourse> courseMap = courses.stream()
                .collect(Collectors.toMap(SysCourse::getId, Function.identity(), (a, b) -> a));
        List<SysCourseTextbook> binds = mappingMapper.selectList(new LambdaQueryWrapper<SysCourseTextbook>()
                .in(SysCourseTextbook::getCourseId, courseMap.keySet()));
        if (binds.isEmpty()) {
            return;
        }
        Map<Long, SysTextbook> bookMap = textbookMapper.selectBatchIds(
                        binds.stream().map(SysCourseTextbook::getTextbookId).distinct().toList())
                .stream().collect(Collectors.toMap(SysTextbook::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysGrade> gradeMap = gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                        .in(SysGrade::getSchoolId, 0L, school.getId()))
                .stream().collect(Collectors.toMap(SysGrade::getId, Function.identity(), (a, b) -> a));
        Map<Long, List<SysCourseGrade>> cgs = new LinkedHashMap<>();
        for (SysCourseGrade cg : courseGradeMapper.selectList(new LambdaQueryWrapper<SysCourseGrade>()
                .in(SysCourseGrade::getCourseId, courseMap.keySet()))) {
            cgs.computeIfAbsent(cg.getCourseId(), k -> new ArrayList<>()).add(cg);
        }
        Map<Long, SysSchoolCollege> collegeMap = colleges.stream()
                .collect(Collectors.toMap(SysSchoolCollege::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysSchoolMajor> majorMap = majorMapper.selectList(new LambdaQueryWrapper<SysSchoolMajor>()
                        .eq(SysSchoolMajor::getSchoolId, school.getId()))
                .stream().collect(Collectors.toMap(SysSchoolMajor::getId, Function.identity(), (a, b) -> a));
        binds.sort(Comparator.comparing((SysCourseTextbook b) -> {
            SysCourse c = courseMap.get(b.getCourseId());
            return c == null || c.getTerm() == null ? "" : c.getTerm();
        }, Comparator.reverseOrder()).thenComparing(SysCourseTextbook::getId));
        for (SysCourseTextbook b : binds) {
            SysCourse c = courseMap.get(b.getCourseId());
            SysTextbook book = bookMap.get(b.getTextbookId());
            if (c == null || book == null) {
                continue;
            }
            SysSchoolCollege college = c.getCollegeId() != null && c.getCollegeId() > 0
                    ? collegeMap.get(c.getCollegeId()) : null;
            if (college == null && c.getCollege() != null) {
                college = collegeMap.values().stream()
                        .filter(x -> x.getName().equals(c.getCollege())).findFirst().orElse(null);
            }
            SysSchoolMajor major = c.getMajorId() != null && c.getMajorId() > 0 ? majorMap.get(c.getMajorId()) : null;
            if (major == null && c.getMajor() != null && !c.getMajor().isBlank()) {
                String fn = c.getMajor().split("[,，、;；]")[0].trim();
                major = majorMap.values().stream()
                        .filter(x -> x.getName().equals(fn)).findFirst().orElse(null);
            }
            List<String> gcodes = new ArrayList<>();
            List<String> gnames = new ArrayList<>();
            for (SysCourseGrade cg : cgs.getOrDefault(c.getId(), List.of())) {
                SysGrade g = gradeMap.get(cg.getGradeId());
                if (g != null) {
                    gcodes.add(g.getCode() == null ? "" : g.getCode());
                    gnames.add(g.getName());
                }
            }
            rows.add(List.of(
                    nvl(school.getCode()), nvl(school.getName()),
                    college == null ? "" : nvl(college.getCode()),
                    college == null ? nvl(c.getCollege()) : college.getName(),
                    major == null ? "" : nvl(major.getCode()),
                    major == null ? nvl(c.getMajor()) : major.getName(),
                    String.join(",", gcodes), String.join(",", gnames),
                    nvl(c.getCode()), nvl(c.getName()), nvl(c.getTerm()),
                    nvl(book.getIsbn13()), nvl(book.getTitle()), nvl(book.getAuthor()),
                    nvl(book.getPublisher()), nvl(book.getEdition()),
                    book.getPrice() == null ? "" : book.getPrice().toPlainString(),
                    b.getBindType() == null ? "REQUIRED" : b.getBindType()));
        }
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    /** xlsx 导入「教材—课程绑定」：课程号 / ISBN 幂等，适用年级按名称匹配。 */
    @Transactional
    public Map<String, Object> importBindings(Long userId, Long requestedSchoolId, String fileName,
                                              String contentBase64) {
        Scope scope = scopeOf(userId, requestedSchoolId, null);
        byte[] bytes = decodeXlsx(contentBase64);
        List<List<String>> table = XlsxUtil.read(bytes);
        if (table.isEmpty()) {
            throw BizException.badRequest("表格内容为空");
        }
        Map<String, Integer> columns;
        int start;
        if (looksLikeHeader(table.get(0))) {
            columns = headerColumns(table.get(0));
            if (!columns.containsKey("课程号")) {
                columns = legacyColumns();
            }
            start = 1;
        } else {
            columns = legacyColumns();
            start = 0;
        }
        boolean admin = isAdmin(userId);
        int created = 0;
        int updated = 0;
        int total = 0;
        List<Map<String, Object>> failed = new ArrayList<>();
        for (int r = start; r < table.size(); r++) {
            List<String> row = table.get(r);
            if (isBlankRow(row)) {
                continue;
            }
            total++;
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("line", r + 1);
            error.put("raw", String.join(" | ", row));
            try {
                String schoolCode = col(row, columns, "学校代码");
                String schoolName = col(row, columns, "学校名称");
                String rowSchool = !schoolCode.isEmpty() ? schoolCode : schoolName;
                SysSchool school = schoolMapper.selectById(scope.schoolId);
                if (admin) {
                    if (!schoolCode.isEmpty() || !schoolName.isEmpty()) {
                        SysSchool target = null;
                        if (!schoolCode.isEmpty()) {
                            target = schoolMapper.selectOne(new LambdaQueryWrapper<SysSchool>()
                                    .eq(SysSchool::getCode, schoolCode).last("limit 1"));
                        }
                        if (target == null && !schoolName.isEmpty()) {
                            target = schoolMapper.selectOne(new LambdaQueryWrapper<SysSchool>()
                                    .eq(SysSchool::getName, schoolName).last("limit 1"));
                        }
                        if (target == null) {
                            throw BizException.badRequest("学校不存在：" + rowSchool);
                        }
                        school = target;
                    }
                } else if (!rowSchool.isEmpty()) {
                    if (school == null
                            || !(rowSchool.equals(school.getCode()) || rowSchool.equals(school.getName()))) {
                        throw BizException.forbidden("只能导入本校的教材与课程数据：" + rowSchool);
                    }
                }
                if (school == null) {
                    throw BizException.badRequest("学校不存在");
                }
                long schoolId = school.getId();

                String collegeCode = col(row, columns, "二级学院代码");
                if (collegeCode.isEmpty()) {
                    collegeCode = col(row, columns, "学院代码");
                }
                String collegeName = col(row, columns, "二级学院名称");
                if (collegeName.isEmpty()) {
                    collegeName = col(row, columns, "学院名称");
                }
                SysSchoolCollege college = null;
                if (scope.restricted) {
                    college = collegeMapper.selectById(scope.collegeId);
                    if (college == null) {
                        throw BizException.badRequest("院级教务未绑定二级学院");
                    }
                } else if (!collegeCode.isEmpty() || !collegeName.isEmpty()) {
                    if (!collegeCode.isEmpty()) {
                        college = collegeMapper.selectOne(new LambdaQueryWrapper<SysSchoolCollege>()
                                .eq(SysSchoolCollege::getSchoolId, schoolId)
                                .eq(SysSchoolCollege::getCode, collegeCode).last("limit 1"));
                    }
                    if (college == null && !collegeName.isEmpty()) {
                        college = collegeMapper.selectOne(new LambdaQueryWrapper<SysSchoolCollege>()
                                .eq(SysSchoolCollege::getSchoolId, schoolId)
                                .eq(SysSchoolCollege::getName, collegeName).last("limit 1"));
                    }
                    if (college == null) {
                        if (collegeName.isEmpty()) {
                            throw BizException.badRequest("学院不存在且未填写学院名称：" + collegeCode);
                        }
                        college = new SysSchoolCollege();
                        college.setSchoolId(schoolId);
                        college.setName(collegeName);
                        int sort = nextCollegeSort(schoolId);
                        String code = !collegeCode.isEmpty() ? normalizeCode(collegeCode, 32)
                                : nextCollegeCode(schoolId, sort);
                        if (!code.isEmpty()) {
                            checkCollegeCodeDuplicate(schoolId, code, null);
                        }
                        college.setCode(code);
                        college.setSortNo(sort);
                        collegeMapper.insert(college);
                    }
                }

                String majorCode = col(row, columns, "专业代码");
                String majorName = col(row, columns, "专业名称");
                SysSchoolMajor major = null;
                if (!majorCode.isEmpty() || !majorName.isEmpty()) {
                    if (!majorCode.isEmpty()) {
                        major = majorMapper.selectOne(new LambdaQueryWrapper<SysSchoolMajor>()
                                .eq(SysSchoolMajor::getSchoolId, schoolId)
                                .eq(SysSchoolMajor::getCode, majorCode)
                                .eq(college != null, SysSchoolMajor::getCollegeId,
                                        college == null ? 0L : college.getId())
                                .last("limit 1"));
                    }
                    if (major == null && !majorName.isEmpty()) {
                        major = majorMapper.selectOne(new LambdaQueryWrapper<SysSchoolMajor>()
                                .eq(SysSchoolMajor::getSchoolId, schoolId)
                                .eq(SysSchoolMajor::getName, majorName)
                                .eq(college != null, SysSchoolMajor::getCollegeId,
                                        college == null ? 0L : college.getId())
                                .last("limit 1"));
                    }
                    if (major == null) {
                        if (majorName.isEmpty()) {
                            throw BizException.badRequest("专业不存在且未填写专业名称：" + majorCode);
                        }
                        if (college == null) {
                            throw BizException.badRequest("专业必须填写所属二级学院：" + majorName);
                        }
                        major = new SysSchoolMajor();
                        major.setSchoolId(schoolId);
                        major.setCollegeId(college.getId());
                        major.setName(majorName);
                        String code = !majorCode.isEmpty() ? normalizeCode(majorCode, 32) : "";
                        if (!code.isEmpty()) {
                            checkMajorCodeDuplicate(schoolId, code, null);
                        }
                        major.setCode(code);
                        major.setSortNo(0);
                        majorMapper.insert(major);
                    }
                    if (college == null && major.getCollegeId() != null && major.getCollegeId() > 0) {
                        college = collegeMapper.selectById(major.getCollegeId());
                    }
                }

                String gradeCodesRaw = col(row, columns, "年级代码");
                String gradeNamesRaw = col(row, columns, "年级名称");
                if (gradeNamesRaw.isEmpty()) {
                    gradeNamesRaw = col(row, columns, "适用年级");
                }
                List<String> gcodes = splitMulti(gradeCodesRaw);
                List<String> gnames = splitMulti(gradeNamesRaw);
                List<Long> gradeIds = new ArrayList<>();
                int gn = Math.max(gcodes.size(), gnames.size());
                for (int i = 0; i < gn; i++) {
                    String gc = i < gcodes.size() ? gcodes.get(i) : "";
                    String gnm = i < gnames.size() ? gnames.get(i) : "";
                    SysGrade g = null;
                    if (!gc.isEmpty()) {
                        g = gradeMapper.selectOne(new LambdaQueryWrapper<SysGrade>()
                                .in(SysGrade::getSchoolId, 0L, schoolId)
                                .eq(SysGrade::getCode, gc).orderByAsc(SysGrade::getSchoolId).last("limit 1"));
                    }
                    if (g == null && !gnm.isEmpty()) {
                        g = gradeMapper.selectOne(new LambdaQueryWrapper<SysGrade>()
                                .in(SysGrade::getSchoolId, 0L, schoolId)
                                .eq(SysGrade::getName, gnm).orderByAsc(SysGrade::getSchoolId).last("limit 1"));
                    }
                    if (g == null) {
                        throw BizException.badRequest("年级不存在：" + (gnm.isEmpty() ? gc : gnm));
                    }
                    if (!gradeIds.contains(g.getId())) {
                        gradeIds.add(g.getId());
                    }
                }

                String courseCode = col(row, columns, "课程号");
                String courseName = col(row, columns, "课程名称");
                String term = col(row, columns, "学期");
                String teacher = col(row, columns, "授课教师");
                String isbn = normalizeIsbn(col(row, columns, "教材ISBN"));
                if (isbn.isEmpty()) {
                    isbn = normalizeIsbn(col(row, columns, "ISBN"));
                }
                String title = col(row, columns, "教材名称");
                String author = col(row, columns, "作者");
                String publisher = col(row, columns, "出版社");
                String edition = col(row, columns, "版次");
                String priceRaw = col(row, columns, "定价");
                String bindType = normalizeBindType(col(row, columns, "绑定类型"));

                if (courseCode.isEmpty()) {
                    throw BizException.badRequest("课程号不能为空");
                }
                if (isbn.isEmpty()) {
                    throw BizException.badRequest("教材 ISBN 不能为空");
                }
                if (!isValidIsbn13(isbn)) {
                    throw BizException.badRequest("教材 ISBN 不合法（需 13 位且校验位正确）：" + isbn);
                }
                SysTextbook book = textbookMapper.selectOne(new LambdaQueryWrapper<SysTextbook>()
                        .eq(SysTextbook::getIsbn13, isbn).last("limit 1"));
                if (book == null) {
                    if (title.isEmpty()) {
                        throw BizException.badRequest("教材不存在且未填写教材名称：" + isbn);
                    }
                    book = new SysTextbook();
                    book.setIsbn13(isbn);
                    book.setTitle(title);
                    book.setAuthor(author);
                    book.setPublisher(publisher);
                    book.setEdition(edition);
                    book.setPrice(parsePrice(priceRaw));
                    book.setCategory("通识");
                    book.setCoverUrl("");
                    book.setStatus("ENABLED");
                    textbookMapper.insert(book);
                }
                SysCourse course = courseMapper.selectOne(new LambdaQueryWrapper<SysCourse>()
                        .eq(SysCourse::getSchoolId, schoolId)
                        .eq(SysCourse::getCode, courseCode).last("limit 1"));
                if (course == null) {
                    if (courseName.isEmpty()) {
                        throw BizException.badRequest("课程不存在且未填写课程名称：" + courseCode);
                    }
                    course = new SysCourse();
                    course.setSchoolId(schoolId);
                    course.setCode(courseCode);
                    course.setName(courseName);
                    course.setCollege(college == null ? "" : college.getName());
                    course.setCollegeId(college == null ? 0L : college.getId());
                    course.setMajor(major == null ? "" : major.getName());
                    course.setMajorId(major == null ? 0L : major.getId());
                    course.setTerm(term);
                    course.setTeacher(teacher);
                    course.setCredit(BigDecimal.ZERO);
                    course.setStatus("ENABLED");
                    courseMapper.insert(course);
                } else {
                    if (scope.restricted && college != null
                            && !matchesCollege(course, college.getId(), college.getName())) {
                        throw BizException.forbidden("只能导入本学院课程：" + courseCode);
                    }
                    boolean changed = false;
                    if (!courseName.isEmpty() && !courseName.equals(course.getName())) {
                        course.setName(courseName);
                        changed = true;
                    }
                    if (college != null && !college.getId().equals(course.getCollegeId())) {
                        course.setCollegeId(college.getId());
                        course.setCollege(college.getName());
                        changed = true;
                    }
                    if (major != null && !major.getId().equals(course.getMajorId())) {
                        course.setMajorId(major.getId());
                        course.setMajor(major.getName());
                        changed = true;
                    }
                    if (!term.isEmpty() && !term.equals(course.getTerm())) {
                        course.setTerm(term);
                        changed = true;
                    }
                    if (!teacher.isEmpty() && !teacher.equals(course.getTeacher())) {
                        course.setTeacher(teacher);
                        changed = true;
                    }
                    if (changed) {
                        courseMapper.updateById(course);
                    }
                }
                SysCourseTextbook binding = mappingMapper.selectOne(new LambdaQueryWrapper<SysCourseTextbook>()
                        .eq(SysCourseTextbook::getCourseId, course.getId())
                        .eq(SysCourseTextbook::getTextbookId, book.getId()).last("limit 1"));
                if (binding == null) {
                    binding = new SysCourseTextbook();
                    binding.setCourseId(course.getId());
                    binding.setTextbookId(book.getId());
                    binding.setBindType(bindType);
                    binding.setTeacher(teacher.isEmpty()
                            ? (course.getTeacher() == null ? "" : course.getTeacher()) : teacher);
                    binding.setSemester(term.isEmpty()
                            ? (course.getTerm() == null ? "" : course.getTerm()) : term);
                    binding.setSource("IMPORT");
                    mappingMapper.insert(binding);
                    created++;
                } else {
                    binding.setBindType(bindType);
                    if (!teacher.isEmpty()) {
                        binding.setTeacher(teacher);
                    }
                    if (!term.isEmpty()) {
                        binding.setSemester(term);
                    }
                    mappingMapper.updateById(binding);
                    updated++;
                }
                if (!gradeIds.isEmpty()) {
                    replaceCourseGrades(course.getId(), gradeIds);
                }
            } catch (BizException e) {
                error.put("reason", e.getMessage());
                failed.add(error);
            } catch (Exception e) {
                error.put("reason", e.getMessage() == null ? "导入失败" : e.getMessage());
                failed.add(error);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        result.put("updated", updated);
        result.put("skipped", 0);
        result.put("failed", failed);
        result.put("total", total);
        return result;
    }

    private Map<String, Integer> headerColumns(List<String> header) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            if (header.get(i) != null) {
                map.putIfAbsent(header.get(i).trim(), i);
            }
        }
        return map;
    }

    private Map<String, Integer> legacyColumns() {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put("课程号", 0);
        map.put("课程名称", 1);
        map.put("学院", 2);
        map.put("学院名称", 2);
        map.put("二级学院名称", 2);
        map.put("学期", 3);
        map.put("适用年级", 4);
        map.put("年级名称", 4);
        map.put("授课教师", 5);
        map.put("教材ISBN", 6);
        map.put("教材名称", 7);
        map.put("作者", 8);
        map.put("出版社", 9);
        map.put("版次", 10);
        map.put("定价", 11);
        map.put("绑定类型", 12);
        return map;
    }

    private static String col(List<String> row, Map<String, Integer> columns, String name) {
        Integer idx = columns.get(name);
        return idx == null ? "" : cell(row, idx).trim();
    }

    private static List<String> splitMulti(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String part : raw.split("[,，、;；]")) {
            String p = part.trim();
            if (!p.isEmpty()) {
                out.add(p);
            }
        }
        return out;
    }

    private static boolean looksLikeHeader(List<String> row) {
        for (String c : row) {
            if (c == null) {
                continue;
            }
            String v = c.trim();
            if (v.contains("课程号") || v.equalsIgnoreCase("isbn") || v.contains("教材ISBN")
                    || v.equals("学校代码") || v.equals("学校名称") || v.equals("年级代码")
                    || v.equals("二级学院代码")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlankRow(List<String> row) {
        for (String c : row) {
            if (c != null && !c.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static String cell(List<String> row, int index) {
        if (row == null || index < 0 || index >= row.size() || row.get(index) == null) {
            return "";
        }
        return row.get(index);
    }

    private static byte[] decodeXlsx(String contentBase64) {
        if (contentBase64 == null || contentBase64.isBlank()) {
            throw BizException.badRequest("Excel 文件内容为空");
        }
        String raw = contentBase64.trim();
        int comma = raw.indexOf(',');
        if (raw.startsWith("data:") && comma > 0) {
            raw = raw.substring(comma + 1);
        }
        raw = raw.replaceAll("\\s+", "");
        try {
            return Base64.getDecoder().decode(raw);
        } catch (IllegalArgumentException e) {
            throw BizException.badRequest("Excel 文件格式不正确，请上传 .xlsx 文件");
        }
    }

    private static long clampSize(long size) {
        if (size <= 0) {
            return 20;
        }
        return Math.min(size, MAX_SIZE);
    }

    private static String requireName(String name, String message) {
        if (name == null || name.isBlank()) {
            throw BizException.badRequest(message);
        }
        return name.trim();
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone == null ? "" : phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
