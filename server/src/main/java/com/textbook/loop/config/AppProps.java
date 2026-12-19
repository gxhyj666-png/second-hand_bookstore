package com.textbook.loop.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 应用自定义配置（application.yml 的 app.* 前缀）。
 */
@ConfigurationProperties(prefix = "app")
public class AppProps {

    /** JWT 签名密钥，长度至少 32 字节 */
    private String jwtSecret = "textbook-loop-dev-secret-key-please-change-in-production";
    /** JWT 有效期（小时） */
    private int jwtTtlHours = 168;
    /** 订单支付超时（分钟）：待支付仅维持 5 分钟，超时自动关闭 */
    private int orderExpireMinutes = 10;
    /** 平台服务费比例 */
    /** 支付通道：mock 本地直接成功 / wechat / alipay（需先配置商户号与证书） */
    private String payProvider = "mock";

    private String wechatMchId = "";

    private String wechatAppId = "";

    /** 商户 API 证书序列号（微信商户平台 → API 安全 → 商户 API 证书） */
    private String wechatSerialNo = "";

    /** 商户 API 私钥 pem 文件路径（apiclient_key.pem，建议绝对路径或 classpath: 前缀） */
    private String wechatPrivateKeyPath = "";

    /** APIv3 密钥（32 字节，商户平台 → API 安全 → APIv3 密钥） */
    private String wechatApiV3Key = "";

    /** 支付结果回调地址，必须公网可达 */
    private String wechatNotifyUrl = "";

    /** 微信支付模式：native 扫码（默认）/ h5 / jsapi（预留） */
    private String wechatPayMode = "native";

    /**
     * 微信支付公钥模式（新商户默认）：商户平台「API 安全 → 微信支付公钥」的公钥 ID 与文件路径。
     * 两项都配了就走公钥模式，不再调用 /v3/certificates 下载平台证书（老商户才是平台证书模式）。
     */
    private String wechatPublicKeyId = "";

    private String wechatPublicKeyPath = "";

    private String alipayAppId = "";

    /** 支付宝应用私钥 pem 路径（RSA2 签名用） */
    private String alipayPrivateKeyPath = "";

    /** 支付宝公钥 pem 路径（验签回调/同步结果用） */
    private String alipayPublicKeyPath = "";

    /** 支付宝异步通知地址，必须公网可达，如 https://域名/api/v1/pay/alipay/notify */
    private String alipayNotifyUrl = "";

    /** 支付宝同步跳回地址（用户付完款回到页面），可空 */
    private String alipayReturnUrl = "";

    /** 支付宝网关，默认生产网关 */
    private String alipayGateway = "https://openapi.alipay.com/gateway.do";

