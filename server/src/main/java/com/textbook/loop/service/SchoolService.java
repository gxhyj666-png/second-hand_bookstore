package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.SchoolCatalog;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysSchoolCollege;
import com.textbook.loop.domain.SysSchoolMajor;
import com.textbook.loop.mapper.SysSchoolCollegeMapper;
import com.textbook.loop.mapper.SysSchoolMajorMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 多校区字典：学校列表（按定位距离排序）、院系专业、资料页选项。
 *
 * <p>距离用 Haversine 在内存里算：学校是「几十条」量级的静态字典，
 * 放 SQL 里反而要处理 MySQL 与 H2 的空间函数差异，得不偿失。</p>
 */
@Service
public class SchoolService {

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private final SysSchoolMapper schoolMapper;
    private final SysSchoolCollegeMapper collegeMapper;
    private final SysSchoolMajorMapper majorMapper;

    public SchoolService(SysSchoolMapper schoolMapper, SysSchoolCollegeMapper collegeMapper,
                         SysSchoolMajorMapper majorMapper) {
        this.schoolMapper = schoolMapper;
        this.collegeMapper = collegeMapper;
        this.majorMapper = majorMapper;
    }

    /** 学校列表；传了经纬度就按距离升序（没坐标的排最后），不传按 id。 */
    public List<Map<String, Object>> list(Double lat, Double lng) {
        List<SysSchool> schools = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>()
                .eq(SysSchool::getStatus, "ENABLED")
                .orderByAsc(SysSchool::getId));
        List<Map<String, Object>> rows = new ArrayList<>(schools.size());
        for (SysSchool school : schools) {
            Map<String, Object> row = toView(school);
            if (lat != null && lng != null && validCoord(school)) {
                double km = distanceKm(lat, lng, school.getLatitude().doubleValue(),
                        school.getLongitude().doubleValue());
                row.put("distanceKm", BigDecimal.valueOf(km).setScale(1, RoundingMode.HALF_UP));
            }
            rows.add(row);
        }
        if (lat != null && lng != null) {
            rows.sort(Comparator.comparing(r -> {
                Object d = r.get("distanceKm");
                return d == null ? Double.MAX_VALUE : ((BigDecimal) d).doubleValue();
            }));
        }
        return rows;
    }

    public Map<String, Object> detail(Long id) {
        SysSchool school = require(id);
        Map<String, Object> view = toView(school);
        view.put("colleges", colleges(id));
        return view;
    }

    /** 某校的学院与专业：[{ id, name, majors: [{ id, name }] }]。 */
    public List<Map<String, Object>> colleges(Long schoolId) {
        List<SysSchoolCollege> colleges = collegeMapper.selectList(new LambdaQueryWrapper<SysSchoolCollege>()
                .eq(SysSchoolCollege::getSchoolId, schoolId)
                .orderByAsc(SysSchoolCollege::getSortNo)
                .orderByAsc(SysSchoolCollege::getId));
        List<SysSchoolMajor> majors = majorMapper.selectList(new LambdaQueryWrapper<SysSchoolMajor>()
                .eq(SysSchoolMajor::getSchoolId, schoolId)
                .orderByAsc(SysSchoolMajor::getSortNo)
                .orderByAsc(SysSchoolMajor::getId));
        Map<Long, List<Map<String, Object>>> byCollege = new LinkedHashMap<>();
        for (SysSchoolMajor major : majors) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", major.getId());
            m.put("name", major.getName());
            m.put("code", major.getCode() == null ? "" : major.getCode());
            byCollege.computeIfAbsent(major.getCollegeId(), k -> new ArrayList<>()).add(m);
        }
        List<Map<String, Object>> rows = new ArrayList<>(colleges.size());
        for (SysSchoolCollege college : colleges) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", college.getId());
            row.put("name", college.getName());
            row.put("code", college.getCode() == null ? "" : college.getCode());
            row.put("majors", byCollege.getOrDefault(college.getId(), List.of()));
            rows.add(row);
        }
        return rows;
    }

    /** 资料页字典：学校名、学制、学院（含专业）、年级区间。schoolId 为空时取第一所启用学校。 */
    public Map<String, Object> profileOptions(Long schoolId) {
        SysSchool school = schoolId != null && schoolId > 0 ? schoolMapper.selectById(schoolId) : null;
        if (school == null) {
            school = firstEnabled();
        }
        String level = school == null ? null : school.getLevel();
        String educationLevel = level == null ? "UNDERGRADUATE" : level;
        int span = SchoolCatalog.yearSpan(educationLevel);
        int year = SchoolCatalog.currentYear();

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("schoolId", school == null ? 0L : school.getId());
        map.put("schoolName", school == null ? SchoolCatalog.SCHOOL_NAME : school.getName());
        map.put("educationLevel", SchoolCatalog.levelLabel(educationLevel));
        map.put("yearSpan", span);
        map.put("colleges", collegeOptions(school == null ? null : school.getId()));
        map.put("grades", SchoolCatalog.gradeLabels(span, year));
        map.put("gradeYears", SchoolCatalog.gradeYears(span, year));
        map.put("gradeHint", SchoolCatalog.gradeHint(span, year));
        return map;
    }

    /** 学院下拉：[{ name, majors: [专业名] }]，与 SchoolCatalog.collegeOptions 结构保持一致。 */
    public List<Map<String, Object>> collegeOptions(Long schoolId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> college : colleges(schoolId == null || schoolId <= 0 ? defaultSchoolId() : schoolId)) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> majors = (List<Map<String, Object>>) college.get("majors");
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", college.get("name"));
            item.put("majors", majors.stream().map(m -> m.get("name")).toList());
            rows.add(item);
        }
        if (rows.isEmpty()) {
            // 老库还没种院系时退回内置字典，资料页不至于空下拉
            return SchoolCatalog.collegeOptions();
        }
        return rows;
    }

    public long defaultSchoolId() {
        SysSchool school = firstEnabled();
        return school == null ? 1L : school.getId();
    }

    public String nameOf(Long schoolId) {
        if (schoolId == null || schoolId <= 0) {
            return "";
        }
        SysSchool school = schoolMapper.selectById(schoolId);
        return school == null ? "" : school.getName();
    }

    /** 学校学制（UNDERGRADUATE/JUNIOR）；查不到时按本科处理，资料页至少有可选年级。 */
    public String levelOf(Long schoolId) {
        if (schoolId == null || schoolId <= 0) {
            return "UNDERGRADUATE";
        }
        SysSchool school = schoolMapper.selectById(schoolId);
        if (school == null || school.getLevel() == null || school.getLevel().isBlank()) {
            return "UNDERGRADUATE";
        }
        return school.getLevel();
    }

    public boolean exists(Long schoolId) {
        return schoolId != null && schoolId > 0 && schoolMapper.selectById(schoolId) != null;
    }

    /** 校验学院/专业是否属于该校（教务端与学生资料页共用）。空值放行，由调用方决定是否必填。 */
    public boolean hasMajor(Long schoolId, String collegeName, String majorName) {
        if (collegeName == null || collegeName.isBlank()) {
            return true;
        }
        List<Map<String, Object>> options = collegeOptions(schoolId);
        for (Map<String, Object> college : options) {
            if (!collegeName.equals(college.get("name"))) {
                continue;
            }
            if (majorName == null || majorName.isBlank()) {
                return true;
            }
            @SuppressWarnings("unchecked")
            List<String> majors = (List<String>) college.get("majors");
            return majors.contains(majorName);
        }
        return false;
    }

    private SysSchool require(Long id) {
        SysSchool school = id == null ? null : schoolMapper.selectById(id);
        if (school == null) {
            throw BizException.notFound("学校不存在");
        }
        return school;
    }

    private SysSchool firstEnabled() {
        List<SysSchool> schools = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>()
                .eq(SysSchool::getStatus, "ENABLED")
                .orderByAsc(SysSchool::getId)
                .last("limit 1"));
        return schools.isEmpty() ? null : schools.get(0);
    }

    private static boolean validCoord(SysSchool school) {
        return school.getLatitude() != null && school.getLongitude() != null
                && school.getLatitude().compareTo(BigDecimal.ZERO) != 0
                && school.getLongitude().compareTo(BigDecimal.ZERO) != 0;
    }

    private static Map<String, Object> toView(SysSchool school) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", school.getId());
        row.put("name", school.getName());
        row.put("code", school.getCode() == null ? "" : school.getCode());
        row.put("city", school.getCity());
        row.put("district", school.getDistrict());
        row.put("province", school.getProvince());
        row.put("latitude", school.getLatitude());
        row.put("longitude", school.getLongitude());
        row.put("batch", school.getBatch());
        row.put("level", school.getLevel());
        row.put("tags", tagsOf(school.getTags()));
        row.put("studentNum", school.getStudentNum());
        row.put("status", school.getStatus());
        row.put("intro", com.textbook.loop.common.RichTextSanitizer.sanitize(school.getIntro()));
        row.put("president", school.getPresident() == null ? "" : school.getPresident());
        row.put("address", school.getAddress() == null ? "" : school.getAddress());
        return row;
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

    /** Haversine 球面距离，单位公里。 */
    public static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return EARTH_RADIUS_KM * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
