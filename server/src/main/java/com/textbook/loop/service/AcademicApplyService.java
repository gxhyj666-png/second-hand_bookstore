package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.SysAcademicApply;
import com.textbook.loop.domain.SysAdminLog;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysSchoolCollege;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.SysAcademicApplyMapper;
import com.textbook.loop.mapper.SysAdminLogMapper;
import com.textbook.loop.mapper.SysSchoolCollegeMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.5 教务身份申请：用户选「学校 + 级别（校级 / 院级）+ 二级学院」提交，
 * 平台管理员审批通过后授予 ACADEMIC 身份并写入教务数据域（school_id / academic_level / academic_college_id）。
 */
@Service
public class AcademicApplyService {

    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";
    private static final String REJECTED = "REJECTED";

    private final SysAcademicApplyMapper applyMapper;
    private final SysUserMapper userMapper;
    private final SysSchoolMapper schoolMapper;
    private final SysSchoolCollegeMapper collegeMapper;
    private final UserRoleService roleService;
    private final NoticeService noticeService;
    private final SysAdminLogMapper adminLogMapper;

    public AcademicApplyService(SysAcademicApplyMapper applyMapper, SysUserMapper userMapper,
                                SysSchoolMapper schoolMapper, SysSchoolCollegeMapper collegeMapper,
                                UserRoleService roleService, NoticeService noticeService,
                                SysAdminLogMapper adminLogMapper) {
        this.applyMapper = applyMapper;
        this.userMapper = userMapper;
        this.schoolMapper = schoolMapper;
        this.collegeMapper = collegeMapper;
        this.roleService = roleService;
        this.noticeService = noticeService;
        this.adminLogMapper = adminLogMapper;
    }

