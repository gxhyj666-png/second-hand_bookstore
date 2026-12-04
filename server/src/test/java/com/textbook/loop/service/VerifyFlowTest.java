package com.textbook.loop.service;

import com.textbook.loop.common.BizException;
import com.textbook.loop.domain.SysUser;
import com.textbook.loop.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 学生认证状态机的回归测试。
 *
 * <p>钉住的不变量：学生证照片无法自动核验，<b>提交材料只能进 PENDING</b>，
 * 学生身份标记（student_verified）只由管理员审核通过时发放；实名与学生
 * 两边都过了才算 VERIFIED。之前 {@code IdentityService.verifyStudent} 会
 * 在 mock 通道下直接把 student_verified 置 1、verify_state 置 VERIFIED，
 * 等于绕过人工审核。</p>
 */
@SpringBootTest(properties = {
        "app.identity-provider=mock",
        "app.isbn-provider=mock",
        "app.sms-provider=mock"
})
@ActiveProfiles("test")
class VerifyFlowTest {

    private static final long ADMIN = 1L;
    private static final AtomicLong SEQ = new AtomicLong(0);

    @Autowired
    private IdentityService identityService;

    @Autowired
    private AdminService adminService;

    @Autowired
    private SysUserMapper userMapper;

    /** 造一个未认证的普通用户，避免用例之间互相干扰。 */
    private Long newUser(String nickname) {
        SysUser u = new SysUser();
        u.setNickname(nickname);
        u.setPhone("1370000" + String.format("%04d", SEQ.incrementAndGet()));
        u.setRole("STUDENT");
        u.setCreditScore(100);
        u.setVerifyState("UNVERIFIED");
        u.setStatus("NORMAL");
        u.setIdVerified(0);
        u.setStudentVerified(0);
        u.setFaceVerified(0);
        userMapper.insert(u);
        return u.getId();
    }

    private Map<String, Object> submitStudent(Long userId) {
        return identityService.verifyStudent(userId, "桂林航天工业学院", "2023070099",
                "demo/cover.jpg", "demo/info.jpg");
    }

    @Test
    @DisplayName("提交学生证材料只进 PENDING，不发放学生身份")
    void studentSubmitGoesPending() {
        Long userId = newUser("待审学生");
        Map<String, Object> s = submitStudent(userId);

        assertEquals("PENDING", s.get("verifyState"));
        assertEquals(Boolean.FALSE, s.get("studentVerified"));
        assertEquals(Boolean.FALSE, s.get("canTrade"));
    }

    @Test
    @DisplayName("重复提交学生证材料应 40900")
    void studentSubmitTwiceIsRejected() {
        Long userId = newUser("重复提交");
        submitStudent(userId);

        BizException e = assertThrows(BizException.class, () -> submitStudent(userId));
        assertEquals(40900, e.getCode());
    }

    @Test
    @DisplayName("管理员通过后发放学生身份；实名没过时整体仍 PENDING，实名通过才 VERIFIED")
    void adminApproveThenRealNameCompletes() {
        Long userId = newUser("审核通过");
        submitStudent(userId);

        adminService.verifyStudent(ADMIN, userId, true, "材料齐全");
        Map<String, Object> afterApprove = identityService.status(userId);
        assertEquals(Boolean.TRUE, afterApprove.get("studentVerified"));
        assertEquals("PENDING", afterApprove.get("verifyState"));
        assertEquals(Boolean.FALSE, afterApprove.get("canTrade"));

        identityService.verifyIdCard(userId, "流程测试", "110101200301015673",
                "demo/front.jpg", "demo/back.jpg");
        Map<String, Object> afterRealName = identityService.status(userId);
        assertEquals(Boolean.TRUE, afterRealName.get("idVerified"));
        assertEquals("VERIFIED", afterRealName.get("verifyState"));
        assertEquals(Boolean.TRUE, afterRealName.get("canTrade"));
    }

    @Test
    @DisplayName("管理员驳回后状态 REJECTED 且没有学生身份")
    void adminRejectClearsStudentFlag() {
        Long userId = newUser("审核驳回");
        submitStudent(userId);

        adminService.verifyStudent(ADMIN, userId, false, "学生证照片模糊");
        Map<String, Object> s = identityService.status(userId);
        assertEquals("REJECTED", s.get("verifyState"));
        assertFalse((Boolean) s.get("studentVerified"));
        assertFalse((Boolean) s.get("canTrade"));
    }

    @Test
    @DisplayName("审核通过前不允许交易")
    void cannotTradeBeforeReview() {
        Long userId = newUser("未审核");
        submitStudent(userId);

        BizException e = assertThrows(BizException.class,
                () -> identityService.requireTradePermission(userId));
        assertEquals(40300, e.getCode());
        assertTrue(e.getMessage().contains("学生认证") || e.getMessage().contains("实名认证"));
    }

    @Test
    @DisplayName("学生证材料不全应 40000")
    void studentSubmitRequiresPhotos() {
        Long userId = newUser("缺材料");

        BizException e = assertThrows(BizException.class,
                () -> identityService.verifyStudent(userId, "桂林航天工业学院", "2023070099", "", "demo/info.jpg"));
        assertEquals(40000, e.getCode());
    }
    @Test
    @DisplayName("商户账号没有学生认证：实名通过即可经营，提交学生认证被拒")
    void merchantHasNoStudentVerification() {
        SysUser u = new SysUser();
        u.setNickname("新商户");
        u.setPhone("1360000" + String.format("%04d", SEQ.incrementAndGet()));
        u.setRole("MERCHANT");
        u.setMerchantId(0L);
        u.setCreditScore(100);
        u.setVerifyState("UNVERIFIED");
        u.setStatus("NORMAL");
        u.setIdVerified(0);
        u.setStudentVerified(0);
        u.setFaceVerified(0);
        userMapper.insert(u);
        Long userId = u.getId();

        Map<String, Object> afterId = identityService.verifyIdCard(userId, "张三", "110101199001011237",
                "demo/id-front.jpg", "demo/id-back.jpg");
        assertEquals(Boolean.TRUE, afterId.get("merchant"));
        assertEquals("VERIFIED", afterId.get("verifyState"));
        assertEquals(Boolean.TRUE, afterId.get("canTrade"));
        // 交易前置校验对商户只看实名与账号状态，不要求学生认证
        identityService.requireTradePermission(userId);

        BizException e = assertThrows(BizException.class, () -> submitStudent(userId));
        assertTrue(e.getMessage().contains("商户账号不需要学生认证"));
        // 商户即使没传学生证材料，也要先被告知「不需要学生认证」，而不是「材料不全」
        BizException noMaterials = assertThrows(BizException.class,
                () -> identityService.verifyStudent(userId, null, null, null, null));
        assertEquals(40900, noMaterials.getCode());
        assertTrue(noMaterials.getMessage().contains("商户账号不需要学生认证"));
        assertEquals(Boolean.FALSE, identityService.status(userId).get("studentVerified"));
    }
}