    private double commissionRate = 0.05;
    /** 运营推广提成比例（下线订单核销后按成交额计提） */
    private double promoterRate = 0.01;
    /** 运营拉新奖励（每人一次性，单位元；凭推广链接完成登录/注册即计给该运营） */
    private double signupReward = 0.10;
    /** 两级分销：一级（直接邀请人）按成交额计提比例 */
    private double distributionRate1 = 0.01;
    /** 两级分销：二级（邀请人的邀请人）按成交额计提比例 */
    private double distributionRate2 = 0.005;
    /** 商户会员包月价格（元） */
    private double membershipMonthPrice = 12.0;
    /** 商户会员包年价格（元） */
    private double membershipYearPrice = 98.0;
    /** 商户会员包月免平台服务费本数 */
    private int membershipMonthQuota = 12;
    /** 商户会员包年免平台服务费本数 */
    private int membershipYearQuota = 100;
    /** 提现单笔最低金额（元） */
    private double withdrawMinAmount = 10.0;
    /** 上传文件落盘目录（图片/视频），生产可指向对象存储挂载点 */
    private String uploadDir = "./uploads";
    /** 文件存储通道：LOCAL（本地落盘）/ OSS（阿里云对象存储，需配 oss-*） */
    private String uploadProvider = "LOCAL";
    /** OSS Endpoint，如 oss-cn-shenzhen.aliyuncs.com */
    private String ossEndpoint = "";
    /** OSS Bucket */
    private String ossBucket = "";
    /** OSS AccessKeyId */
    private String ossAccessKeyId = "";
    /** OSS AccessKeySecret */
    private String ossAccessKeySecret = "";
    /** OSS 公网访问前缀（CDN 或 https://<bucket>.<endpoint>） */
    private String ossPublicBase = "";
    /** AI 能力通道：RULE（本地敏感词 + 规则推荐）/ LLM（接真实模型，需先实现 ApiAiProvider） */
    private String aiProvider = "RULE";
    /** 求购需求服务费：元/本（v1.4 起免费发布，仅保留配置键兼容） */
    private double wantPricePerCopy = 2.0;
    /** 求购加急置顶单价：元/本（v1.4） */
    private double wantBoostPrice = 2.0;
    /** 求购加急置顶天数（v1.4） */
    private int wantBoostDays = 3;
    /** 线上 Web 基础地址（运营推广二维码链接用，v1.4） */
    private String webBaseUrl = "https://114-55-1-139.sslip.io";
    /** 加急销售单价（元/周期） */
    private double boostPrice = 5.0;
    /** 加急周期天数 */
    private int boostDays = 3;
    /** 核销码签名密钥 */
    private String verifySecret = "verify-code-dev-secret-please-change";
    /** 核销码轮换窗口（秒） */
    private int verifyWindowSeconds = 30;
    /** 核销码有效期（分钟）：买家出示、卖家核销 */
    private int verifyCodeTtlMinutes = 15;
    /** 短信验证码有效期（秒） */
    private int smsCodeTtlSeconds = 300;
    /** 开发模式：不真正发短信，验证码写日志并随响应返回；生产置 false 接阿里云 SMS */
    private boolean mockSms = true;

    /** 同一手机号两次发送验证码的最小间隔（秒）；开发期可调小以便反复跑冒烟脚本 */
    private int smsIntervalSeconds = 60;
    /** 短信通道：mock（默认，验证码回传）/ spug（Spug 推送助手短信验证码接口） */
    private String smsProvider = "mock";
    /** Spug 推送助手：官方短信验证码模板编码（{@code /sms/<TEMPLATE_CODE>} 里的那一段） */
    private String spugTemplateCode = "";
    /** Spug 推送助手接口基地址 */
    private String spugBaseUrl = "https://push.spug.cc";
    /** 调用 Spug 的超时（秒） */
    private int spugTimeoutSeconds = 8;
    /** 开发模式：实名/学生/人脸走本地模拟通过；生产置 false 接三方实人认证 */
    private boolean mockIdentity = true;
    /** ISBN 元数据通道：mock（只查本地教材库）/ market（阿里云云市场 ISBN 标准书号查询） */
    private String isbnProvider = "mock";
    /** 阿里云云市场 ISBN 查询接口地址 */
    private String aliyunMarketIsbnUrl = "https://lhisbnshcx.market.alicloudapi.com/isbn/query";
    /** 实名核验通道：mock（仅 GB11643 本地校验）/ aliyun（阿里云云市场身份证二要素） */
    private String identityProvider = "mock";
    /** 阿里云云市场二要素 AppCode（凭证，只放服务端，勿进前端/仓库） */
    private String aliyunMarketAppcode = "";
    /** 阿里云云市场二要素接口地址 */
    private String aliyunMarketIdcheckUrl = "https://verifytwo.market.alicloudapi.com/identity/verify_id_name";
    /** 实名核验调用超时（秒） */
    private int realnameTimeoutSeconds = 8;
    /**
     * 允许跨域访问的来源（逗号分隔）。默认只放行本地开发端口；
     * 生产前端与后端同源，配空字符串即可完全不启用 CORS。
     */
    private String corsAllowedOrigins = "http://localhost:5173,http://localhost:5174,http://127.0.0.1:5173,http://127.0.0.1:5174";

    /**
     * 学校学制：UNDERGRADUATE=本科四年制（年级可选当年及前三年，共 4 个），
     * JUNIOR=专科三年制（可选当年及前两年，共 3 个）。年级区间由它决定，
     * 保证学生身份只落在还在读的年份里。
     */
    private String schoolLevel = "UNDERGRADUATE";

