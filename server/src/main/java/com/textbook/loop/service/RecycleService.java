package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.textbook.loop.common.BizException;
import com.textbook.loop.common.PageResult;
import com.textbook.loop.domain.BizRecycleDemand;
import com.textbook.loop.domain.BizRecycleOrder;
import com.textbook.loop.domain.SysMerchant;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizRecycleDemandMapper;
import com.textbook.loop.mapper.BizRecycleOrderMapper;
import com.textbook.loop.mapper.SysMerchantMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 收书：商户发布收书需求（教材 / 品相 / 价格 / 名额），学生提交卖书申请，商户接单并线下完成。 */
@Service
public class RecycleService {

    private final BizRecycleDemandMapper demandMapper;
    private final BizRecycleOrderMapper orderMapper;
    private final SysMerchantMapper merchantMapper;
    private final SysUserMapper userMapper;

    public RecycleService(BizRecycleDemandMapper demandMapper, BizRecycleOrderMapper orderMapper,
                          SysMerchantMapper merchantMapper, SysUserMapper userMapper) {
        this.demandMapper = demandMapper;
        this.orderMapper = orderMapper;
        this.merchantMapper = merchantMapper;
        this.userMapper = userMapper;
    }

    /** 商户发布收书需求；school_id 取商户主账号所在学校。 */
    @Transactional
    public BizRecycleDemand publish(Long userId, String title, Long textbookId, String conditionLevel,
                                    BigDecimal price, Integer quota, String remark) {
        SysMerchant merchant = requireMerchant(userId);
        if (title == null || title.isBlank()) {
            throw BizException.badRequest("请填写收书书名");
        }
        BigDecimal p = price == null ? BigDecimal.ZERO : price.setScale(2, RoundingMode.HALF_UP);
        if (p.compareTo(BigDecimal.ZERO) < 0) {
            throw BizException.badRequest("收书价格不能为负数");
        }
        int q = quota == null ? 10 : quota;
        if (q <= 0 || q > 500) {
            throw BizException.badRequest("收书数量请填 1-500");
        }
        SysUser user = userMapper.selectById(userId);
        BizRecycleDemand d = new BizRecycleDemand();
        d.setPublisherId(userId);
        d.setMerchantId(merchant.getId());
        d.setSchoolId(user == null || user.getSchoolId() == null ? 1L : user.getSchoolId());
        d.setTextbookId(textbookId == null ? 0L : textbookId);
        d.setTitle(title.trim());
        d.setConditionLevel(conditionLevel == null || conditionLevel.isBlank() ? "GOOD" : conditionLevel.trim());
        d.setPrice(p);
        d.setQuota(q);
        d.setTaken(0);
        d.setStatus("OPEN");
        d.setRemark(remark == null ? "" : remark.trim());
        demandMapper.insert(d);
        return d;
    }

