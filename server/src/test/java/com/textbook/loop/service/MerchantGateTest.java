package com.textbook.loop.service;

import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.SysMerchant;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.SysMerchantMapper;
import com.textbook.loop.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商户工作台必须实名：审核通过但没做实名认证的商户，进不了工作台，也调不了商品/订单接口。
 *
 * <p>用一条临时商户数据（userId 从 9001 起）验证，避免动种子商户 id=3。</p>
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock"
})
@ActiveProfiles("test")
class MerchantGateTest {

    private static final long UID = 9001L;

    @Autowired
    private MerchantService merchantService;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private SysMerchantMapper merchantMapper;

    private Long unverifiedMerchant() {
        SysUser user = userMapper.selectById(UID);
        if (user == null) {
            user = new SysUser();
            user.setId(UID);
            user.setNickname("未实名商户");
            user.setPhone("13900009001");
            user.setRole("MERCHANT");
            user.setIdVerified(0);
            user.setStudentVerified(0);
            user.setVerifyState("UNVERIFIED");
            user.setStatus("NORMAL");
            user.setCreditScore(100);
            user.setMerchantId(0L);
            user.setCreatedAt(LocalDateTime.now());
            userMapper.insert(user);
        }
        SysMerchant m = merchantMapper.selectById(UID);
        if (m == null) {
            m = new SysMerchant();
            m.setId(UID);
            m.setUserId(UID);
            m.setShopName("未实名商户的店");
            m.setStatus("APPROVED");
            m.setContact("13900009001");
            m.setCreatedAt(LocalDateTime.now());
            merchantMapper.insert(m);
        }
        SysUser again = userMapper.selectById(UID);
        again.setIdVerified(0);
        userMapper.updateById(again);
        return UID;
    }

    @Test
    @DisplayName("没实名认证的商户：工作台与商品管理都被 40900 拦下")
    void dashboardRequiresRealName() {
        Long uid = unverifiedMerchant();

        BizException dash = assertThrows(BizException.class, () -> merchantService.dashboard(uid));
        assertEquals(40900, dash.getCode());
        assertTrue(dash.getMessage().contains("进入商户工作台需要先完成实名认证"),
                "实际提示：" + dash.getMessage());

        BizException list = assertThrows(BizException.class,
                () -> merchantService.listings(uid, null, null, 1, 10));
        assertEquals(40900, list.getCode());
        assertTrue(list.getMessage().contains("实名"));
    }

    @Test
    @DisplayName("实名认证通过后，同一商户可以正常进工作台")
    void dashboardWorksAfterRealName() {
        Long uid = unverifiedMerchant();
        SysUser user = userMapper.selectById(uid);
        user.setIdVerified(1);
        user.setVerifyState("VERIFIED");
        userMapper.updateById(user);

        Map<String, Object> data = merchantService.dashboard(uid);
        assertEquals(UID, ((Number) data.get("merchantId")).longValue());
        assertEquals("未实名商户的店", data.get("shopName"));
    }
}
