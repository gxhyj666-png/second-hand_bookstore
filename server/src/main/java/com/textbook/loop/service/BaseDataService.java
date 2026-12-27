package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.SysCategory;
import com.textbook.loop.domain.SysGrade;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.mapper.SysCategoryMapper;
import com.textbook.loop.mapper.SysGradeMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.4 平台基础数据（图书类别 / 年级 / 学校）与公开类别查询。
 */
@Service
public class BaseDataService {

    private final SysCategoryMapper categoryMapper;
    private final SysGradeMapper gradeMapper;
    private final SysSchoolMapper schoolMapper;
    private final PlazaService plazaService;

    public BaseDataService(SysCategoryMapper categoryMapper, SysGradeMapper gradeMapper,
                           SysSchoolMapper schoolMapper, PlazaService plazaService) {
        this.categoryMapper = categoryMapper;
        this.gradeMapper = gradeMapper;
        this.schoolMapper = schoolMapper;
        this.plazaService = plazaService;
    }

    // ------------------------------------------------------------------ 图书类别

    public List<Map<String, Object>> publicCategories() {
        List<SysCategory> list = categoryMapper.selectList(new LambdaQueryWrapper<SysCategory>()
                .eq(SysCategory::getStatus, "ENABLED")
                .orderByAsc(SysCategory::getSort)
                .orderByAsc(SysCategory::getId));
        return categoryViews(list);
    }

    public List<Map<String, Object>> adminCategories() {
        List<SysCategory> list = categoryMapper.selectList(new LambdaQueryWrapper<SysCategory>()
                .orderByAsc(SysCategory::getSort)
                .orderByAsc(SysCategory::getId));
        return categoryViews(list);
    }