    public String getSchoolLevel() {
        return schoolLevel;
    }

    public void setSchoolLevel(String schoolLevel) {
        this.schoolLevel = schoolLevel;
    }

    public String getIdentityProvider() {
        return identityProvider;
    }

    public void setIdentityProvider(String identityProvider) {
        this.identityProvider = identityProvider;
    }

    public String getAliyunMarketAppcode() {
        return aliyunMarketAppcode;
    }

    public void setAliyunMarketAppcode(String aliyunMarketAppcode) {
        this.aliyunMarketAppcode = aliyunMarketAppcode;
    }

    public String getAliyunMarketIdcheckUrl() {
        return aliyunMarketIdcheckUrl;
    }

    public void setAliyunMarketIdcheckUrl(String aliyunMarketIdcheckUrl) {
        this.aliyunMarketIdcheckUrl = aliyunMarketIdcheckUrl;
    }

    public String getCorsAllowedOrigins() {
        return corsAllowedOrigins;
    }

    public void setCorsAllowedOrigins(String corsAllowedOrigins) {
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    public int getRealnameTimeoutSeconds() {
        return realnameTimeoutSeconds;
    }

    public void setRealnameTimeoutSeconds(int realnameTimeoutSeconds) {
        this.realnameTimeoutSeconds = realnameTimeoutSeconds;
    }

    public String getSmsProvider() {
        return smsProvider;
    }

    public void setSmsProvider(String smsProvider) {
        this.smsProvider = smsProvider;
    }

    public String getSpugTemplateCode() {
        return spugTemplateCode;
    }

    public void setSpugTemplateCode(String spugTemplateCode) {
        this.spugTemplateCode = spugTemplateCode;
    }

    public String getSpugBaseUrl() {
        return spugBaseUrl;
    }

    public void setSpugBaseUrl(String spugBaseUrl) {
        this.spugBaseUrl = spugBaseUrl;
    }

    public int getSpugTimeoutSeconds() {
        return spugTimeoutSeconds;
    }

    public void setSpugTimeoutSeconds(int spugTimeoutSeconds) {
        this.spugTimeoutSeconds = spugTimeoutSeconds;
    }


    public int getVerifyCodeTtlMinutes() {
        return verifyCodeTtlMinutes;
    }

    public void setVerifyCodeTtlMinutes(int verifyCodeTtlMinutes) {
        this.verifyCodeTtlMinutes = verifyCodeTtlMinutes;
    }

    public int getSmsCodeTtlSeconds() {
        return smsCodeTtlSeconds;
    }

    public void setSmsCodeTtlSeconds(int smsCodeTtlSeconds) {
        this.smsCodeTtlSeconds = smsCodeTtlSeconds;
    }

    public boolean isMockSms() {
        return mockSms;
    }

    public void setMockSms(boolean mockSms) {
        this.mockSms = mockSms;
    }

    public int getSmsIntervalSeconds() {
        return smsIntervalSeconds;
    }

    public void setSmsIntervalSeconds(int smsIntervalSeconds) {
        this.smsIntervalSeconds = smsIntervalSeconds;
    }

    public boolean isMockIdentity() {
        return mockIdentity;
    }

    public void setMockIdentity(boolean mockIdentity) {
        this.mockIdentity = mockIdentity;
    }

    public String getIsbnProvider() {
        return isbnProvider;
    }

    public void setIsbnProvider(String isbnProvider) {
        this.isbnProvider = isbnProvider;
    }

    public String getAliyunMarketIsbnUrl() {
        return aliyunMarketIsbnUrl;
    }

    public void setAliyunMarketIsbnUrl(String aliyunMarketIsbnUrl) {
        this.aliyunMarketIsbnUrl = aliyunMarketIsbnUrl;
    }

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    public int getJwtTtlHours() {
        return jwtTtlHours;
    }

    public void setJwtTtlHours(int jwtTtlHours) {
        this.jwtTtlHours = jwtTtlHours;
    }

    public int getOrderExpireMinutes() {
        return orderExpireMinutes;
    }

    public void setOrderExpireMinutes(int orderExpireMinutes) {
        this.orderExpireMinutes = orderExpireMinutes;
    }

    public double getCommissionRate() {
        return commissionRate;
    }

    public void setCommissionRate(double commissionRate) {
        this.commissionRate = commissionRate;
    }

    public String getPayProvider() { return payProvider; }

    public void setPayProvider(String payProvider) { this.payProvider = payProvider; }

    public String getWechatMchId() { return wechatMchId; }

    public void setWechatMchId(String wechatMchId) { this.wechatMchId = wechatMchId; }

    public String getWechatAppId() { return wechatAppId; }

    public void setWechatAppId(String wechatAppId) { this.wechatAppId = wechatAppId; }

    public String getWechatSerialNo() { return wechatSerialNo; }

    public void setWechatSerialNo(String wechatSerialNo) { this.wechatSerialNo = wechatSerialNo; }

    public String getWechatPrivateKeyPath() { return wechatPrivateKeyPath; }

    public void setWechatPrivateKeyPath(String wechatPrivateKeyPath) { this.wechatPrivateKeyPath = wechatPrivateKeyPath; }

    public String getWechatApiV3Key() { return wechatApiV3Key; }

    public void setWechatApiV3Key(String wechatApiV3Key) { this.wechatApiV3Key = wechatApiV3Key; }

    public String getWechatNotifyUrl() { return wechatNotifyUrl; }

    public void setWechatNotifyUrl(String wechatNotifyUrl) { this.wechatNotifyUrl = wechatNotifyUrl; }

    public String getWechatPayMode() { return wechatPayMode; }

    public void setWechatPayMode(String wechatPayMode) { this.wechatPayMode = wechatPayMode; }

    public String getWechatPublicKeyId() { return wechatPublicKeyId; }

    public void setWechatPublicKeyId(String wechatPublicKeyId) { this.wechatPublicKeyId = wechatPublicKeyId; }

    public String getWechatPublicKeyPath() { return wechatPublicKeyPath; }

    public void setWechatPublicKeyPath(String wechatPublicKeyPath) { this.wechatPublicKeyPath = wechatPublicKeyPath; }

    public String getAlipayAppId() { return alipayAppId; }

    public void setAlipayAppId(String alipayAppId) { this.alipayAppId = alipayAppId; }

    public String getAlipayPrivateKeyPath() { return alipayPrivateKeyPath; }

    public void setAlipayPrivateKeyPath(String alipayPrivateKeyPath) { this.alipayPrivateKeyPath = alipayPrivateKeyPath; }

    public String getAlipayPublicKeyPath() { return alipayPublicKeyPath; }

    public void setAlipayPublicKeyPath(String alipayPublicKeyPath) { this.alipayPublicKeyPath = alipayPublicKeyPath; }

    public String getAlipayNotifyUrl() { return alipayNotifyUrl; }

    public void setAlipayNotifyUrl(String alipayNotifyUrl) { this.alipayNotifyUrl = alipayNotifyUrl; }

    public String getAlipayReturnUrl() { return alipayReturnUrl; }

    public void setAlipayReturnUrl(String alipayReturnUrl) { this.alipayReturnUrl = alipayReturnUrl; }

    public String getAlipayGateway() { return alipayGateway; }

    public void setAlipayGateway(String alipayGateway) { this.alipayGateway = alipayGateway; }

    public double getPromoterRate() {
        return promoterRate;
    }

    public void setPromoterRate(double promoterRate) {
        this.promoterRate = promoterRate;
    }

    public double getSignupReward() {
        return signupReward;
    }

    public void setSignupReward(double signupReward) {
        this.signupReward = signupReward;
    }

    public double getDistributionRate1() {
        return distributionRate1;
    }

    public void setDistributionRate1(double distributionRate1) {
        this.distributionRate1 = distributionRate1;
    }

    public double getDistributionRate2() {
        return distributionRate2;
    }

    public void setDistributionRate2(double distributionRate2) {
        this.distributionRate2 = distributionRate2;
    }

    public double getMembershipMonthPrice() {
        return membershipMonthPrice;
    }

    public void setMembershipMonthPrice(double membershipMonthPrice) {
        this.membershipMonthPrice = membershipMonthPrice;
    }

    public double getMembershipYearPrice() {
        return membershipYearPrice;
    }

    public void setMembershipYearPrice(double membershipYearPrice) {
        this.membershipYearPrice = membershipYearPrice;
    }

    public int getMembershipMonthQuota() {
        return membershipMonthQuota;
    }

    public void setMembershipMonthQuota(int membershipMonthQuota) {
        this.membershipMonthQuota = membershipMonthQuota;
    }

    public int getMembershipYearQuota() {
        return membershipYearQuota;
    }

    public void setMembershipYearQuota(int membershipYearQuota) {
        this.membershipYearQuota = membershipYearQuota;
    }

    public double getWithdrawMinAmount() {
        return withdrawMinAmount;
    }

    public void setWithdrawMinAmount(double withdrawMinAmount) {
        this.withdrawMinAmount = withdrawMinAmount;
    }

    public String getUploadDir() {
        return uploadDir;
    }

    public void setUploadDir(String uploadDir) {
        this.uploadDir = uploadDir;
    }

    public String getUploadProvider() {
        return uploadProvider;
    }

    public void setUploadProvider(String uploadProvider) {
        this.uploadProvider = uploadProvider;
    }

    public String getOssEndpoint() {
        return ossEndpoint;
    }

    public void setOssEndpoint(String ossEndpoint) {
        this.ossEndpoint = ossEndpoint;
    }

    public String getOssBucket() {
        return ossBucket;
    }

    public void setOssBucket(String ossBucket) {
        this.ossBucket = ossBucket;
    }

    public String getOssAccessKeyId() {
        return ossAccessKeyId;
    }

    public void setOssAccessKeyId(String ossAccessKeyId) {
        this.ossAccessKeyId = ossAccessKeyId;
    }

    public String getOssAccessKeySecret() {
        return ossAccessKeySecret;
    }

    public void setOssAccessKeySecret(String ossAccessKeySecret) {
        this.ossAccessKeySecret = ossAccessKeySecret;
    }

    public String getOssPublicBase() {
        return ossPublicBase;
    }

    public void setOssPublicBase(String ossPublicBase) {
        this.ossPublicBase = ossPublicBase;
    }

    public String getAiProvider() {
        return aiProvider;
    }

    public void setAiProvider(String aiProvider) {
        this.aiProvider = aiProvider;
    }

    public double getWantPricePerCopy() {
        return wantPricePerCopy;
    }

    public void setWantPricePerCopy(double wantPricePerCopy) {
        this.wantPricePerCopy = wantPricePerCopy;
    }

    public double getWantBoostPrice() {
        return wantBoostPrice;
    }

    public void setWantBoostPrice(double wantBoostPrice) {
        this.wantBoostPrice = wantBoostPrice;
    }

    public int getWantBoostDays() {
        return wantBoostDays;
    }

    public void setWantBoostDays(int wantBoostDays) {
        this.wantBoostDays = wantBoostDays;
    }

    public String getWebBaseUrl() {
        return webBaseUrl;
    }

    public void setWebBaseUrl(String webBaseUrl) {
        this.webBaseUrl = webBaseUrl;
    }

    public double getBoostPrice() {
        return boostPrice;
    }

    public void setBoostPrice(double boostPrice) {
        this.boostPrice = boostPrice;
    }

    public int getBoostDays() {
        return boostDays;
    }

    public void setBoostDays(int boostDays) {
        this.boostDays = boostDays;
    }

    public String getVerifySecret() {
        return verifySecret;
    }

    public void setVerifySecret(String verifySecret) {
        this.verifySecret = verifySecret;
    }

    public int getVerifyWindowSeconds() {
        return verifyWindowSeconds;
    }

    public void setVerifyWindowSeconds(int verifyWindowSeconds) {
        this.verifyWindowSeconds = verifyWindowSeconds;
    }
}
