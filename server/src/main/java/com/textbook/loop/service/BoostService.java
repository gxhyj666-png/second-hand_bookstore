package com.textbook.loop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.textbook.loop.common.BizException;
import com.textbook.loop.config.AppProps;
import com.textbook.loop.domain.BizListing;
import com.textbook.loop.domain.BizListingBoost;
import com.textbook.loop.domain.BizPayment;
import com.textbook.loop.mapper.BizListingBoostMapper;
import com.textbook.loop.mapper.BizListingMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 加急销售：卖家付费把商品置顶到检索结果前面（biz_listing.boost_until 排序优先）。
 * 单价 5 元 / 3 天（app.boost-price / app.boost-days），按天数向上取整周期。
 */
@Service
public class BoostService {

    private final BizListingMapper listingMapper;
    private final BizListingBoostMapper boostMapper;
    private final PaymentService paymentService;
    private final AppProps props;

    public BoostService(BizListingMapper listingMapper, BizListingBoostMapper boostMapper,
                        PaymentService paymentService, AppProps props) {
        this.listingMapper = listingMapper;
        this.boostMapper = boostMapper;
        this.paymentService = paymentService;
        this.props = props;
    }

    /** 兼容老调用：PC 端。 */
    public Map<String, Object> buy(Long userId, Long listingId, Integer days, String channel) {
        return buy(userId, listingId, days, channel, "PC", null);
    }

    /**
     * 加急购买：mock 立即生效；微信 / 支付宝走预下单，返回待支付信息（二维码或跳转链接），
     * 到账后由支付回调 / 查单调用 PaymentService.settleBoostPayment 延长 boost_until。
     */
    @Transactional
    public Map<String, Object> buy(Long userId, Long listingId, Integer days, String channel,
                                   String client, String clientIp) {
        BizListing l = listingMapper.selectById(listingId);
        if (l == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!l.getSellerId().equals(userId)) {
            throw BizException.forbidden("只能给自己的商品加急");
        }
        if (!"ON_SALE".equals(l.getStatus())) {
            throw BizException.conflict("只有已上架的商品可以加急，请先上架");
        }
        int d = days == null ? props.getBoostDays() : days;
        if (d < 1 || d > 30) {
            throw BizException.badRequest("加急天数需在 1-30 天之间");
        }
        int cycles = (int) Math.ceil(d * 1.0 / Math.max(1, props.getBoostDays()));
        BigDecimal amount = BigDecimal.valueOf(props.getBoostPrice())
                .multiply(BigDecimal.valueOf(cycles)).setScale(2, RoundingMode.HALF_UP);
        BizPayment pay = paymentService.chargeScene(userId, "BOOST", amount, channel,
                client, clientIp, "同窗书加急推广-" + listingId, listingId, String.valueOf(d));
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("days", d);
        map.put("amount", amount);
        map.put("planDays", d);
        if (!"PAID".equals(pay.getStatus())) {
            map.put("paid", false);
            map.put("payNo", pay.getPayNo());
            map.putAll(paymentService.payView(pay));
            return map;
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime base = l.getBoostUntil() != null && l.getBoostUntil().isAfter(now)
                ? l.getBoostUntil() : now;
        LocalDateTime until = base.plusDays(d);
        l.setBoostUntil(until);
        listingMapper.updateById(l);

        BizListingBoost b = new BizListingBoost();
        b.setListingId(listingId);
        b.setSellerId(userId);
        b.setDays(d);
        b.setAmount(amount);
        b.setPayNo(pay.getPayNo());
        b.setStatus("ACTIVE");
        b.setStartAt(now);
        b.setExpireAt(until);
        b.setCreatedAt(now);
        boostMapper.insert(b);
        map.put("paid", true);
        map.put("id", b.getId());
        map.put("listingId", listingId);
        map.put("payNo", pay.getPayNo());
        map.put("status", "ACTIVE");
        map.put("startAt", now);
        map.put("expireAt", until);
        return map;
    }

    public BizListingBoost active(Long userId, Long listingId) {
        BizListing l = listingMapper.selectById(listingId);
        if (l == null) {
            throw BizException.notFound("商品不存在");
        }
        if (!l.getSellerId().equals(userId)) {
            throw BizException.forbidden("只能查看自己商品的加急状态");
        }
        return boostMapper.selectOne(new LambdaQueryWrapper<BizListingBoost>()
                .eq(BizListingBoost::getListingId, listingId)
                .eq(BizListingBoost::getStatus, "ACTIVE")
                .orderByDesc(BizListingBoost::getId)
                .last("limit 1"));
    }
}
