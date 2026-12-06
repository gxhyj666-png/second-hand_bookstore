package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizOrders;
import com.textbook.loop.domain.SysSchool;
import com.textbook.loop.domain.SysTextbook;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.BizListingMapper;
import com.textbook.loop.mapper.BizOrdersMapper;
import com.textbook.loop.mapper.SysSchoolMapper;
import com.textbook.loop.mapper.SysTextbookMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * P3 发现能力：
 * <ul>
 *   <li>排行榜（教材 / 卖家 / 学校）：成交额与在售数，后台与用户端共用；</li>
 *   <li>AI 推荐：规则版（同校 + 热度 + 加急），app.ai-provider=LLM 时可替换为模型排序。</li>
 * </ul>
 * 数据量在「一个学校一学期」级别，一次取回内存聚合，避免 H2/MySQL 方言差异。
 */
@Service
public class DiscoveryService {

    private final BizOrdersMapper ordersMapper;
    private final BizListingMapper listingMapper;
    private final SysTextbookMapper textbookMapper;
    private final SysUserMapper userMapper;
    private final SysSchoolMapper schoolMapper;

    public DiscoveryService(BizOrdersMapper ordersMapper, BizListingMapper listingMapper,
                            SysTextbookMapper textbookMapper, SysUserMapper userMapper,
                            SysSchoolMapper schoolMapper) {
        this.ordersMapper = ordersMapper;
        this.listingMapper = listingMapper;
        this.textbookMapper = textbookMapper;
        this.userMapper = userMapper;
        this.schoolMapper = schoolMapper;
    }

    public List<Map<String, Object>> rankings(String type, int limit) {
        String t = type == null ? "textbook" : type.toLowerCase();
        int n = Math.max(1, Math.min(limit <= 0 ? 10 : limit, 50));
        List<BizOrders> done = ordersMapper.selectList(new LambdaQueryWrapper<BizOrders>()
                .eq(BizOrders::getStatus, "COMPLETED"));
        return switch (t) {
            case "seller" -> sellerRank(done, n);
            case "school" -> schoolRank(done, n);
            default -> textbookRank(done, n);
        };
    }

    private List<Map<String, Object>> textbookRank(List<BizOrders> orders, int limit) {
        Map<Long, Long> orderCount = new LinkedHashMap<>();
        Map<Long, BigDecimal> gmv = new LinkedHashMap<>();
        Map<Long, Long> listingIds = orders.stream().map(BizOrders::getListingId).distinct()
                .collect(Collectors.toMap(x -> x, x -> x));
        Map<Long, BizListing> listings = listingIds.isEmpty() ? Map.of()
                : listingMapper.selectBatchIds(listingIds.keySet()).stream()
                .collect(Collectors.toMap(BizListing::getId, x -> x));
        for (BizOrders o : orders) {
            BizListing l = listings.get(o.getListingId());
            if (l == null) {
                continue;
            }
            orderCount.merge(l.getTextbookId(), 1L, Long::sum);
            gmv.merge(l.getTextbookId(), o.getAmount() == null ? BigDecimal.ZERO : o.getAmount(), BigDecimal::add);
        }
        Map<Long, SysTextbook> books = orderCount.isEmpty() ? Map.of()
                : textbookMapper.selectBatchIds(orderCount.keySet()).stream()
                .collect(Collectors.toMap(SysTextbook::getId, x -> x));
        List<Map<String, Object>> rows = new ArrayList<>();
        gmv.entrySet().stream()
                .sorted(Map.Entry.<Long, BigDecimal>comparingByValue().reversed())
                .limit(limit)
                .forEach(e -> {
                    SysTextbook b = books.get(e.getKey());
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("type", "textbook");
                    m.put("id", e.getKey());
                    m.put("name", b == null ? "未知教材" : b.getTitle());
                    m.put("cover", b == null ? "" : b.getCoverUrl());
                    m.put("value", e.getValue());
                    m.put("count", orderCount.getOrDefault(e.getKey(), 0L));
                    rows.add(m);
                });
        return rows;
    }