    /** 申请页下拉数据：启用的学校及其二级学院。 */
    public Map<String, Object> options() {
        List<SysSchool> schools = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>()
                .eq(SysSchool::getStatus, "ENABLED").orderByAsc(SysSchool::getId));
        List<SysSchoolCollege> colleges = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                .orderByAsc(SysSchoolCollege::getSortNo).orderByAsc(SysSchoolCollege::getId));
        Map<Long, List<Map<String, Object>>> bySchool = new LinkedHashMap<>();
        for (SysSchoolCollege c : colleges) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("name", c.getName());
            bySchool.computeIfAbsent(c.getSchoolId(), k -> new ArrayList<>()).add(row);
        }
        List<Map<String, Object>> schoolRows = new ArrayList<>();
        for (SysSchool s : schools) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", s.getId());
            row.put("name", s.getName());
            row.put("city", s.getCity());
            row.put("colleges", bySchool.getOrDefault(s.getId(), List.of()));
            schoolRows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schools", schoolRows);
        out.put("levels", List.of(
                Map.of("value", "SCHOOL", "label", "校级教务"),
                Map.of("value", "COLLEGE", "label", "院级教务")));
        return out;
    }

    /** 提交教务申请（一个用户同时只允许一条待审核申请）。 */
    @Transactional
    public Map<String, Object> submit(Long userId, Long schoolId, Long collegeId, String level,
                                      String realName, String phone, String reason) {
        SysUser user = userId == null ? null : userMapper.selectById(userId);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        if (roleService.has(user, "ACADEMIC")) {
            throw BizException.conflict("你已经是教务身份，无需重复申请");
        }
        if (schoolId == null) {
            throw BizException.badRequest("请选择学校");
        }
        SysSchool school = schoolMapper.selectById(schoolId);
        if (school == null || !"ENABLED".equals(school.getStatus())) {
            throw BizException.badRequest("学校不存在或已停用");
        }
        String lv = level == null || level.isBlank() ? "SCHOOL" : level.trim().toUpperCase();
        if (!"SCHOOL".equals(lv) && !"COLLEGE".equals(lv)) {
            throw BizException.badRequest("教务级别只能是校级（SCHOOL）或院级（COLLEGE）");
        }
        long cid = 0L;
        if ("COLLEGE".equals(lv)) {
            if (collegeId == null || collegeId <= 0) {
                throw BizException.badRequest("院级教务请选择二级学院");
            }
            SysSchoolCollege college = collegeMapper.selectById(collegeId);
            if (college == null || !schoolId.equals(college.getSchoolId())) {
                throw BizException.badRequest("所选二级学院不属于该学校");
            }
            cid = college.getId();
        }
        String name = realName == null ? "" : realName.trim();
        if (name.isEmpty()) {
            throw BizException.badRequest("请填写真实姓名");
        }
        if (name.length() > 32) {
            throw BizException.badRequest("真实姓名不能超过 32 个字符");
        }
        String ph = phone == null ? "" : phone.trim();
        if (ph.isEmpty()) {
            throw BizException.badRequest("请填写联系电话");
        }
        if (ph.length() > 20) {
            throw BizException.badRequest("联系电话格式不正确");
        }
        String rs = reason == null ? "" : reason.trim();
        if (rs.length() > 500) {
            throw BizException.badRequest("申请理由不能超过 500 个字符");
        }
        long pending = applyMapper.selectCount(new LambdaQueryWrapper<SysAcademicApply>()
                .eq(SysAcademicApply::getUserId, userId).eq(SysAcademicApply::getStatus, PENDING));
        if (pending > 0) {
            throw BizException.conflict("你有一条教务申请正在审核中，请耐心等待");
        }
        SysAcademicApply apply = new SysAcademicApply();
        apply.setUserId(userId);
        apply.setSchoolId(schoolId);
        apply.setCollegeId(cid);
        apply.setLevel(lv);
        apply.setRealName(name);
        apply.setPhone(ph);
        apply.setReason(rs);
        apply.setStatus(PENDING);
        apply.setReviewRemark("");
        applyMapper.insert(apply);
        return toRow(apply, user);
    }

    /** 我的教务申请记录（最新在前）。 */
    public List<Map<String, Object>> mine(Long userId) {
        List<SysAcademicApply> rows = applyMapper.selectList(new LambdaQueryWrapper<SysAcademicApply>()
                .eq(SysAcademicApply::getUserId, userId).orderByDesc(SysAcademicApply::getId));
        Map<Long, SysSchool> schools = new LinkedHashMap<>();
        Map<Long, SysSchoolCollege> colleges = new LinkedHashMap<>();
        for (SysSchool s : schoolMapper.selectList(null)) {
            schools.put(s.getId(), s);
        }
        for (SysSchoolCollege c : collegeMapper.selectList(null)) {
            colleges.put(c.getId(), c);
        }
        SysUser user = userMapper.selectById(userId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (SysAcademicApply a : rows) {
            Map<String, Object> row = toRow(a, user);
            SysSchool s = schools.get(a.getSchoolId());
            if (s != null) {
                row.put("schoolName", s.getName());
            }
            SysSchoolCollege c = colleges.get(a.getCollegeId());
            if (c != null) {
                row.put("collegeName", c.getName());
            }
            out.add(row);
        }
        return out;
    }

    /** 平台管理员：教务申请分页。 */
    public PageResult<Map<String, Object>> adminList(String status, String keyword, long page, long size) {
        long p = Math.max(1, page);
        long sz = Math.min(Math.max(1, size), 50);
        LambdaQueryWrapper<SysAcademicApply> q = new LambdaQueryWrapper<SysAcademicApply>()
                .eq(status != null && !status.isBlank(), SysAcademicApply::getStatus, status)
                .orderByDesc(SysAcademicApply::getId);
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            q.and(w -> w.like(SysAcademicApply::getRealName, kw).or()
                    .like(SysAcademicApply::getPhone, kw).or()
                    .like(SysAcademicApply::getReason, kw));
        }
        Page<SysAcademicApply> rowPage = new Page<>(p, sz);
        applyMapper.selectPage(rowPage, q);
        List<Map<String, Object>> records = new ArrayList<>();
        List<SysAcademicApply> rows = rowPage.getRecords();
        for (SysAcademicApply a : rows) {
            Map<String, Object> row = toRow(a, userMapper.selectById(a.getUserId()));
            SysSchool s = a.getSchoolId() == null ? null : schoolMapper.selectById(a.getSchoolId());
            if (s != null) {
                row.put("schoolName", s.getName());
            }
            SysSchoolCollege c = (a.getCollegeId() == null || a.getCollegeId() <= 0) ? null
                    : collegeMapper.selectById(a.getCollegeId());
            if (c != null) {
                row.put("collegeName", c.getName());
            }
            records.add(row);
        }
        return new PageResult<>(records, rowPage.getTotal(), p, sz);
    }

    /** 平台管理员：审批（通过即授予 ACADEMIC 身份并绑定学校 / 学院）。 */
    @Transactional
    public Map<String, Object> review(Long adminId, Long applyId, Boolean approved, String remark) {
        SysAcademicApply apply = applyId == null ? null : applyMapper.selectById(applyId);
        if (apply == null) {
            throw BizException.notFound("教务申请不存在");
        }
        if (!PENDING.equals(apply.getStatus())) {
            throw BizException.conflict("该申请已处理，不能重复审批");
        }
        boolean pass = Boolean.TRUE.equals(approved);
        String note = remark == null ? "" : remark.trim();
        if (!pass && note.isEmpty()) {
            throw BizException.badRequest("驳回申请请填写原因");
        }
        if (note.length() > 500) {
            throw BizException.badRequest("审核备注不能超过 500 个字符");
        }
        SysUser user = userMapper.selectById(apply.getUserId());
        if (user == null) {
            throw BizException.notFound("申请人不存在");
        }
        SysSchoolCollege college = (apply.getCollegeId() == null || apply.getCollegeId() <= 0) ? null
                : collegeMapper.selectById(apply.getCollegeId());
        if (pass) {
            SysSchool school = schoolMapper.selectById(apply.getSchoolId());
            if (school == null) {
                throw BizException.badRequest("申请学校不存在，无法通过");
            }
            if ("COLLEGE".equals(apply.getLevel()) && college == null) {
                throw BizException.badRequest("申请的二级学院不存在，无法通过");
            }
            roleService.grant(user.getId(), "ACADEMIC", "APPLY");
            user.setSchoolId(apply.getSchoolId());
            user.setAcademicLevel("COLLEGE".equals(apply.getLevel()) ? "COLLEGE" : "SCHOOL");
            user.setAcademicCollegeId("COLLEGE".equals(apply.getLevel()) ? apply.getCollegeId() : 0L);
            userMapper.updateById(user);
            apply.setStatus(APPROVED);
            String scopeName = "COLLEGE".equals(apply.getLevel())
                    ? school.getName() + " · " + college.getName() + " · 院级教务"
                    : school.getName() + " · 校级教务";
            noticeService.push(user.getId(), "ACADEMIC", "教务申请已通过",
                    "你申请成为「" + scopeName + "」已审核通过，可登录管理后台进入教务端。",
                    "ACADEMIC_APPLY", apply.getId());
        } else {
            apply.setStatus(REJECTED);
            noticeService.push(user.getId(), "ACADEMIC", "教务申请未通过",
                    "你的教务申请被驳回：" + note, "ACADEMIC_APPLY", apply.getId());
        }
        apply.setReviewRemark(note);
        apply.setReviewedBy(adminId);
        apply.setReviewedAt(LocalDateTime.now());
        applyMapper.updateById(apply);
        SysAdminLog log = new SysAdminLog();
        log.setAdminId(adminId);
        log.setAction(pass ? "ACADEMIC_APPROVE" : "ACADEMIC_REJECT");
        log.setTarget("ACADEMIC_APPLY:" + apply.getId());
        log.setDetail("userId=" + apply.getUserId() + " schoolId=" + apply.getSchoolId()
                + " collegeId=" + apply.getCollegeId() + " level=" + apply.getLevel()
                + (note.isEmpty() ? "" : " remark=" + note));
        log.setIp("");
        log.setCreatedAt(LocalDateTime.now());
        adminLogMapper.insert(log);
        Map<String, Object> out = toRow(apply, userMapper.selectById(apply.getUserId()));
        return out;
    }

    private Map<String, Object> toRow(SysAcademicApply a, SysUser user) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", a.getId());
        row.put("userId", a.getUserId());
        row.put("nickname", user == null ? "" : user.getNickname());
        row.put("userPhone", user == null ? "" : user.getPhone());
        row.put("userSchoolId", user == null ? null : user.getSchoolId());
        row.put("userCollege", user == null ? "" : user.getCollege());
        row.put("schoolId", a.getSchoolId());
        row.put("collegeId", a.getCollegeId());
        row.put("level", a.getLevel());
        row.put("realName", a.getRealName());
        row.put("phone", a.getPhone());
        row.put("reason", a.getReason());
        row.put("status", a.getStatus());
        row.put("reviewRemark", a.getReviewRemark());
        row.put("reviewedBy", a.getReviewedBy());
        row.put("reviewedAt", a.getReviewedAt());
        row.put("createdAt", a.getCreatedAt());
        return row;
    }
}