    public PageResult<Map<String, Object>> demands(Long userId, Long schoolId, long page, long size) {
        Page<BizRecycleDemand> result = demandMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizRecycleDemand>()
                        .eq(BizRecycleDemand::getStatus, "OPEN")
                        .eq(schoolId != null && schoolId > 0, BizRecycleDemand::getSchoolId, schoolId)
                        .orderByDesc(BizRecycleDemand::getId));
        List<Map<String, Object>> list = new ArrayList<>();
        List<Long> ids = result.getRecords().stream().map(BizRecycleDemand::getId).toList();
        java.util.Set<Long> applied = new java.util.HashSet<>();
        if (userId != null && !ids.isEmpty()) {
            for (BizRecycleOrder o : orderMapper.selectList(new LambdaQueryWrapper<BizRecycleOrder>()
                    .eq(BizRecycleOrder::getSellerId, userId)
                    .in(BizRecycleOrder::getDemandId, ids))) {
                applied.add(o.getDemandId());
            }
        }
        for (BizRecycleDemand d : result.getRecords()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", d.getId());
            item.put("title", d.getTitle());
            item.put("price", d.getPrice());
            item.put("conditionLevel", d.getConditionLevel());
            item.put("quota", d.getQuota());
            item.put("taken", d.getTaken());
            item.put("remaining", Math.max(0, d.getQuota() - d.getTaken()));
            item.put("schoolId", d.getSchoolId());
            item.put("remark", d.getRemark());
            item.put("status", d.getStatus());
            item.put("createdAt", d.getCreatedAt());
            item.put("applied", applied.contains(d.getId()));
            list.add(item);
        }
        return new PageResult<>(list, result.getTotal(), page, size);
    }

    public PageResult<BizRecycleDemand> mine(Long userId, long page, long size) {
        Page<BizRecycleDemand> result = demandMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizRecycleDemand>()
                        .eq(BizRecycleDemand::getPublisherId, userId)
                        .orderByDesc(BizRecycleDemand::getId));
        return new PageResult<>(result.getRecords(), result.getTotal(), page, size);
    }

    @Transactional
    public BizRecycleOrder apply(Long userId, Long demandId, String meetPlace, String remark) {
        BizRecycleDemand d = demandMapper.selectById(demandId);
        if (d == null) {
            throw BizException.notFound("收书需求不存在");
        }
        if (!"OPEN".equals(d.getStatus())) {
            throw BizException.conflict("该收书需求已关闭");
        }
        if (d.getPublisherId().equals(userId)) {
            throw BizException.badRequest("不能申请自己发布的收书需求");
        }
        if (d.getTaken() >= d.getQuota()) {
            throw BizException.conflict("该需求名额已满");
        }
        BizRecycleOrder o = new BizRecycleOrder();
        o.setDemandId(demandId);
        o.setSellerId(userId);
        o.setMerchantId(d.getMerchantId());
        o.setTitle(d.getTitle());
        o.setPrice(d.getPrice());
        o.setStatus("PENDING");
        o.setMeetPlace(meetPlace == null ? "" : meetPlace.trim());
        o.setRemark(remark == null ? "" : remark.trim());
        o.setCreatedAt(LocalDateTime.now());
        try {
            orderMapper.insert(o);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("你已经申请过这个收书需求");
        }
        return o;
    }

    public PageResult<Map<String, Object>> merchantOrders(Long userId, String status, long page, long size) {
        SysMerchant m = requireMerchant(userId);
        Page<BizRecycleOrder> result = orderMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizRecycleOrder>()
                        .eq(BizRecycleOrder::getMerchantId, m.getId())
                        .eq(status != null && !status.isBlank(), BizRecycleOrder::getStatus, status)
                        .orderByDesc(BizRecycleOrder::getId));
        return new PageResult<>(annotate(result.getRecords()), result.getTotal(), page, size);
    }

    public PageResult<Map<String, Object>> myApplies(Long userId, long page, long size) {
        Page<BizRecycleOrder> result = orderMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<BizRecycleOrder>()
                        .eq(BizRecycleOrder::getSellerId, userId)
                        .orderByDesc(BizRecycleOrder::getId));
        return new PageResult<>(annotate(result.getRecords()), result.getTotal(), page, size);
    }

    @Transactional
    public BizRecycleOrder accept(Long userId, Long orderId) {
        BizRecycleOrder o = requireOrder(orderId);
        BizRecycleDemand d = demandMapper.selectById(o.getDemandId());
        if (d == null || !d.getPublisherId().equals(userId)) {
            throw BizException.forbidden("只能处理自己发布的收书需求");
        }
        if (!"PENDING".equals(o.getStatus())) {
            throw BizException.conflict("该申请当前状态不可接单：" + o.getStatus());
        }
        if (d.getTaken() >= d.getQuota()) {
            throw BizException.conflict("该需求名额已满");
        }
        o.setStatus("ACCEPTED");
        orderMapper.updateById(o);
        demandMapper.update(null, new LambdaUpdateWrapper<BizRecycleDemand>()
                .eq(BizRecycleDemand::getId, d.getId())
                .set(BizRecycleDemand::getTaken, d.getTaken() + 1));
        if (d.getTaken() + 1 >= d.getQuota()) {
            demandMapper.update(null, new LambdaUpdateWrapper<BizRecycleDemand>()
                    .eq(BizRecycleDemand::getId, d.getId())
                    .set(BizRecycleDemand::getStatus, "CLOSED"));
        }
        return o;
    }

    @Transactional
    public BizRecycleOrder complete(Long userId, Long orderId) {
        BizRecycleOrder o = requireOrder(orderId);
        BizRecycleDemand d = demandMapper.selectById(o.getDemandId());
        if (d == null || !d.getPublisherId().equals(userId)) {
            throw BizException.forbidden("只能处理自己发布的收书需求");
        }
        if (!"ACCEPTED".equals(o.getStatus())) {
            throw BizException.conflict("只有已接单的申请可以完成：" + o.getStatus());
        }
        o.setStatus("COMPLETED");
        o.setCompletedAt(LocalDateTime.now());
        orderMapper.updateById(o);
        return o;
    }

    @Transactional
    public BizRecycleOrder cancel(Long userId, Long orderId) {
        BizRecycleOrder o = requireOrder(orderId);
        if (!o.getSellerId().equals(userId)) {
            throw BizException.forbidden("只能取消自己的申请");
        }
        if (!"PENDING".equals(o.getStatus())) {
            throw BizException.conflict("只有待接单的申请可以取消");
        }
        o.setStatus("CANCELLED");
        orderMapper.updateById(o);
        return o;
    }

    @Transactional
    public BizRecycleDemand close(Long userId, Long demandId) {
        BizRecycleDemand d = demandMapper.selectById(demandId);
        if (d == null) {
            throw BizException.notFound("收书需求不存在");
        }
        if (!d.getPublisherId().equals(userId)) {
            throw BizException.forbidden("只能关闭自己发布的需求");
        }
        d.setStatus("CLOSED");
        demandMapper.updateById(d);
        return d;
    }

    private List<Map<String, Object>> annotate(List<BizRecycleOrder> rows) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (rows.isEmpty()) {
            return list;
        }
        List<Long> sellerIds = rows.stream().map(BizRecycleOrder::getSellerId).distinct().toList();
        Map<Long, SysUser> users = new LinkedHashMap<>();
        for (SysUser u : userMapper.selectBatchIds(sellerIds)) {
            users.put(u.getId(), u);
        }
        for (BizRecycleOrder o : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", o.getId());
            item.put("demandId", o.getDemandId());
            item.put("title", o.getTitle());
            item.put("price", o.getPrice());
            item.put("status", o.getStatus());
            item.put("meetPlace", o.getMeetPlace());
            item.put("remark", o.getRemark());
            item.put("createdAt", o.getCreatedAt());
            item.put("completedAt", o.getCompletedAt());
            SysUser u = users.get(o.getSellerId());
            item.put("sellerNickname", u == null ? "同学" : u.getNickname());
            item.put("sellerPhone", mask(u == null ? "" : u.getPhone()));
            list.add(item);
        }
        return list;
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone == null ? "" : phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private BizRecycleOrder requireOrder(Long id) {
        BizRecycleOrder o = orderMapper.selectById(id);
        if (o == null) {
            throw BizException.notFound("收书申请不存在");
        }
        return o;
    }

    private SysMerchant requireMerchant(Long userId) {
        SysMerchant m = merchantMapper.selectOne(new LambdaQueryWrapper<SysMerchant>()
                .eq(SysMerchant::getUserId, userId).last("limit 1"));
        if (m == null || !"APPROVED".equals(m.getStatus())) {
            throw BizException.forbidden("收书功能仅对审核通过的商户开放");
        }
        return m;
    }
}