    private List<Map<String, Object>> sellerRank(List<BizOrders> orders, int limit) {
        Map<Long, BigDecimal> gmv = new LinkedHashMap<>();
        Map<Long, Long> count = new LinkedHashMap<>();
        for (BizOrders o : orders) {
            if (o.getSellerId() == null) {
                continue;
            }
            gmv.merge(o.getSellerId(), o.getAmount() == null ? BigDecimal.ZERO : o.getAmount(), BigDecimal::add);
            count.merge(o.getSellerId(), 1L, Long::sum);
        }
        Map<Long, SysUser> users = gmv.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(gmv.keySet()).stream()
                .collect(Collectors.toMap(SysUser::getId, x -> x));
        List<Map<String, Object>> rows = new ArrayList<>();
        gmv.entrySet().stream()
                .sorted(Map.Entry.<Long, BigDecimal>comparingByValue().reversed())
                .limit(limit)
                .forEach(e -> {
                    SysUser u = users.get(e.getKey());
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("type", "seller");
                    m.put("id", e.getKey());
                    m.put("name", u == null ? "同学" : u.getNickname());
                    m.put("avatar", u == null ? "" : u.getAvatar());
                    m.put("creditScore", u == null ? 0 : u.getCreditScore());
                    m.put("value", e.getValue());
                    m.put("count", count.getOrDefault(e.getKey(), 0L));
                    rows.add(m);
                });
        return rows;
    }

    private List<Map<String, Object>> schoolRank(List<BizOrders> orders, int limit) {
        Map<Long, BizListing> listings = listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                        .eq(BizListing::getStatus, "ON_SALE"))
                .stream().collect(Collectors.toMap(BizListing::getId, x -> x));
        Map<Long, Long> onSale = new LinkedHashMap<>();
        for (BizListing l : listings.values()) {
            if (l.getSchoolId() != null && l.getSchoolId() > 0) {
                onSale.merge(l.getSchoolId(), 1L, Long::sum);
            }
        }
        Map<Long, BigDecimal> gmv = new LinkedHashMap<>();
        for (BizOrders o : orders) {
            BizListing l = listings.get(o.getListingId());
            if (l == null || l.getSchoolId() == null || l.getSchoolId() <= 0) {
                continue;
            }
            gmv.merge(l.getSchoolId(), o.getAmount() == null ? BigDecimal.ZERO : o.getAmount(), BigDecimal::add);
        }
        Map<Long, SysSchool> schools = schoolMapper.selectBatchIds(onSale.keySet().isEmpty() ? List.of(1L) : onSale.keySet())
                .stream().collect(Collectors.toMap(SysSchool::getId, x -> x));
        List<Long> ids = new ArrayList<>(onSale.keySet());
        for (Long id : gmv.keySet()) {
            if (!ids.contains(id)) {
                ids.add(id);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        ids.stream()
                .sorted(Comparator.comparingLong((Long id) -> gmv.getOrDefault(id, BigDecimal.ZERO).longValue()).reversed()
                        .thenComparingLong(id -> onSale.getOrDefault(id, 0L)).reversed())
                .limit(limit)
                .forEach(id -> {
                    SysSchool s = schools.get(id);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("type", "school");
                    m.put("id", id);
                    m.put("name", s == null ? "未知学校" : s.getName());
                    m.put("city", s == null ? "" : s.getCity());
                    m.put("value", gmv.getOrDefault(id, BigDecimal.ZERO));
                    m.put("count", onSale.getOrDefault(id, 0L));
                    rows.add(m);
                });
        return rows;
    }

    /** AI 推荐（规则版）：同校在售 + 排除自己 + 加急/浏览/收藏加权，取前 N。 */
    public List<Map<String, Object>> recommend(Long userId, Long schoolId, int limit) {
        int n = Math.max(1, Math.min(limit <= 0 ? 8 : limit, 30));
        List<BizListing> pool = listingMapper.selectList(new LambdaQueryWrapper<BizListing>()
                .eq(BizListing::getStatus, "ON_SALE")
                .eq(schoolId != null && schoolId > 0, BizListing::getSchoolId, schoolId)
                .ne(userId != null, BizListing::getSellerId, userId)
                .orderByDesc(BizListing::getPublishedAt)
                .last("limit 200"));
        LocalDateTime now = LocalDateTime.now();
        List<BizListing> sorted = pool.stream()
                .sorted(Comparator.comparingLong((BizListing l) -> score(l, now)).reversed())
                .limit(n)
                .toList();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BizListing l : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("title", l.getTitle());
            m.put("price", l.getPrice());
            m.put("coverUrl", l.getCoverUrl());
            m.put("conditionLevel", l.getConditionLevel());
            m.put("schoolId", l.getSchoolId());
            m.put("boosted", l.getBoostUntil() != null && l.getBoostUntil().isAfter(now));
            m.put("reason", l.getBoostUntil() != null && l.getBoostUntil().isAfter(now) ? "加急推荐" : "同校热门");
            rows.add(m);
        }
        return rows;
    }

    private long score(BizListing l, LocalDateTime now) {
        long s = (l.getViewCount() == null ? 0 : l.getViewCount())
                + 3L * (l.getFavoriteCount() == null ? 0 : l.getFavoriteCount());
        if (l.getBoostUntil() != null && l.getBoostUntil().isAfter(now)) {
            s += 1000;
        }
        return s;
    }
}
