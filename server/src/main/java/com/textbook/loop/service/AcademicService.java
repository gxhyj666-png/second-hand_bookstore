package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.SysCourse;
import com.textbook.loop.domain.SysCourseTextbook;
import com.textbook.loop.domain.SysGrade;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysSchoolCollege;
import com.textbook.loop.domain.SysSchoolMajor;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.domain.SysVerifyRecord;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizOrdersMapper;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    public AcademicService(SysUserMapper userMapper, SysVerifyRecordMapper verifyMapper,
                           SysSchoolMapper schoolMapper, SysSchoolCollegeMapper collegeMapper,
                           SysSchoolMajorMapper majorMapper, SysCourseMapper courseMapper,
                           SysCourseTextbookMapper mappingMapper, SysTextbookMapper textbookMapper,
                           BizListingMapper listingMapper, BizOrdersMapper ordersMapper,
                           UserRoleService userRoleService, AdminService adminService,
                           CatalogService catalogService, SysGradeMapper gradeMapper) {
        this.gradeMapper = gradeMapper;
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

    /** 总览：本校学生数、待审认证、在售商品、成交单数与金额、平台服务费。 */
    public Map<String, Object> overview(Long userId, Long requestedSchoolId) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        SysSchool school = schoolMapper.selectById(schoolId);

        long students = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getSchoolId, schoolId)
                .eq(SysUser::getRole, "STUDENT"));
        long pendingVerifies = verifyMapper.selectCount(new LambdaQueryWrapper<SysVerifyRecord>()
                .eq(SysVerifyRecord::getVerifyType, "STUDENT")
                .eq(SysVerifyRecord::getStatus, "PENDING")
                .inSql(SysVerifyRecord::getUserId,
                        "select id from sys_user where school_id = " + schoolId + " and deleted = 0"));
        long onSale = listingMapper.selectCount(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getSchoolId, schoolId)
                .eq(BizListing::getStatus, "ON_SALE"));

        List<Long> listingIds = listingsOf(schoolId);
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
        map.put("collegeCount", collegeMapper.selectCount(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)));
        map.put("studentCount", students);
        map.put("pendingVerifies", pendingVerifies);
        map.put("onSaleListings", onSale);
        map.put("orderCount", orders);
        map.put("gmv", gmv.setScale(2, RoundingMode.HALF_UP));
        map.put("platformFee", fee.setScale(2, RoundingMode.HALF_UP));
        return map;
    }

    private List<Long> listingsOf(long schoolId) {
        return listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                        .eq(BizListing::getSchoolId, schoolId))
                .stream().map(BizListing::getId).toList();
    }

    /** 学生认证审核队列：只列本校学生的认证记录。 */
    public PageResult<Map<String, Object>> verifies(Long userId, Long requestedSchoolId, String status,
                                                    long page, long size) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        List<Long> userIds = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getSchoolId, schoolId)
                        .in(SysUser::getRole, "STUDENT", "LEADER"))
                .stream().map(SysUser::getId).toList();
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
        long schoolId = schoolIdOf(userId, null);
        if (target.getSchoolId() == null || target.getSchoolId() != schoolId) {
            throw BizException.forbidden("只能审核本校学生的认证");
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
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        List<SysSchoolCollege> colleges = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)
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
                        item.put("name", m.getName());
                        return item;
                    }).toList();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", college.getId());
            row.put("name", college.getName());
            row.put("majors", items);
            rows.add(row);
        }
        return rows;
    }

    @Transactional
    public SysSchoolCollege addCollege(Long userId, Long requestedSchoolId, String name) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        String clean = requireName(name, "学院名称不能为空");
        if (collegeMapper.selectCount(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)
                .eq(SysSchoolCollege::getName, clean)) > 0) {
            throw BizException.conflict("学院已存在");
        }
        SysSchoolCollege college = new SysSchoolCollege();
        college.setSchoolId(schoolId);
        college.setName(clean);
        college.setSortNo(nextCollegeSort(schoolId));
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

    @Transactional
    public void renameCollege(Long userId, Long collegeId, String name) {
        SysSchoolCollege college = ownedCollege(userId, collegeId);
        college.setName(requireName(name, "学院名称不能为空"));
        collegeMapper.updateById(college);
    }

    @Transactional
    public void deleteCollege(Long userId, Long collegeId) {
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
        SysSchoolCollege college = ownedCollege(userId, collegeId);
        String clean = requireName(name, "专业名称不能为空");
        if (majorMapper.selectCount(new LambdaQueryWrapper<SysSchoolMajor>()
                .eq(SysSchoolMajor::getCollegeId, collegeId)
                .eq(SysSchoolMajor::getName, clean)) > 0) {
            throw BizException.conflict("专业已存在");
        }
        SysSchoolMajor major = new SysSchoolMajor();
        major.setSchoolId(college.getSchoolId());
        major.setCollegeId(collegeId);
        major.setName(clean);
        major.setSortNo(0);
        majorMapper.insert(major);
        return major;
    }

    @Transactional
    public void deleteMajor(Long userId, Long majorId) {
        SysSchoolMajor major = majorMapper.selectById(majorId);
        if (major == null) {
            throw BizException.notFound("专业不存在");
        }
        long schoolId = schoolIdOf(userId, null);
        if (!major.getSchoolId().equals(schoolId)) {
            throw BizException.forbidden("只能维护本校的专业");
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
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        List<Long> listingIds = listingsOf(schoolId);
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
        row.put("province", s.getProvince());
        row.put("city", s.getCity());
        row.put("district", s.getDistrict());
        row.put("level", s.getLevel());
        row.put("batch", s.getBatch());
        row.put("tags", s.getTags());
        row.put("latitude", s.getLatitude());
        row.put("longitude", s.getLongitude());
        row.put("studentNum", s.getStudentNum());
        row.put("status", s.getStatus());
        row.put("intro", s.getIntro() == null ? "" : s.getIntro());
        row.put("president", s.getPresident() == null ? "" : s.getPresident());
        row.put("address", s.getAddress() == null ? "" : s.getAddress());
        return row;
    }

    /** v1.4 更新本校学校信息（null 或空串保持原值）。 */
    @Transactional
    public Map<String, Object> updateSchool(Long userId, Long requestedSchoolId, String intro, String president,
                                            Integer studentNum, String address) {
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        SysSchool s = requireSchool(schoolId);
        if (intro != null && !intro.isBlank()) {
            if (intro.length() > 1000) {
                throw BizException.badRequest("学校介绍不能超过1000字");
            }
            s.setIntro(intro.trim());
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
        s.setUpdatedAt(LocalDateTime.now());
        schoolMapper.updateById(s);
        return schoolView(s);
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
            row.put("sort", g.getSort() == null ? 0 : g.getSort());
            row.put("status", g.getStatus());
            row.put("own", sid == schoolId);
            rows.add(row);
        }
        return rows;
    }

    @Transactional
    public Map<String, Object> addGrade(Long userId, Long requestedSchoolId, String name, Integer sort) {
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
        SysGrade g = new SysGrade();
        g.setSchoolId(schoolId);
        g.setName(n);
        g.setSort(sort == null ? 0 : sort);
        g.setStatus("ENABLED");
        gradeMapper.insert(g);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", g.getId());
        row.put("schoolId", schoolId);
        row.put("name", g.getName());
        row.put("sort", g.getSort());
        row.put("status", g.getStatus());
        row.put("own", true);
        return row;
    }

    @Transactional
    public Map<String, Object> updateGrade(Long userId, Long requestedSchoolId, Long id, String name,
                                           Integer sort, String status) {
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
        g.setUpdatedAt(LocalDateTime.now());
        gradeMapper.updateById(g);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", g.getId());
        row.put("schoolId", owner);
        row.put("name", g.getName());
        row.put("sort", g.getSort() == null ? 0 : g.getSort());
        row.put("status", g.getStatus());
        row.put("own", true);
        return row;
    }

    @Transactional
    public void deleteGrade(Long userId, Long requestedSchoolId, Long id) {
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
        long schoolId = schoolIdOf(userId, requestedSchoolId);
        SysSchool school = requireSchool(schoolId);
        int n = months == null || months <= 0 ? 6 : Math.min(months, 12);
        java.time.YearMonth thisMonth = java.time.YearMonth.now();
        java.time.YearMonth firstMonth = thisMonth.minusMonths(n - 1);
        LocalDateTime from = firstMonth.atDay(1).atStartOfDay();
        LocalDateTime to = thisMonth.plusMonths(1).atDay(1).atStartOfDay();

        List<String> validStatus = List.of("MEET_PENDING", "WAIT_VERIFY", "WAIT_CONFIRM", "COMPLETED",
                "REFUNDING", "REFUND_AGREED", "REFUNDED", "ARBITRATING");
        List<Long> listingIds = listingsOf(schoolId);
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
        out.put("totals", totals);
        out.put("buckets", new ArrayList<>(buckets.values()));
        return out;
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