    private List<Map<String, Object>> categoryViews(List<SysCategory> list) {
        List<Map<String, Object>> rows = new ArrayList<>(list.size());
        for (SysCategory c : list) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", c.getId());
            row.put("name", c.getName());
            row.put("sort", c.getSort() == null ? 0 : c.getSort());
            row.put("status", c.getStatus());
            rows.add(row);
        }
        return rows;
    }

    public Map<String, Object> saveCategory(Long id, String name, Integer sort, String status) {
        String n = name == null ? "" : name.trim();
        SysCategory exist = id == null ? null : categoryMapper.selectById(id);
        if (id != null && exist == null) {
            throw BizException.notFound("类别不存在");
        }
        if (n.isEmpty()) {
            if (exist == null) {
                throw BizException.badRequest("类别名称不能为空");
            }
        } else {
            if (n.length() > 32) {
                throw BizException.badRequest("类别名称不能超过32个字符");
            }
            long dup = categoryMapper.selectCount(new LambdaQueryWrapper<SysCategory>()
                    .eq(SysCategory::getName, n)
                    .ne(id != null, SysCategory::getId, id));
            if (dup > 0) {
                throw BizException.conflict("类别名称已存在");
            }
        }
        SysCategory c = exist == null ? new SysCategory() : exist;
        if (!n.isEmpty()) {
            c.setName(n);
        }
        if (sort != null) {
            c.setSort(sort);
        } else if (c.getSort() == null) {
            c.setSort(0);
        }
        if (status != null && !status.isBlank()) {
            c.setStatus(status.trim().toUpperCase());
        } else if (c.getStatus() == null || c.getStatus().isBlank()) {
            c.setStatus("ENABLED");
        }
        if (exist == null) {
            categoryMapper.insert(c);
        } else {
            categoryMapper.updateById(c);
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", c.getId());
        row.put("name", c.getName());
        row.put("sort", c.getSort());
        row.put("status", c.getStatus());
        return row;
    }

    public void deleteCategory(Long id) {
        SysCategory c = id == null ? null : categoryMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("类别不存在");
        }
        categoryMapper.deleteById(id);
    }

    // ------------------------------------------------------------------ 年级

    public List<Map<String, Object>> adminGrades(Long schoolId) {
        List<SysGrade> list = gradeMapper.selectList(new LambdaQueryWrapper<SysGrade>()
                .eq(schoolId != null, SysGrade::getSchoolId, schoolId)
                .orderByAsc(SysGrade::getSort)
                .orderByAsc(SysGrade::getId));
        return gradeViews(list);
    }

    private List<Map<String, Object>> gradeViews(List<SysGrade> list) {
        Map<Long, String> schoolNames = new LinkedHashMap<>();
        for (SysSchool s : schoolMapper.selectList(null)) {
            schoolNames.put(s.getId(), s.getName());
        }
        List<Map<String, Object>> rows = new ArrayList<>(list.size());
        for (SysGrade g : list) {
            rows.add(gradeView(g, schoolNames));
        }
        return rows;
    }

    private Map<String, Object> gradeView(SysGrade g, Map<Long, String> schoolNames) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", g.getId());
        long sid = g.getSchoolId() == null ? 0L : g.getSchoolId();
        row.put("schoolId", sid);
        row.put("schoolName", sid <= 0 ? "平台通用" : schoolNames.getOrDefault(sid, ""));
        row.put("name", g.getName());
        row.put("sort", g.getSort() == null ? 0 : g.getSort());
        row.put("status", g.getStatus());
        return row;
    }

    public Map<String, Object> saveGrade(Long id, Long schoolId, String name, Integer sort, String status) {
        String n = name == null ? "" : name.trim();
        SysGrade exist = id == null ? null : gradeMapper.selectById(id);
        if (id != null && exist == null) {
            throw BizException.notFound("年级不存在");
        }
        if (n.isEmpty()) {
            if (exist == null) {
                throw BizException.badRequest("年级名称不能为空");
            }
        } else if (n.length() > 32) {
            throw BizException.badRequest("年级名称不能超过32个字符");
        }
        SysGrade g = exist == null ? new SysGrade() : exist;
        long targetSchool = schoolId != null ? schoolId : (g.getSchoolId() == null ? 0L : g.getSchoolId());
        if (targetSchool > 0) {
            SysSchool school = schoolMapper.selectById(targetSchool);
            if (school == null) {
                throw BizException.notFound("学校不存在");
            }
        }
        if (!n.isEmpty()) {
            long dup = gradeMapper.selectCount(new LambdaQueryWrapper<SysGrade>()
                    .eq(SysGrade::getSchoolId, targetSchool)
                    .eq(SysGrade::getName, n)
                    .ne(id != null, SysGrade::getId, id));
            if (dup > 0) {
                throw BizException.conflict("同校下年级已存在");
            }
        }
        g.setSchoolId(targetSchool);
        if (!n.isEmpty()) {
            g.setName(n);
        }
        if (sort != null) {
            g.setSort(sort);
        } else if (g.getSort() == null) {
            g.setSort(0);
        }
        if (status != null && !status.isBlank()) {
            g.setStatus(status.trim().toUpperCase());
        } else if (g.getStatus() == null || g.getStatus().isBlank()) {
            g.setStatus("ENABLED");
        }
        if (exist == null) {
            gradeMapper.insert(g);
        } else {
            gradeMapper.updateById(g);
        }
        Map<Long, String> names = new LinkedHashMap<>();
        if (targetSchool > 0) {
            SysSchool s = schoolMapper.selectById(targetSchool);
            if (s != null) {
                names.put(s.getId(), s.getName());
            }
        }
        return gradeView(g, names);
    }

    public void deleteGrade(Long id) {
        SysGrade g = id == null ? null : gradeMapper.selectById(id);
        if (g == null) {
            throw BizException.notFound("年级不存在");
        }
        gradeMapper.deleteById(id);
    }

    // ------------------------------------------------------------------ 学校

    public List<Map<String, Object>> adminSchools() {
        List<SysSchool> list = schoolMapper.selectList(new LambdaQueryWrapper<SysSchool>()
                .orderByAsc(SysSchool::getId));
        List<Map<String, Object>> rows = new ArrayList<>(list.size());
        for (SysSchool s : list) {
            rows.add(schoolAdminView(s));
        }
        return rows;
    }

    public Map<String, Object> schoolAdminView(SysSchool s) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", s.getId());
        row.put("code", s.getCode() == null ? "" : s.getCode());
        row.put("name", s.getName());
        row.put("city", s.getCity());
        row.put("district", s.getDistrict());
        row.put("province", s.getProvince());
        row.put("latitude", s.getLatitude());
        row.put("longitude", s.getLongitude());
        row.put("batch", s.getBatch());
        row.put("level", s.getLevel());
        row.put("tags", s.getTags() == null ? "" : s.getTags());
        row.put("studentNum", s.getStudentNum());
        row.put("status", s.getStatus());
        row.put("intro", s.getIntro() == null ? "" : s.getIntro());
        row.put("president", s.getPresident() == null ? "" : s.getPresident());
        row.put("address", s.getAddress() == null ? "" : s.getAddress());
        row.put("createdAt", s.getCreatedAt());
        row.put("updatedAt", s.getUpdatedAt());
        return row;
    }

    /** 兼容旧签名（不传学校编码）。 */
    public Map<String, Object> saveSchool(Long id, String name, String city, String district, String province,
                                          BigDecimal latitude, BigDecimal longitude, String batch, String level,
                                          String tags, Integer studentNum, String status, String intro,
                                          String president, String address) {
        return saveSchool(id, name, city, district, province, latitude, longitude, batch, level, tags,
                studentNum, status, intro, president, address, null);
    }

    /** 新增/编辑学校（null 字段保持原值）；名称必填、不重名、基本字段长度校验；code=教育部学校代码。 */
    public Map<String, Object> saveSchool(Long id, String name, String city, String district, String province,
                                          BigDecimal latitude, BigDecimal longitude, String batch, String level,
                                          String tags, Integer studentNum, String status, String intro,
                                          String president, String address, String code) {
        SysSchool exist = id == null ? null : schoolMapper.selectById(id);
        if (id != null && exist == null) {
            throw BizException.notFound("学校不存在");
        }
        SysSchool s = exist == null ? new SysSchool() : exist;
        String n = name == null ? null : name.trim();
        if (exist == null) {
            if (n == null || n.isEmpty()) {
                throw BizException.badRequest("学校名称不能为空");
            }
        }
        if (n != null && n.isEmpty()) {
            throw BizException.badRequest("学校名称不能为空");
        }
        if (n != null) {
            if (n.length() > 64) {
                throw BizException.badRequest("学校名称不能超过64个字符");
            }
            long dup = schoolMapper.selectCount(new LambdaQueryWrapper<SysSchool>()
                    .eq(SysSchool::getName, n)
                    .ne(id != null, SysSchool::getId, id));
            if (dup > 0) {
                throw BizException.conflict("学校名称已存在");
            }
            s.setName(n);
        }
        if (studentNum != null) {
            if (studentNum < 0) {
                throw BizException.badRequest("学生人数不能为负数");
            }
            s.setStudentNum(studentNum);
        }
        if (city != null) {
            s.setCity(city.trim());
        }
        if (district != null) {
            s.setDistrict(district.trim());
        }
        if (province != null) {
            s.setProvince(province.trim());
        }
        if (latitude != null) {
            s.setLatitude(latitude);
        }
        if (longitude != null) {
            s.setLongitude(longitude);
        }
        if (batch != null) {
            s.setBatch(batch.trim());
        }
        if (level != null) {
            s.setLevel(level.trim());
        }
        if (tags != null) {
            s.setTags(com.textbook.loop.common.RichTextSanitizer.normalizeTags(tags));
        }
        if (intro != null) {
            s.setIntro(com.textbook.loop.common.RichTextSanitizer.sanitize(intro));
        }
        if (president != null) {
            s.setPresident(president.trim());
        }
        if (address != null) {
            s.setAddress(address.trim());
        }
        if (code != null) {
            String c = code.trim();
            if (c.length() > 32) {
                throw BizException.badRequest("学校编码不能超过32个字符");
            }
            if (!c.isEmpty()) {
                long dupCode = schoolMapper.selectCount(new LambdaQueryWrapper<SysSchool>()
                        .eq(SysSchool::getCode, c)
                        .ne(id != null, SysSchool::getId, id));
                if (dupCode > 0) {
                    throw BizException.conflict("学校编码已存在");
                }
            }
            s.setCode(c);
        }
        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase();
            if (!"ENABLED".equals(st) && !"DISABLED".equals(st)) {
                throw BizException.badRequest("学校状态只能是 ENABLED 或 DISABLED");
            }
            s.setStatus(st);
        } else if (exist == null) {
            s.setStatus("ENABLED");
        }
        if (exist == null) {
            schoolMapper.insert(s);
        } else {
            schoolMapper.updateById(s);
        }
        // 平台已录入的学校自动拥有一个学校专属频道（改名/启停同步）
        plazaService.syncSchoolChannel(s);
        return schoolAdminView(s);
    }

    public void deleteSchool(Long id) {
        SysSchool s = id == null ? null : schoolMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("学校不存在");
        }
        schoolMapper.deleteById(id);
        // 学校被删后停用其广场频道，保留历史动态
        plazaService.disableSchoolChannel(id);
    }
}
