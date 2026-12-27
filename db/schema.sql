-- =============================================================================
-- 同窗书 · 校园教材循环平台  数据库设计
-- DBMS : MySQL 8.0+   引擎 : InnoDB   字符集 : utf8mb4
-- 说明 : 金额统一 DECIMAL(10,2)；状态统一 VARCHAR 枚举，便于状态机与可读性；
--        除流水表外统一带 deleted 逻辑删除位，配合 MyBatis-Plus。
-- 版本 : v1.0   （与 docs/02-数据库设计.md 一一对应）
-- =============================================================================

DROP DATABASE IF EXISTS textbook_loop;
CREATE DATABASE textbook_loop DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE textbook_loop;

-- -----------------------------------------------------------------------------
-- 1. 学校（单校起步，多校预留）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_school (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    name         VARCHAR(64)  NOT NULL COMMENT '学校名称',
    code         VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '教育部学校代码',
    city         VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '所在城市',
    district     VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '所在区县（多校距离排序展示用）',
    province     VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '所在省份',
    latitude     DECIMAL(10,7) NOT NULL DEFAULT 0 COMMENT '纬度（GCJ-02，与前端定位同一坐标系）',
    longitude    DECIMAL(10,7) NOT NULL DEFAULT 0 COMMENT '经度（GCJ-02）',
    batch        VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '招生批次：本科一批/本科二批/专科批',
    level        VARCHAR(16)  NOT NULL DEFAULT 'UNDERGRADUATE' COMMENT '办学层次 UNDERGRADUATE/JUNIOR',
    tags         VARCHAR(255) NOT NULL DEFAULT '' COMMENT '学校标签，逗号分隔 985/211/双一流',
    student_num  INT          NOT NULL DEFAULT 0 COMMENT '在校生规模（用于渗透率测算）',
    intro        LONGTEXT     NULL COMMENT '学校介绍（富文本 HTML，支持图片与链接）',
    president    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '校长',
    address      VARCHAR(255) NOT NULL DEFAULT '' COMMENT '详细地址',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_city (city),
    KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学校';

-- -----------------------------------------------------------------------------
-- 1.1 学校院系字典（教务端维护；SchoolCatalog 只作为首次种子，运行时一律读库）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_school_college (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    school_id  BIGINT      NOT NULL COMMENT '学校 ID',
    name       VARCHAR(64) NOT NULL COMMENT '二级学院名称',
    code       VARCHAR(32) NOT NULL DEFAULT '' COMMENT '二级学院编码',
    sort_no    INT         NOT NULL DEFAULT 0 COMMENT '排序号（越小越靠前）',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_school (school_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学校二级学院';

CREATE TABLE sys_school_major (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    school_id  BIGINT      NOT NULL COMMENT '学校 ID（冗余，便于按校一次取全）',
    college_id BIGINT      NOT NULL COMMENT '所属二级学院 ID',
    name       VARCHAR(64) NOT NULL COMMENT '专业名称',
    code       VARCHAR(32) NOT NULL DEFAULT '' COMMENT '教育部专业代码',
    sort_no    INT         NOT NULL DEFAULT 0 COMMENT '排序号',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_school (school_id, sort_no),
    KEY idx_college (college_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学校专业';

-- -----------------------------------------------------------------------------
-- 1.2 图书类别字典（v1.4：发布页分类下拉，平台端维护）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_category (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    name       VARCHAR(32) NOT NULL COMMENT '类别名称',
    sort       INT         NOT NULL DEFAULT 0 COMMENT '排序号（越小越靠前）',
    status     VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_sort (sort)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='图书类别';

-- -----------------------------------------------------------------------------
-- 1.3 年级字典（v1.4：school_id=0 为平台通用，>0 为某校教务维护）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_grade (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    school_id  BIGINT      NOT NULL DEFAULT 0 COMMENT '学校 ID，0=平台通用',
    name       VARCHAR(32) NOT NULL COMMENT '年级名称',
    code       VARCHAR(16) NOT NULL DEFAULT '' COMMENT '年级编码（教育部标准：01 大一 … 09 博士后）',
    sort       INT         NOT NULL DEFAULT 0 COMMENT '排序号（越小越靠前）',
    status     VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_school (school_id, sort)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='年级';

-- -----------------------------------------------------------------------------
-- 2. 用户（学生 / 团长 / 自提点店员 / 管理员 四角色共表）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_user (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    openid       VARCHAR(64)  NULL COMMENT '微信 openid（未绑定微信时为 NULL，唯一索引允许多个 NULL）',
    nickname     VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '昵称',
    avatar       VARCHAR(255) NOT NULL DEFAULT '' COMMENT '头像 URL',
    phone        VARCHAR(20)  NOT NULL DEFAULT '' COMMENT '手机号（加密存储可扩展）',
    real_name    VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '真实姓名',
    student_no   VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '学号',
    school_id    BIGINT       NOT NULL DEFAULT 0 COMMENT '学校 ID',
    college      VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '学院',
    major        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '专业',
    grade        VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '年级 如 2023',
    dorm         VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '宿舍楼/房间，用于距离排序',
    id_no        VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '身份证号（对外脱敏）',
    id_verified  TINYINT      NOT NULL DEFAULT 0 COMMENT '实名认证：0 否 1 是',
    face_verified TINYINT     NOT NULL DEFAULT 0 COMMENT '人脸核身：0 否 1 是',
    student_verified TINYINT  NOT NULL DEFAULT 0 COMMENT '学生认证：0 否 1 是',
    id_card_front VARCHAR(255) NOT NULL DEFAULT '' COMMENT '身份证人像面图片',
    id_card_back  VARCHAR(255) NOT NULL DEFAULT '' COMMENT '身份证国徽面图片',
    student_card_cover VARCHAR(255) NOT NULL DEFAULT '' COMMENT '学生证封面图片',
    student_card_info  VARCHAR(255) NOT NULL DEFAULT '' COMMENT '学生证信息页图片',
    merchant_id  BIGINT       NOT NULL DEFAULT 0 COMMENT '所属商户 ID，0 表示个人卖家',
    credit_score INT          NOT NULL DEFAULT 100 COMMENT '信用分，默认 100',
    role         VARCHAR(16)  NOT NULL DEFAULT 'STUDENT' COMMENT 'STUDENT/LEADER/MERCHANT/OPERATOR/ADMIN/ACADEMIC',
    academic_level VARCHAR(16) NOT NULL DEFAULT 'SCHOOL' COMMENT '教务级别：SCHOOL 校级 / COLLEGE 院级',
    academic_college_id BIGINT NOT NULL DEFAULT 0 COMMENT '院级教务所属二级学院 ID，0 表示校级',
    promo_code   VARCHAR(16)  NULL COMMENT '运营推广码（仅 OPERATOR 有，唯一，NULL 不占唯一位）',
    referral_code VARCHAR(16) NULL COMMENT '分销邀请码（人人可生成，唯一，NULL 不占唯一位）',
    pay_wechat_account VARCHAR(64) NOT NULL DEFAULT '' COMMENT '绑定的微信收款账号（线下收款信息，平台不代收货款）',
    pay_alipay_account VARCHAR(64) NOT NULL DEFAULT '' COMMENT '绑定的支付宝收款账号（线下收款信息，平台不代收货款）',
    pay_wechat_qr VARCHAR(255) NOT NULL DEFAULT '' COMMENT '微信收款码图片（卖家上传，买家可扫码/长按识别付款）',
    pay_alipay_qr VARCHAR(255) NOT NULL DEFAULT '' COMMENT '支付宝收款码图片（卖家上传）',
    verify_state VARCHAR(16)  NOT NULL DEFAULT 'UNVERIFIED' COMMENT 'UNVERIFIED/PENDING/VERIFIED/REJECTED',
    status       VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/FROZEN',
    risk_flag    TINYINT      NOT NULL DEFAULT 0 COMMENT '逃单嫌疑（私信风控标记）：0 否 1 是',
    risk_reason  VARCHAR(255) NOT NULL DEFAULT '' COMMENT '风控标记原因',
    risk_at      DATETIME     NULL COMMENT '风控标记时间',
    last_login   DATETIME     NULL COMMENT '最后登录时间',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_openid (openid),
    UNIQUE KEY uk_promo_code (promo_code),
    UNIQUE KEY uk_referral_code (referral_code),
    KEY idx_phone (phone),
    KEY idx_student (school_id, student_no),
    KEY idx_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

-- -----------------------------------------------------------------------------
-- 3. 认证凭据（密码 / 微信 / 短信 多通道，独立表便于扩展）
-- -----------------------------------------------------------------------------
CREATE TABLE user_auth (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    user_id      BIGINT       NOT NULL COMMENT '用户 ID',
    auth_type    VARCHAR(16)  NOT NULL COMMENT 'PASSWORD/WECHAT/SMS',
    identifier   VARCHAR(64)  NOT NULL COMMENT '登录名/手机号/openid',
    credential   VARCHAR(128) NOT NULL DEFAULT '' COMMENT 'BCrypt 密码密文或凭证',
    verified     TINYINT      NOT NULL DEFAULT 1 COMMENT '是否已验证',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_type_identifier (auth_type, identifier),
    KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户认证凭据';

-- -----------------------------------------------------------------------------
-- 4. 课程（本校课程库，教材映射的锚点）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_course (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    school_id    BIGINT       NOT NULL COMMENT '学校 ID',
    code         VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '课程代码',
    name         VARCHAR(64)  NOT NULL COMMENT '课程名',
    college      VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '开课学院',
    college_id   BIGINT       NOT NULL DEFAULT 0 COMMENT '开课学院 ID（sys_school_college.id，0=未关联）',
    major        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '适用专业（空=通用）',
    major_id     BIGINT       NOT NULL DEFAULT 0 COMMENT '适用专业 ID（sys_school_major.id，0=未关联/通用）',
    term         VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '学期 如 2026-2027-1',
    teacher      VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '授课教师',
    credit       DECIMAL(3,1) NOT NULL DEFAULT 0.0 COMMENT '学分',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_school_major (school_id, major),
    KEY idx_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程';

-- -----------------------------------------------------------------------------
-- 5. 教材主数据（ISBN 维度，一版一条）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_textbook (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    isbn13       VARCHAR(13)  NOT NULL DEFAULT '' COMMENT 'ISBN-13',
    isbn10       VARCHAR(10)  NOT NULL DEFAULT '' COMMENT 'ISBN-10',
    title        VARCHAR(128) NOT NULL COMMENT '书名',
    subtitle     VARCHAR(128) NOT NULL DEFAULT '' COMMENT '副标题',
    author       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '作者',
    publisher    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '出版社',
    edition      VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '版次 如 第七版',
    publish_year SMALLINT     NOT NULL DEFAULT 0 COMMENT '出版年',
    price        DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '定价',
    cover_url    VARCHAR(255) NOT NULL DEFAULT '' COMMENT '封面图',
    category     VARCHAR(32)  NOT NULL DEFAULT '公共课' COMMENT '公共课/专业基础/专业核心/通识',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_isbn13 (isbn13),
    KEY idx_title (title),
    KEY idx_publisher (publisher)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教材主数据';

-- -----------------------------------------------------------------------------
-- 6. 课程—教材映射（核心：解决"老师指定的到底是哪一本"）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_course_textbook (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    course_id    BIGINT       NOT NULL COMMENT '课程 ID',
    textbook_id  BIGINT       NOT NULL COMMENT '教材 ID',
    bind_type    VARCHAR(16)  NOT NULL DEFAULT 'REQUIRED' COMMENT 'REQUIRED指定/REFERENCE参考',
    teacher      VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '授课教师（版本校验第三重）',
    semester     VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '适用学期',
    source       VARCHAR(16)  NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL人工/OCR识别/学生补充',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_course_textbook (course_id, textbook_id),
    KEY idx_textbook (textbook_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程-教材映射';

-- -----------------------------------------------------------------------------
-- 6.1 课程适用年级（v1.5：一门课程可属于多个年级）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_course_grade (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    course_id  BIGINT   NOT NULL COMMENT '课程 ID',
    grade_id   BIGINT   NOT NULL COMMENT '年级 ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_course_grade (course_id, grade_id),
    KEY idx_grade (grade_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程适用年级';

-- -----------------------------------------------------------------------------
-- 7. 商品（二手书在售条目）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_listing (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    seller_id      BIGINT       NOT NULL COMMENT '卖家',
    merchant_id    BIGINT       NOT NULL DEFAULT 0 COMMENT '所属商户 ID，0 表示个人卖家',
    school_id      BIGINT       NOT NULL DEFAULT 0 COMMENT '所属学校 ID（由课程或卖家学校推导，多校隔离用）',
    textbook_id    BIGINT       NOT NULL COMMENT '教材 ID',
    course_id      BIGINT       NOT NULL DEFAULT 0 COMMENT '关联课程（用于同课匹配）',
    title          VARCHAR(160) NOT NULL COMMENT '展示标题（书名+版次）',
    price          DECIMAL(10,2) NOT NULL COMMENT '售价',
    original_price DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '原价（定价）',
    condition_level VARCHAR(16) NOT NULL DEFAULT 'LIKE_NEW' COMMENT 'NEW/ LIKE_NEW(9成新)/GOOD(8成新)/FAIR(有笔记)/POOR',
    description    VARCHAR(500) NOT NULL DEFAULT '' COMMENT '描述',
    cover_url      VARCHAR(255) NOT NULL DEFAULT '' COMMENT '封面（首图）',
    video_url      VARCHAR(255) NOT NULL DEFAULT '' COMMENT '展示视频（可选，30 秒内）',
    image_count    INT          NOT NULL DEFAULT 0 COMMENT '图片数',
    is_set         TINYINT      NOT NULL DEFAULT 0 COMMENT '是否套装：0 单册 / 1 成套（整套按一件商品交易，不拆卖）',
    volume_count   INT          NOT NULL DEFAULT 1 COMMENT '册数：单册固定 1，套装 2-50',
    pickup_place   VARCHAR(128) NOT NULL DEFAULT '' COMMENT '取书地点（上架时必填，下单默认见面地点）',
    pickup_time    DATETIME     NULL COMMENT '取书时间（上架时必填，下单默认见面时间）',
    dorm           VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '所在宿舍楼（历史字段，v1.8 起不再写入）',
    book_subtitle  VARCHAR(128) NOT NULL DEFAULT '' COMMENT '书籍副标题（选填，发布时手填）',
    book_edition   VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '版次（选填，发布时手填）',
    book_pub_date  VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '出版日期（选填，发布时手填）',
    book_isbn10    VARCHAR(10)  NOT NULL DEFAULT '' COMMENT 'ISBN-10（选填，发布时手填）',
    book_category  VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '分类（选填，发布时手填）',
    book_gist      VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '内容简介（选填，发布时手填）',
    status         VARCHAR(16)  NOT NULL DEFAULT 'ON_SALE' COMMENT 'ON_SALE/LOCKED/SOLD/OFFLINE/REJECTED',
    view_count     INT          NOT NULL DEFAULT 0,
    favorite_count INT          NOT NULL DEFAULT 0,
    reject_reason  VARCHAR(255) NOT NULL DEFAULT '',
    published_at   DATETIME     NULL COMMENT '上架时间（排序用）',
    boost_until    DATETIME     NULL COMMENT '加急置顶到期时间，检索排序优先',
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted        TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_seller (seller_id, status),
    KEY idx_textbook_status (textbook_id, status),
    KEY idx_course_status (course_id, status),
    KEY idx_status_time (status, published_at),
    KEY idx_merchant_status (merchant_id, status),
    KEY idx_school_status (school_id, status),
    KEY idx_boost (boost_until, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='二手书商品';

-- -----------------------------------------------------------------------------
-- 8. 商品图片（MD5 去重、防重复发布）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_listing_image (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    listing_id BIGINT       NOT NULL,
    url        VARCHAR(255) NOT NULL DEFAULT '',
    md5        VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '文件 MD5，用于重复检测',
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_listing (listing_id, sort_no),
    KEY idx_md5 (md5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品图片';

-- -----------------------------------------------------------------------------
-- 9. 收藏
-- -----------------------------------------------------------------------------
CREATE TABLE biz_favorite (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    user_id    BIGINT   NOT NULL,
    listing_id BIGINT   NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_listing (user_id, listing_id),
    KEY idx_listing (listing_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收藏';

-- -----------------------------------------------------------------------------
-- 10. 订单（担保交易核心表，订单号外部唯一）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_orders (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    order_no       VARCHAR(32)  NOT NULL COMMENT '订单号  TB+yyyyMMddHHmmss+6位随机',
    buyer_id       BIGINT       NOT NULL,
    seller_id      BIGINT       NOT NULL,
    listing_id     BIGINT       NOT NULL,
    textbook_id    BIGINT       NOT NULL DEFAULT 0,
    point_id       BIGINT       NOT NULL COMMENT '自提点',
    amount         DECIMAL(10,2) NOT NULL COMMENT '商品金额',
    commission     DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '平台服务费（卖方在确认订单时支付，按阶梯计费）',
    fee_status     VARCHAR(16)  NOT NULL DEFAULT 'UNPAID' COMMENT '服务费支付状态：UNPAID/PAID/REFUNDED/FREE（会员免单）',
    fee_paid_at    DATETIME     NULL COMMENT '服务费支付时间',
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING_PAY' COMMENT 'PENDING_PAY 待卖家确认(10分钟)/MEET_PENDING 地点时间待确认/WAIT_VERIFY 待核销/COMPLETED/REFUNDING/REFUND_AGREED/REFUNDED/ARBITRATING/CLOSED（旧值 FROZEN/VERIFIED/SETTLED 兼容读取）',
    confirm_deadline DATETIME   NULL COMMENT '卖家确认截止时间（下单后 10 分钟，超时自动取消）',
    meet_change_count INT       NOT NULL DEFAULT 0 COMMENT '卖家修改交易地点/时间次数（只允许 1 次）',
    close_type     VARCHAR(24)  NOT NULL DEFAULT '' COMMENT '关闭原因：TIMEOUT 超时/BUYER_CANCEL 买家取消/SELLER_CANCEL 卖家取消/PAID_CANCEL 付款后取消',
    verify_code    VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '6 位随机核销码，买家出示、卖家输入',
    verify_expire_at DATETIME   NULL COMMENT '核销码有效期（生成后 15 分钟，且不超过约定交易时间后 15 分钟）',
    meet_place     VARCHAR(128) NOT NULL DEFAULT '' COMMENT '交易地点（双方确认）',
    meet_time      DATETIME     NULL COMMENT '交易时间（双方确认）',
    sign_photo_url VARCHAR(255) NOT NULL DEFAULT '' COMMENT '线下交易签到照片（卖家上传）',
    sign_at        DATETIME     NULL COMMENT '卖家签到时间',
    buyer_sign_photo VARCHAR(255) NOT NULL DEFAULT '' COMMENT '买家签到照片',
    buyer_sign_at  DATETIME     NULL COMMENT '买家签到时间',
    sign_distance_m INT         NULL COMMENT '买家签到位置与约定地点的距离（米）',
    buyer_done_at  DATETIME     NULL COMMENT '买家确认交易完成时间',
    seller_done_at DATETIME     NULL COMMENT '卖家确认交易完成时间',
    auto_complete_at DATETIME   NULL COMMENT '核销后无人确认时的自动完成时间（默认 24 小时）',
    collect_started_at DATETIME NULL COMMENT '卖家发起货款收款的时间（WAIT_VERIFY）',
    collect_channel VARCHAR(16) NOT NULL DEFAULT '' COMMENT '卖家发起收款时选择的渠道 WECHAT/ALIPAY',
    collect_buyer_at DATETIME   NULL COMMENT '买家确认已付款的时间',
    collect_seller_at DATETIME  NULL COMMENT '卖家确认已收款的时间',
    merchant_id    BIGINT       NOT NULL DEFAULT 0 COMMENT '商户订单所属商户 ID，0 为个人',
    pay_channel    VARCHAR(16)  NOT NULL DEFAULT 'MOCK' COMMENT 'WECHAT/MOCK',
    trade_no       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '第三方支付流水号',
    remark         VARCHAR(255) NOT NULL DEFAULT '',
    refund_reason  VARCHAR(255) NOT NULL DEFAULT '',
    expire_at      DATETIME     NOT NULL COMMENT '卖家确认超时时间（下单后 10 分钟）',
    paid_at        DATETIME     NULL,
    verified_at    DATETIME     NULL,
    settled_at     DATETIME     NULL,
    completed_at   DATETIME     NULL COMMENT '交易完成时间（核销后）',
    closed_at      DATETIME     NULL,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted        TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    KEY idx_buyer (buyer_id, status),
    KEY idx_seller (seller_id, status),
    KEY idx_listing (listing_id),
    KEY idx_status_expire (status, expire_at),
    KEY idx_merchant_status (merchant_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单';

-- -----------------------------------------------------------------------------
-- 11. 幂等/请求去重（分布式环境防重复提交与重复回调）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_idempotent (
    request_id VARCHAR(64) NOT NULL COMMENT '客户端 requestId 或回调流水号',
    scene      VARCHAR(32) NOT NULL DEFAULT '' COMMENT 'CREATE_ORDER/PAY_CALLBACK/VERIFY',
    result     VARCHAR(255) NOT NULL DEFAULT '' COMMENT '首次处理结果摘要',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (request_id, scene)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='幂等表';

-- -----------------------------------------------------------------------------
-- 12. 自提点
-- -----------------------------------------------------------------------------
CREATE TABLE biz_pickup_point (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    school_id  BIGINT       NOT NULL,
    name       VARCHAR(64)  NOT NULL COMMENT '如 图书馆西门',
    address    VARCHAR(128) NOT NULL DEFAULT '',
    longitude  DECIMAL(10,6) NOT NULL DEFAULT 0 COMMENT '经度',
    latitude   DECIMAL(10,6) NOT NULL DEFAULT 0 COMMENT '纬度',
    open_time  VARCHAR(16)  NOT NULL DEFAULT '12:00' COMMENT '营业开始',
    close_time VARCHAR(16)  NOT NULL DEFAULT '21:00' COMMENT '营业结束',
    capacity   INT          NOT NULL DEFAULT 200 COMMENT '货位容量',
    manager_id BIGINT       NOT NULL DEFAULT 0 COMMENT '店员用户 ID',
    owner_id   BIGINT       NOT NULL DEFAULT 0 COMMENT '添加者用户 ID；0=学校/平台自提点',
    status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted    TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_school (school_id, status),
    KEY idx_owner (owner_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自提点';

-- -----------------------------------------------------------------------------
-- 13. 核销记录（线下交付唯一凭证的落库）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_pickup_verify (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    order_id    BIGINT      NOT NULL,
    order_no    VARCHAR(32) NOT NULL DEFAULT '',
    point_id    BIGINT      NOT NULL,
    operator_id BIGINT      NOT NULL COMMENT '核销店员',
    code        VARCHAR(64) NOT NULL DEFAULT '' COMMENT '核销码',
    method      VARCHAR(16) NOT NULL DEFAULT 'SCAN' COMMENT 'SCAN/MANUAL',
    client_ip   VARCHAR(45) NOT NULL DEFAULT '',
    verified_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order (order_id),
    KEY idx_point_time (point_id, verified_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='核销记录';

-- -----------------------------------------------------------------------------
-- 14. 结算流水（T+1 打款，平台不碰资金池）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_settlement (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    order_id   BIGINT       NOT NULL,
    order_no   VARCHAR(32)  NOT NULL DEFAULT '',
    seller_id  BIGINT       NOT NULL,
    amount     DECIMAL(10,2) NOT NULL COMMENT '结算给卖家金额（服务费由卖家在确认订单时单独支付，不再从这里扣）',
    commission DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '平台服务费',
    status     VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/DONE/FAILED',
    batch_no   VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '结算批次',
    settle_at  DATETIME     NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order (order_id),
    KEY idx_seller_status (seller_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='结算流水';

-- -----------------------------------------------------------------------------
-- 支付流水（订单服务费由卖方支付；真实通道开关见 app.pay-provider）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_payment (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    pay_no      VARCHAR(40)  NOT NULL COMMENT '支付单号 PAY+yyyyMMddHHmmss+6位随机',
    order_id    BIGINT       NOT NULL DEFAULT 0,
    order_no    VARCHAR(32)  NOT NULL DEFAULT '',
    user_id     BIGINT       NOT NULL COMMENT '付款人：服务费为卖家，退款为原路退回',
    scene       VARCHAR(16)  NOT NULL DEFAULT 'ORDER_FEE' COMMENT 'ORDER_FEE 订单服务费 / REFUND 退款',
    channel     VARCHAR(16)  NOT NULL DEFAULT 'MOCK' COMMENT 'WECHAT/ALIPAY/MOCK',
    amount      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status      VARCHAR(16)  NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/PAID/FAILED/REFUNDED',
    trade_no    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '第三方支付流水号',
    pay_url     VARCHAR(1200) NOT NULL DEFAULT '' COMMENT '支付链接或二维码内容（预下单返回；支付宝手机网站支付链接约 1KB）',
    paid_at     DATETIME     NULL,
    refunded_at DATETIME     NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted     TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pay_no (pay_no),
    KEY idx_order_scene (order_no, scene),
    KEY idx_user_status (user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付流水';

-- -----------------------------------------------------------------------------
-- 15. 评价（买卖双向）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_review (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    order_id    BIGINT       NOT NULL,
    reviewer_id BIGINT       NOT NULL,
    target_id   BIGINT       NOT NULL COMMENT '被评价人',
    reviewer_role VARCHAR(8) NOT NULL DEFAULT 'BUYER' COMMENT 'BUYER/SELLER',
    rating      TINYINT      NOT NULL DEFAULT 5 COMMENT '1-5 星',
    content     VARCHAR(500) NOT NULL DEFAULT '',
    images      VARCHAR(500) NOT NULL DEFAULT '' COMMENT '逗号分隔',
    anonymous   TINYINT      NOT NULL DEFAULT 0,
    status      VARCHAR(16)  NOT NULL DEFAULT 'VISIBLE' COMMENT 'VISIBLE/HIDDEN',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_role (order_id, reviewer_role),
    KEY idx_target (target_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评价';

-- -----------------------------------------------------------------------------
-- 16. 信用分流水（每次变动可追溯）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_credit_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    change_val  INT          NOT NULL COMMENT '变动值，可为负',
    score_after INT          NOT NULL COMMENT '变动后分数',
    reason      VARCHAR(64)  NOT NULL DEFAULT '' COMMENT 'DEAL_DONE/REVIEW_GOOD/TIMEOUT/FAKE_BOOK/DISPUTE_LOST',
    ref_type    VARCHAR(16)  NOT NULL DEFAULT '',
    ref_id      BIGINT       NOT NULL DEFAULT 0,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_time (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='信用分流水';

-- -----------------------------------------------------------------------------
-- 17. 纠纷工单
-- -----------------------------------------------------------------------------
CREATE TABLE biz_ticket (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    order_id     BIGINT       NOT NULL DEFAULT 0,
    order_no     VARCHAR(32)  NOT NULL DEFAULT '',
    initiator_id BIGINT       NOT NULL COMMENT '发起人',
    against_id   BIGINT       NOT NULL DEFAULT 0 COMMENT '被投诉人',
    type         VARCHAR(16)  NOT NULL DEFAULT 'REFUND' COMMENT 'REFUND/FAKE_BOOK/CONDITION/OTHER',
    title        VARCHAR(128) NOT NULL DEFAULT '',
    description  VARCHAR(1000) NOT NULL DEFAULT '',
    images       VARCHAR(500) NOT NULL DEFAULT '',
    status       VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PROCESSING/RESOLVED/REJECTED',
    result       VARCHAR(500) NOT NULL DEFAULT '',
    handler_id   BIGINT       NOT NULL DEFAULT 0,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_at    DATETIME     NULL,
    PRIMARY KEY (id),
    KEY idx_order (order_id),
    KEY idx_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='纠纷工单';

-- -----------------------------------------------------------------------------
-- 18. 工单往来消息
-- -----------------------------------------------------------------------------
CREATE TABLE biz_ticket_message (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    ticket_id  BIGINT        NOT NULL,
    sender_id  BIGINT        NOT NULL,
    sender_role VARCHAR(16)  NOT NULL DEFAULT 'USER' COMMENT 'USER/ADMIN',
    content    VARCHAR(1000) NOT NULL DEFAULT '',
    images     VARCHAR(500)  NOT NULL DEFAULT '',
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_ticket (ticket_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单消息';

-- -----------------------------------------------------------------------------
-- 19. 班级接龙（C2B 反向聚合，本项目特色模块）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_group_buy (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    course_id    BIGINT       NOT NULL DEFAULT 0,
    textbook_id  BIGINT       NOT NULL DEFAULT 0,
    leader_id    BIGINT       NOT NULL COMMENT '团长（班委）',
    title        VARCHAR(128) NOT NULL COMMENT '如 高数A 第七版 教材接龙',
    target_count INT          NOT NULL DEFAULT 40 COMMENT '目标册数',
    unit_price   DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '预期单价',
    invite_code  VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '邀请码/短码',
    current_count INT         NOT NULL DEFAULT 0 COMMENT '已登记数量',
    deadline     DATETIME     NOT NULL COMMENT '截止时间',
    status       VARCHAR(16)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED/DONE/CANCELED',
    commission_rate DECIMAL(4,2) NOT NULL DEFAULT 0.10 COMMENT '团长佣金比例',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invite (invite_code),
    KEY idx_leader (leader_id, status),
    KEY idx_status (status, deadline)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='班级接龙（团购）';

CREATE TABLE biz_group_buy_item (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    group_buy_id BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL,
    quantity     INT         NOT NULL DEFAULT 1 COMMENT '需求册数',
    contact      VARCHAR(32) NOT NULL DEFAULT '' COMMENT '联系方式',
    status       VARCHAR(16) NOT NULL DEFAULT 'JOINED' COMMENT 'JOINED/MATCHED/CANCELED',
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_group_user (group_buy_id, user_id),
    KEY idx_group (group_buy_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='接龙登记';

-- -----------------------------------------------------------------------------
-- 20. 站内消息 / 订阅消息模板
-- -----------------------------------------------------------------------------
CREATE TABLE msg_notice (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    type       VARCHAR(16)  NOT NULL DEFAULT 'SYSTEM' COMMENT 'SYSTEM/ORDER/CREDIT/TICKET',
    title      VARCHAR(128) NOT NULL DEFAULT '',
    content    VARCHAR(500) NOT NULL DEFAULT '',
    ref_type   VARCHAR(16)  NOT NULL DEFAULT '',
    ref_id     BIGINT       NOT NULL DEFAULT 0,
    read_flag  TINYINT      NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_read (user_id, read_flag, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内消息';

-- -----------------------------------------------------------------------------
-- 21. 埋点事件（漏斗分析的数据源）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_track_event (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL DEFAULT 0,
    session_id VARCHAR(64) NOT NULL DEFAULT '' COMMENT '一次访问会话',
    event      VARCHAR(32) NOT NULL COMMENT 'VIEW_LISTING/DETAIL/PUBLISH/CREATE_ORDER/PAY/VERIFY',
    ref_type   VARCHAR(16) NOT NULL DEFAULT '',
    ref_id     BIGINT      NOT NULL DEFAULT 0,
    page       VARCHAR(64) NOT NULL DEFAULT '',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_event_time (event, created_at),
    KEY idx_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点事件';

-- -----------------------------------------------------------------------------
-- 22. 每日统计（定时任务产出，看板直接读）
-- -----------------------------------------------------------------------------
CREATE TABLE stat_daily (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    stat_date     DATE         NOT NULL,
    school_id     BIGINT       NOT NULL DEFAULT 0,
    gmv           DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '成交额',
    order_count   INT          NOT NULL DEFAULT 0 COMMENT '订单数',
    verify_count  INT          NOT NULL DEFAULT 0 COMMENT '核销数',
    listing_count INT          NOT NULL DEFAULT 0 COMMENT '新上架数',
    new_user_count INT         NOT NULL DEFAULT 0,
    refund_count  INT          NOT NULL DEFAULT 0,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_date_school (stat_date, school_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每日统计';

-- -----------------------------------------------------------------------------
-- 23. 后台操作日志
-- -----------------------------------------------------------------------------
CREATE TABLE sys_admin_log (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    admin_id   BIGINT       NOT NULL,
    action     VARCHAR(64)  NOT NULL COMMENT 'LISTING_REJECT/USER_FREEZE/TICKET_RESOLVE',
    target     VARCHAR(64)  NOT NULL DEFAULT '',
    detail     VARCHAR(500) NOT NULL DEFAULT '',
    ip         VARCHAR(45)  NOT NULL DEFAULT '',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_admin_time (admin_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='后台操作日志';

-- -----------------------------------------------------------------------------
-- 24. 短信验证码（登录 / 交易二次验证；生产接入阿里云 SMS，开发走 mock）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_sms_code (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    phone      VARCHAR(20) NOT NULL,
    code       VARCHAR(8)  NOT NULL,
    purpose    VARCHAR(16) NOT NULL DEFAULT 'LOGIN' COMMENT 'LOGIN/TRADE',
    expire_at  DATETIME    NOT NULL,
    used       TINYINT     NOT NULL DEFAULT 0,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_phone_purpose (phone, purpose, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='短信验证码';

-- -----------------------------------------------------------------------------
-- 25. 认证审核记录（实名 / 学生 / 人脸，便于追溯三方调用结果）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_verify_record (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    verify_type VARCHAR(16)  NOT NULL COMMENT 'ID_CARD/STUDENT/FACE',
    status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PASS/REJECT',
    provider    VARCHAR(32)  NOT NULL DEFAULT 'MOCK' COMMENT 'ALIYUN/MOCK',
    payload     VARCHAR(500) NOT NULL DEFAULT '' COMMENT '请求摘要（脱敏）',
    result      VARCHAR(500) NOT NULL DEFAULT '' COMMENT '三方返回摘要',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_type (user_id, verify_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='认证审核记录';

-- -----------------------------------------------------------------------------
-- 26. 商户（可供书籍量大的商家入驻，批量上下架）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_merchant (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL COMMENT '商户主账号',
    shop_name   VARCHAR(64)  NOT NULL,
    license_url VARCHAR(255) NOT NULL DEFAULT '' COMMENT '营业执照/校园代理授权',
    contact     VARCHAR(64)  NOT NULL DEFAULT '',
    status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/FROZEN',
    reject_reason VARCHAR(255) NOT NULL DEFAULT '',
    approved_by BIGINT       NOT NULL DEFAULT 0,
    approved_at DATETIME     NULL,
    listing_count INT        NOT NULL DEFAULT 0 COMMENT '在架数量（冗余，批量操作后刷新）',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted     TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_user (user_id),
    KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户';

-- -----------------------------------------------------------------------------
-- 27. 商品图片（扫码录入后按规范上传：封面/封底/出版日期页/随机四页正文）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_listing_photo (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    listing_id BIGINT       NOT NULL,
    photo_type VARCHAR(16)  NOT NULL COMMENT 'COVER/BACK/PUBDATE/PAGE',
    page_no    INT          NOT NULL DEFAULT 0 COMMENT '正文页码（PAGE 类型）',
    url        VARCHAR(255) NOT NULL,
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_listing (listing_id, photo_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品图片';

-- -----------------------------------------------------------------------------
-- 28. 交易/退货的时间地点确认（任一方发起，另一方确认）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_meet (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    order_id     BIGINT       NOT NULL,
    meet_type    VARCHAR(16)  NOT NULL DEFAULT 'TRADE' COMMENT 'TRADE/RETURN',
    proposer_id  BIGINT       NOT NULL,
    place        VARCHAR(128) NOT NULL,
    meet_time    DATETIME     NOT NULL,
    remark       VARCHAR(255) NOT NULL DEFAULT '',
    status       VARCHAR(16)  NOT NULL DEFAULT 'PROPOSED' COMMENT 'PROPOSED/CONFIRMED/CANCELED',
    confirmed_at DATETIME     NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order (order_id, meet_type, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交易时间地点确认';

-- -----------------------------------------------------------------------------
-- 29. 退款退货单（协商 → 平台介入）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_refund (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    order_id         BIGINT        NOT NULL,
    applicant_id     BIGINT        NOT NULL COMMENT '申请方（通常买家）',
    refund_type      VARCHAR(16)   NOT NULL DEFAULT 'RETURN' COMMENT 'RETURN 退货退款 / REFUND_ONLY 仅退款',
    reason           VARCHAR(255)  NOT NULL,
    evidence_url     VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '凭证照片',
    amount           DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status           VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/AGREED/REJECTED/ARBITRATING/ARBITRATED',
    platform_verdict VARCHAR(16)   NOT NULL DEFAULT '' COMMENT 'PLATFORM_OK（货物无问题）/SELLER_FAULT',
    platform_remark  VARCHAR(255)  NOT NULL DEFAULT '',
    reject_reason    VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '卖家拒绝退款时填写的原因（买家可见）',
    decided_by       BIGINT        NOT NULL DEFAULT 0,
    decided_at       DATETIME      NULL,
    refunded_at      DATETIME      NULL,
    created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order (order_id),
    KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退款退货单';

-- -----------------------------------------------------------------------------
-- 30. 爽约上报（未按约定出现且未沟通，每次扣 5 信誉分）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_no_show (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    order_id    BIGINT       NOT NULL,
    reporter_id BIGINT       NOT NULL,
    target_id   BIGINT       NOT NULL,
    photo_url   VARCHAR(255) NOT NULL DEFAULT '',
    description VARCHAR(255) NOT NULL DEFAULT '',
    credit_delta INT         NOT NULL DEFAULT -5,
    status      VARCHAR(16)  NOT NULL DEFAULT 'VALID' COMMENT 'VALID/REVOKED',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='爽约上报';

-- -----------------------------------------------------------------------------
-- 31. 会话（买卖双方围绕商品私信；下单后锁定订单聊天）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_conversation (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    listing_id    BIGINT       NOT NULL,
    buyer_id      BIGINT       NOT NULL,
    seller_id     BIGINT       NOT NULL,
    order_id      BIGINT       NOT NULL DEFAULT 0,
    last_message  VARCHAR(255) NOT NULL DEFAULT '',
    last_at       DATETIME     NULL,
    buyer_unread  INT          NOT NULL DEFAULT 0,
    seller_unread INT          NOT NULL DEFAULT 0,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_listing_buyer (listing_id, buyer_id),
    KEY idx_buyer (buyer_id, last_at),
    KEY idx_seller (seller_id, last_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会话';

-- -----------------------------------------------------------------------------
-- 32. 消息（文本 / 时间地点确认卡片 / 退款卡片 / 签到卡片）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_message (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT       NOT NULL,
    sender_id       BIGINT       NOT NULL,
    msg_type        VARCHAR(16)  NOT NULL DEFAULT 'TEXT' COMMENT 'TEXT/MEET_CARD/REFUND_CARD/SIGN_CARD',
    content         VARCHAR(1000) NOT NULL DEFAULT '',
    ref_id          BIGINT       NOT NULL DEFAULT 0 COMMENT '关联的 meet/refund 主键',
    risk_level      VARCHAR(16)  NOT NULL DEFAULT 'LOW' COMMENT '私信风控等级 LOW/MID/HIGH',
    risk_type       VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '风险类型 PHONE/WECHAT/QQ/DOUYIN/CONTACT',
    read_flag       TINYINT      NOT NULL DEFAULT 0,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_conv (conversation_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息';

-- -----------------------------------------------------------------------------
-- 34. 进阶码（平台下发给商户/运营的升级凭证，一码一用）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_upgrade_code (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(16)  NOT NULL COMMENT '8 位进阶码',
    target_role VARCHAR(16)  NOT NULL COMMENT 'MERCHANT 商户 / OPERATOR 运营',
    status      VARCHAR(16)  NOT NULL DEFAULT 'UNUSED' COMMENT 'UNUSED/USED/REVOKED',
    batch_no    VARCHAR(32)  NOT NULL DEFAULT '',
    issued_by   BIGINT       NOT NULL DEFAULT 0 COMMENT '生成人（管理员）',
    used_by     BIGINT       NOT NULL DEFAULT 0,
    used_at     DATETIME     NULL,
    expire_at   DATETIME     NULL,
    remark      VARCHAR(255) NOT NULL DEFAULT '',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_code (code),
    KEY idx_role_status (target_role, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户/运营进阶码';

-- -----------------------------------------------------------------------------
-- 35. 推广关系（运营推广码绑定下线，一个用户只归属一个运营）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_promotion (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    promoter_id BIGINT       NOT NULL COMMENT '运营用户 ID',
    invitee_id  BIGINT       NOT NULL COMMENT '被推广用户 ID',
    promo_code  VARCHAR(16)  NOT NULL,
    source      VARCHAR(16)  NOT NULL DEFAULT 'CODE' COMMENT 'CODE/LINK/QR',
    review_status VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '下线审核状态 PENDING/APPROVED/REJECTED',
    review_remark VARCHAR(255) NOT NULL DEFAULT '' COMMENT '下线审核备注',
    reviewed_at  DATETIME     NULL COMMENT '下线审核时间',
    bound_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitee (invitee_id),
    KEY idx_promoter (promoter_id, bound_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='推广绑定关系';

-- -----------------------------------------------------------------------------
-- 36. 提成明细（下线订单核销完成后按比例计提，平台端可结算）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_commission (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    promoter_id  BIGINT        NOT NULL,
    order_id     BIGINT        NOT NULL,
    order_no     VARCHAR(32)   NOT NULL,
    order_amount DECIMAL(10,2) NOT NULL,
    rate         DECIMAL(6,4)  NOT NULL,
    amount       DECIMAL(10,2) NOT NULL,
    status       VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待结算/SETTLED 已结算/CANCELLED 已退款取消',
    settle_at    DATETIME      NULL,
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order (order_id),
    KEY idx_promoter (promoter_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='推广提成明细';

-- -----------------------------------------------------------------------------
-- 37. 运营拉新奖励（凭推广链接完成登录/注册的用户，按人头给运营计一次奖励）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_promotion_reward (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    promoter_id BIGINT        NOT NULL COMMENT '归属运营',
    invitee_id  BIGINT        NOT NULL COMMENT '被拉来的用户',
    reward_type VARCHAR(16)   NOT NULL DEFAULT 'SIGNUP' COMMENT 'SIGNUP 注册奖励',
    amount      DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '奖励金额（元/人）',
    status      VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待结算/SETTLED 已结算/CANCELLED 已取消',
    settle_at   DATETIME      NULL,
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitee_type (invitee_id, reward_type),
    KEY idx_promoter_status (promoter_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='运营拉新奖励';

-- -----------------------------------------------------------------------------
-- 38. 线下认证与核实（运营线下核验身份证/学生证/商户资质）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_offline_verify (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    user_id        BIGINT        NOT NULL,
    verify_type    VARCHAR(16)   NOT NULL DEFAULT 'STUDENT' COMMENT 'ID_CARD/STUDENT/MERCHANT',
    material_url   VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '材料照片，逗号分隔',
    applicant_note VARCHAR(255)  NOT NULL DEFAULT '',
    status         VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PASSED/REJECTED',
    operator_id    BIGINT        NOT NULL DEFAULT 0,
    remark         VARCHAR(255)  NOT NULL DEFAULT '',
    verified_at    DATETIME      NULL,
    created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user (user_id),
    KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='线下认证与核实';

-- -----------------------------------------------------------------------------
-- 用户附加身份：一个人一个账号，团长 / 商户 / 运营都是同一账号上叠加的身份。
-- 主身份仍存 sys_user.role（登录时选择的那重），本表只记"额外获得"的身份，
-- 例如商户用进阶码升级运营后：sys_user.role = 'MERCHANT'，本表 + ('OPERATOR')。
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS sys_user_role;
CREATE TABLE sys_user_role (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    user_id        BIGINT        NOT NULL,
    role           VARCHAR(16)   NOT NULL COMMENT 'OPERATOR/MERCHANT/LEADER',
    source         VARCHAR(32)   NOT NULL DEFAULT 'UPGRADE' COMMENT 'UPGRADE/ADMIN/SEED',
    granted_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role),
    KEY idx_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户附加身份';

-- -----------------------------------------------------------------------------
-- 39. 商户会员（包月/包年；PRO 有效期内 100 本免平台服务费）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_merchant_membership (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    merchant_id  BIGINT        NOT NULL,
    user_id      BIGINT        NOT NULL COMMENT '购买人',
    level        VARCHAR(16)   NOT NULL DEFAULT 'PRO' COMMENT 'PRO 专业版',
    months       INT           NOT NULL DEFAULT 12,
    amount       DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    free_quota   INT           NOT NULL DEFAULT 100 COMMENT '本期内免服务费本数',
    used_quota   INT           NOT NULL DEFAULT 0,
    start_at     DATETIME      NOT NULL,
    expire_at    DATETIME      NOT NULL,
    status       VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/EXPIRED',
    pay_no       VARCHAR(40)   NOT NULL DEFAULT '',
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_merchant_status (merchant_id, status),
    KEY idx_expire (expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户会员';

-- -----------------------------------------------------------------------------
-- 40. 分销关系（A 邀请 B；B 成交时 A 拿一级 1%，A 的邀请人拿二级 0.5%）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_referral (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    inviter_id  BIGINT      NOT NULL COMMENT '直接邀请人',
    invitee_id  BIGINT      NOT NULL COMMENT '被邀请人',
    code        VARCHAR(16) NOT NULL DEFAULT '',
    bound_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitee (invitee_id),
    KEY idx_inviter (inviter_id, bound_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分销邀请关系';

-- -----------------------------------------------------------------------------
-- 41. 分销提成（一单一条，两级各自记账）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_distribution_commission (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    order_id     BIGINT        NOT NULL,
    order_no     VARCHAR(32)   NOT NULL DEFAULT '',
    order_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    level1_id    BIGINT        NOT NULL DEFAULT 0,
    level1_rate  DECIMAL(6,4)  NOT NULL DEFAULT 0.0100,
    level1_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    level2_id    BIGINT        NOT NULL DEFAULT 0,
    level2_rate  DECIMAL(6,4)  NOT NULL DEFAULT 0.0050,
    level2_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status       VARCHAR(16)   NOT NULL DEFAULT 'SETTLED' COMMENT 'SETTLED/CANCELLED',
    settle_at    DATETIME      NULL,
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order (order_id),
    KEY idx_level1 (level1_id, status),
    KEY idx_level2 (level2_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分销提成';

-- -----------------------------------------------------------------------------
-- 42. 用户钱包（分销提成/运营收益入账，提现时冻结）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_wallet (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    user_id    BIGINT        NOT NULL,
    balance    DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    frozen     DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户钱包';

-- -----------------------------------------------------------------------------
-- 43. 钱包流水（每一笔入账/冻结/解冻/打款都可追溯）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_wallet_flow (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    user_id       BIGINT        NOT NULL,
    type          VARCHAR(24)   NOT NULL COMMENT 'DISTRIBUTION/COMMISSION/REWARD/WITHDRAW_APPLY/WITHDRAW_PAID/WITHDRAW_REFUND',
    amount        DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '正数入账 负数出账',
    balance_after DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    ref_type      VARCHAR(16)   NOT NULL DEFAULT '',
    ref_id        BIGINT        NOT NULL DEFAULT 0,
    remark        VARCHAR(128)  NOT NULL DEFAULT '',
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_time (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='钱包流水';

-- -----------------------------------------------------------------------------
-- 44. 提现申请（线下打款，系统只保证状态与流水可对账）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_withdraw (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    withdraw_no  VARCHAR(40)   NOT NULL COMMENT 'WD+yyyyMMddHHmmss+6位随机',
    user_id      BIGINT        NOT NULL,
    amount       DECIMAL(10,2) NOT NULL,
    account_type VARCHAR(16)   NOT NULL DEFAULT 'ALIPAY' COMMENT 'ALIPAY/WECHAT/BANK',
    account_name VARCHAR(64)   NOT NULL DEFAULT '',
    account_no   VARCHAR(64)   NOT NULL DEFAULT '',
    status       VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/REJECTED',
    remark       VARCHAR(255)  NOT NULL DEFAULT '',
    applied_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    paid_at      DATETIME      NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_withdraw_no (withdraw_no),
    KEY idx_user_status (user_id, status),
    KEY idx_status_time (status, applied_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提现申请';

-- -----------------------------------------------------------------------------
-- 45. 收书需求（商户/运营发布，学生按需求提交卖书申请）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_recycle_demand (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    publisher_id    BIGINT        NOT NULL COMMENT '发布人',
    merchant_id     BIGINT        NOT NULL DEFAULT 0,
    school_id       BIGINT        NOT NULL DEFAULT 0,
    textbook_id     BIGINT        NOT NULL DEFAULT 0,
    title           VARCHAR(128)  NOT NULL,
    condition_level VARCHAR(16)   NOT NULL DEFAULT 'GOOD' COMMENT '可接受的最低品相',
    price           DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    quota           INT           NOT NULL DEFAULT 10 COMMENT '计划收书数量',
    taken           INT           NOT NULL DEFAULT 0,
    status          VARCHAR(16)   NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
    remark          VARCHAR(255)  NOT NULL DEFAULT '',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_school_status (school_id, status),
    KEY idx_publisher (publisher_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收书需求';

-- -----------------------------------------------------------------------------
-- 46. 收书申请（学生提交，商户接单/完成，线下交付）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_recycle_order (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    demand_id   BIGINT        NOT NULL,
    seller_id   BIGINT        NOT NULL,
    merchant_id BIGINT        NOT NULL DEFAULT 0,
    title       VARCHAR(128)  NOT NULL DEFAULT '',
    price       DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status      VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/COMPLETED/CANCELLED',
    meet_place  VARCHAR(128)  NOT NULL DEFAULT '',
    remark      VARCHAR(255)  NOT NULL DEFAULT '',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at DATETIME     NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_demand_seller (demand_id, seller_id),
    KEY idx_seller (seller_id, status),
    KEY idx_merchant (merchant_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收书申请';

-- -----------------------------------------------------------------------------
-- 47. 推广手记（运营发布，平台审核后公开展示）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_promo_note (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    operator_id   BIGINT        NOT NULL,
    title         VARCHAR(128)  NOT NULL,
    content       VARCHAR(2000) NOT NULL DEFAULT '',
    cover_url     VARCHAR(255)  NOT NULL DEFAULT '',
    status        VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    reject_reason VARCHAR(255)  NOT NULL DEFAULT '',
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_operator (operator_id, status),
    KEY idx_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='推广手记';

-- -----------------------------------------------------------------------------
-- 48. 求购需求（买家按 2 元/本付费发布，卖家应征）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_want_demand (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    buyer_id    BIGINT        NOT NULL,
    school_id   BIGINT        NOT NULL DEFAULT 0 COMMENT '所属学校',
    textbook_id BIGINT        NOT NULL DEFAULT 0 COMMENT '关联教材，0 表示手填',
    isbn        VARCHAR(20)   NOT NULL DEFAULT '' COMMENT '求购 ISBN，用于在售书精准匹配',
    title       VARCHAR(128)  NOT NULL COMMENT '求购书名',
    price_min   DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    price_max   DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    quantity    INT           NOT NULL DEFAULT 1 COMMENT '求购册数（服务费按册计）',
    condition_level VARCHAR(16) NOT NULL DEFAULT 'GOOD' COMMENT '期望成色',
    video_url   VARCHAR(255)  NOT NULL DEFAULT '' COMMENT '求购展示视频',
    boost_until DATETIME      NULL COMMENT '加急置顶到期时间（加急发布支付成功后写入）',
    status      VARCHAR(16)   NOT NULL DEFAULT 'OPEN' COMMENT 'PENDING_PAY 待支付加急费 / OPEN/MATCHED/CLOSED',
    note        VARCHAR(300)  NOT NULL DEFAULT '',
    expire_at   DATETIME      NULL COMMENT '截止时间，到期自动关闭',
    remind_at   DATETIME      NULL COMMENT '到期提醒时间，为空表示到期前 24 小时',
    reminded    TINYINT       NOT NULL DEFAULT 0 COMMENT '是否已发送到期提醒',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted     TINYINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_school_status (school_id, status),
    KEY idx_buyer (buyer_id, status),
    KEY idx_isbn (isbn),
    KEY idx_expire (status, expire_at),
    KEY idx_want_boost (status, boost_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='求购需求';

-- -----------------------------------------------------------------------------
-- 49. 求购应征（一个卖家对一条需求只能应征一次）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_want_reply (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    demand_id  BIGINT        NOT NULL,
    seller_id  BIGINT        NOT NULL,
    price      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    message    VARCHAR(200)  NOT NULL DEFAULT '',
    status     VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/REJECTED',
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_demand_seller (demand_id, seller_id),
    KEY idx_demand (demand_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='求购应征';

-- -----------------------------------------------------------------------------
-- 50. 加急销售（卖家付费置顶，biz_listing.boost_until 同步刷新）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_listing_boost (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    listing_id BIGINT        NOT NULL,
    seller_id  BIGINT        NOT NULL,
    days       INT           NOT NULL DEFAULT 3,
    amount     DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    pay_no     VARCHAR(40)   NOT NULL DEFAULT '',
    status     VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/EXPIRED/REFUNDED',
    start_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expire_at  DATETIME      NOT NULL,
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_listing (listing_id, status),
    KEY idx_seller (seller_id, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品加急';

-- -----------------------------------------------------------------------------
-- 51. 内容审核记录（AI 规则审查 / 人工复核共用）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_content_audit (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    biz_type   VARCHAR(16)  NOT NULL COMMENT 'LISTING/REVIEW/PROMO_NOTE',
    biz_id     BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL DEFAULT 0,
    content    VARCHAR(500) NOT NULL DEFAULT '',
    risk_level VARCHAR(16)  NOT NULL DEFAULT 'LOW' COMMENT 'LOW/MID/HIGH',
    reason     VARCHAR(200) NOT NULL DEFAULT '',
    status     VARCHAR(16)  NOT NULL DEFAULT 'PASS' COMMENT 'PASS/REVIEW/REJECT',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_status_time (status, created_at),
    KEY idx_biz (biz_type, biz_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内容审核';

-- -----------------------------------------------------------------------------
-- 52. 用户封禁记录（sys_user.status=FROZEN 的审计留痕）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_user_ban (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    operator_id BIGINT       NOT NULL,
    reason      VARCHAR(200) NOT NULL DEFAULT '',
    days        INT          NOT NULL DEFAULT 0 COMMENT '0 表示永久',
    start_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    end_at      DATETIME     NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/RELEASED',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user (user_id, status),
    KEY idx_operator (operator_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户封禁';

-- -----------------------------------------------------------------------------
-- 53. 求购图片（发布需求时选填，最多 6 张，用于说明品相诉求/参考书影）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_want_image (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    demand_id  BIGINT       NOT NULL,
    url        VARCHAR(255) NOT NULL DEFAULT '',
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_demand (demand_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='求购图片';

-- -----------------------------------------------------------------------------
-- 54. 教务申请（v1.5：用户申请校级/院级教务，平台管理员审核）
-- -----------------------------------------------------------------------------
CREATE TABLE sys_academic_apply (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL COMMENT '申请人 ID',
    school_id     BIGINT       NOT NULL COMMENT '申请学校 ID',
    college_id    BIGINT       NOT NULL DEFAULT 0 COMMENT '申请二级学院 ID；校级教务为 0',
    level         VARCHAR(16)  NOT NULL DEFAULT 'SCHOOL' COMMENT 'SCHOOL 校级 / COLLEGE 院级',
    real_name     VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '真实姓名',
    phone         VARCHAR(20)  NOT NULL DEFAULT '' COMMENT '联系电话',
    reason        VARCHAR(500) NOT NULL DEFAULT '' COMMENT '申请理由',
    status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    review_remark VARCHAR(255) NOT NULL DEFAULT '' COMMENT '审核备注',
    reviewed_by   BIGINT       NULL COMMENT '审核管理员 ID',
    reviewed_at   DATETIME     NULL COMMENT '审核时间',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted       TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_user (user_id, status),
    KEY idx_status_time (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教务申请';

-- -----------------------------------------------------------------------------
-- 55. 广场频道（公共频道 school_id=0 + 每个已录入学校自动创建的学校频道）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_channel (
    id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    school_id  BIGINT       NOT NULL DEFAULT 0 COMMENT '所属学校 ID；0 表示公共频道',
    name       VARCHAR(64)  NOT NULL COMMENT '频道名称',
    type       VARCHAR(16)  NOT NULL DEFAULT 'SCHOOL' COMMENT 'PUBLIC 公共 / SCHOOL 学校',
    intro      VARCHAR(255) NOT NULL DEFAULT '' COMMENT '频道简介',
    status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED / DISABLED',
    sort_no    INT          NOT NULL DEFAULT 0 COMMENT '排序号，越小越靠前',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_channel_school (school_id),
    KEY idx_channel_type (type, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='广场频道';

-- -----------------------------------------------------------------------------
-- 56. 频道动态（内容来自学校频道；公共频道是各校优质动态的聚合视图）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_channel_post (
    id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    channel_id    BIGINT        NOT NULL COMMENT '所属频道 ID',
    author_id     BIGINT        NOT NULL COMMENT '发布者用户 ID',
    content       VARCHAR(1000) NOT NULL COMMENT '动态正文',
    images        VARCHAR(2000) NOT NULL DEFAULT '' COMMENT '图片地址，逗号分隔，最多 9 张',
    view_count    INT           NOT NULL DEFAULT 0 COMMENT '浏览量（进入动态详情页累加）',
    like_count    INT           NOT NULL DEFAULT 0 COMMENT '点赞数',
    comment_count INT           NOT NULL DEFAULT 0 COMMENT '评论数',
    status        VARCHAR(16)   NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PUBLISHED / DELETED',
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_channel_status_created (channel_id, status, created_at),
    KEY idx_status_created (status, created_at),
    KEY idx_author (author_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='频道动态';

-- -----------------------------------------------------------------------------
-- 57. 用户加入的频道（自己的学校频道与公共频道默认在列表中，不写本表）
-- -----------------------------------------------------------------------------
CREATE TABLE biz_channel_follow (
    id         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id    BIGINT   NOT NULL COMMENT '用户 ID',
    channel_id BIGINT   NOT NULL COMMENT '频道 ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_channel_follow_user (user_id, channel_id),
    KEY idx_channel (channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户加入的频道';

-- -----------------------------------------------------------------------------
-- 58. 动态点赞
-- -----------------------------------------------------------------------------
CREATE TABLE biz_channel_post_like (
    id         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    post_id    BIGINT   NOT NULL COMMENT '动态 ID',
    user_id    BIGINT   NOT NULL COMMENT '用户 ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_post_like_user (post_id, user_id),
    KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态点赞';

-- -----------------------------------------------------------------------------
-- 59. 动态评论
-- -----------------------------------------------------------------------------
CREATE TABLE biz_channel_post_comment (
    id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    post_id          BIGINT       NOT NULL COMMENT '动态 ID',
    user_id          BIGINT       NOT NULL COMMENT '评论者用户 ID',
    content          VARCHAR(500) NOT NULL COMMENT '评论内容',
    parent_id        BIGINT       NOT NULL DEFAULT 0 COMMENT '根评论 ID：0 为一级评论，非 0 为该评论下的回复',
    reply_to_user_id BIGINT       NOT NULL DEFAULT 0 COMMENT '被回复用户 ID（回复楼中楼时记录，回复一级评论为 0）',
    like_count       INT          NOT NULL DEFAULT 0 COMMENT '评论点赞数',
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_comment_post (post_id, parent_id, created_at),
    KEY idx_comment_parent (parent_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态评论';

-- -----------------------------------------------------------------------------
-- 60. 评论点赞
-- -----------------------------------------------------------------------------
CREATE TABLE biz_channel_post_comment_like (
    id         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    comment_id BIGINT   NOT NULL COMMENT '评论 ID',
    user_id    BIGINT   NOT NULL COMMENT '用户 ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_comment_like_user (comment_id, user_id),
    KEY idx_comment_like_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评论点赞';

-- -----------------------------------------------------------------------------
-- 61. 用户隐藏（不看）的评论
-- -----------------------------------------------------------------------------
CREATE TABLE biz_channel_post_comment_hide (
    id         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    comment_id BIGINT   NOT NULL COMMENT '评论 ID',
    user_id    BIGINT   NOT NULL COMMENT '用户 ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_comment_hide_user (comment_id, user_id),
    KEY idx_comment_hide_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户不看的评论';
