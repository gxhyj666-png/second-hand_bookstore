-- =============================================================================
-- 同窗书 · H2 开发库 DDL（由 tools/gen-h2-schema.js 从 db/schema.sql 自动生成，请勿手改）
-- 用途 : spring.sql.init 首次启动建表（MODE=MySQL, DATABASE_TO_LOWER=TRUE）
-- =============================================================================

-- =============================================================================
-- 同窗书 · 校园教材循环平台  数据库设计
-- DBMS : MySQL 8.0+   引擎 : InnoDB   字符集 : utf8mb4
-- 说明 : 金额统一 DECIMAL(10,2)；状态统一 VARCHAR 枚举，便于状态机与可读性；
--        除流水表外统一带 deleted 逻辑删除位，配合 MyBatis-Plus。
-- 版本 : v1.0   （与 docs/02-数据库设计.md 一一对应）
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 学校（单校起步，多校预留）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_school (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    name         VARCHAR(64)  NOT NULL,
    code         VARCHAR(32)  NOT NULL DEFAULT '',
    city         VARCHAR(32)  NOT NULL DEFAULT '',
    district     VARCHAR(32)  NOT NULL DEFAULT '',
    province     VARCHAR(32)  NOT NULL DEFAULT '',
    latitude     DECIMAL(10,7) NOT NULL DEFAULT 0,
    longitude    DECIMAL(10,7) NOT NULL DEFAULT 0,
    batch        VARCHAR(16)  NOT NULL DEFAULT '',
    level        VARCHAR(16)  NOT NULL DEFAULT 'UNDERGRADUATE',
    tags         VARCHAR(255) NOT NULL DEFAULT '',
    student_num  INT          NOT NULL DEFAULT 0,
    intro        LONGTEXT     NULL,
    president    VARCHAR(64)  NOT NULL DEFAULT '',
    address      VARCHAR(255) NOT NULL DEFAULT '',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 1.1 学校院系字典（教务端维护；SchoolCatalog 只作为首次种子，运行时一律读库）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_school_college (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    school_id  BIGINT      NOT NULL,
    name       VARCHAR(64) NOT NULL,
    code       VARCHAR(32) NOT NULL DEFAULT '',
    sort_no    INT         NOT NULL DEFAULT 0,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS sys_school_major (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    school_id  BIGINT      NOT NULL,
    college_id BIGINT      NOT NULL,
    name       VARCHAR(64) NOT NULL,
    code       VARCHAR(32) NOT NULL DEFAULT '',
    sort_no    INT         NOT NULL DEFAULT 0,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 1.2 图书类别字典（v1.4：发布页分类下拉，平台端维护）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_category (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    name       VARCHAR(32) NOT NULL,
    sort       INT         NOT NULL DEFAULT 0,
    status     VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 1.3 年级字典（v1.4：school_id=0 为平台通用，>0 为某校教务维护）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_grade (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    school_id  BIGINT      NOT NULL DEFAULT 0,
    name       VARCHAR(32) NOT NULL,
    code       VARCHAR(16) NOT NULL DEFAULT '',
    sort       INT         NOT NULL DEFAULT 0,
    status     VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 2. 用户（学生 / 团长 / 自提点店员 / 管理员 四角色共表）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    openid       VARCHAR(64)  NULL,
    nickname     VARCHAR(64)  NOT NULL DEFAULT '',
    avatar       VARCHAR(255) NOT NULL DEFAULT '',
    phone        VARCHAR(20)  NOT NULL DEFAULT '',
    real_name    VARCHAR(32)  NOT NULL DEFAULT '',
    student_no   VARCHAR(32)  NOT NULL DEFAULT '',
    school_id    BIGINT       NOT NULL DEFAULT 0,
    college      VARCHAR(64)  NOT NULL DEFAULT '',
    major        VARCHAR(64)  NOT NULL DEFAULT '',
    grade        VARCHAR(16)  NOT NULL DEFAULT '',
    dorm         VARCHAR(64)  NOT NULL DEFAULT '',
    id_no        VARCHAR(32)  NOT NULL DEFAULT '',
    id_verified  TINYINT      NOT NULL DEFAULT 0,
    face_verified TINYINT     NOT NULL DEFAULT 0,
    student_verified TINYINT  NOT NULL DEFAULT 0,
    id_card_front VARCHAR(255) NOT NULL DEFAULT '',
    id_card_back  VARCHAR(255) NOT NULL DEFAULT '',
    student_card_cover VARCHAR(255) NOT NULL DEFAULT '',
    student_card_info  VARCHAR(255) NOT NULL DEFAULT '',
    merchant_id  BIGINT       NOT NULL DEFAULT 0,
    credit_score INT          NOT NULL DEFAULT 100,
    role         VARCHAR(16)  NOT NULL DEFAULT 'STUDENT',
    academic_level VARCHAR(16) NOT NULL DEFAULT 'SCHOOL',
    academic_college_id BIGINT NOT NULL DEFAULT 0,
    promo_code   VARCHAR(16)  NULL,
    referral_code VARCHAR(16) NULL,
    pay_wechat_account VARCHAR(64) NOT NULL DEFAULT '',
    pay_alipay_account VARCHAR(64) NOT NULL DEFAULT '',
    pay_wechat_qr VARCHAR(255) NOT NULL DEFAULT '',
    pay_alipay_qr VARCHAR(255) NOT NULL DEFAULT '',
    verify_state VARCHAR(16)  NOT NULL DEFAULT 'UNVERIFIED',
    status       VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
    risk_flag    TINYINT      NOT NULL DEFAULT 0,
    risk_reason  VARCHAR(255) NOT NULL DEFAULT '',
    risk_at      DATETIME     NULL,
    last_login   DATETIME     NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT sys_user_uk_openid UNIQUE (openid),
    CONSTRAINT sys_user_uk_promo_code UNIQUE (promo_code),
    CONSTRAINT sys_user_uk_referral_code UNIQUE (referral_code)
);

-- -----------------------------------------------------------------------------
-- 3. 认证凭据（密码 / 微信 / 短信 多通道，独立表便于扩展）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS user_auth (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    user_id      BIGINT       NOT NULL,
    auth_type    VARCHAR(16)  NOT NULL,
    identifier   VARCHAR(64)  NOT NULL,
    credential   VARCHAR(128) NOT NULL DEFAULT '',
    verified     TINYINT      NOT NULL DEFAULT 1,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT user_auth_uk_type_identifier UNIQUE (auth_type, identifier)
);

-- -----------------------------------------------------------------------------
-- 4. 课程（本校课程库，教材映射的锚点）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_course (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    school_id    BIGINT       NOT NULL,
    code         VARCHAR(32)  NOT NULL DEFAULT '',
    name         VARCHAR(64)  NOT NULL,
    college      VARCHAR(64)  NOT NULL DEFAULT '',
    college_id   BIGINT       NOT NULL DEFAULT 0,
    major        VARCHAR(64)  NOT NULL DEFAULT '',
    major_id     BIGINT       NOT NULL DEFAULT 0,
    term         VARCHAR(16)  NOT NULL DEFAULT '',
    teacher      VARCHAR(32)  NOT NULL DEFAULT '',
    credit       DECIMAL(3,1) NOT NULL DEFAULT 0.0,
    status       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 5. 教材主数据（ISBN 维度，一版一条）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_textbook (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    isbn13       VARCHAR(13)  NOT NULL DEFAULT '',
    isbn10       VARCHAR(10)  NOT NULL DEFAULT '',
    title        VARCHAR(128) NOT NULL,
    subtitle     VARCHAR(128) NOT NULL DEFAULT '',
    author       VARCHAR(128) NOT NULL DEFAULT '',
    publisher    VARCHAR(64)  NOT NULL DEFAULT '',
    edition      VARCHAR(32)  NOT NULL DEFAULT '',
    publish_year SMALLINT     NOT NULL DEFAULT 0,
    price        DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    cover_url    VARCHAR(255) NOT NULL DEFAULT '',
    category     VARCHAR(32)  NOT NULL DEFAULT '公共课',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT sys_textbook_uk_isbn13 UNIQUE (isbn13)
);

-- -----------------------------------------------------------------------------
-- 6. 课程—教材映射（核心：解决"老师指定的到底是哪一本"）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_course_textbook (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    course_id    BIGINT       NOT NULL,
    textbook_id  BIGINT       NOT NULL,
    bind_type    VARCHAR(16)  NOT NULL DEFAULT 'REQUIRED',
    teacher      VARCHAR(32)  NOT NULL DEFAULT '',
    semester     VARCHAR(16)  NOT NULL DEFAULT '',
    source       VARCHAR(16)  NOT NULL DEFAULT 'MANUAL',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT sys_course_textbook_uk_course_textbook UNIQUE (course_id, textbook_id)
);

-- -----------------------------------------------------------------------------
-- 6.1 课程适用年级（v1.5：一门课程可属于多个年级）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_course_grade (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    course_id  BIGINT   NOT NULL,
    grade_id   BIGINT   NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT sys_course_grade_uk_course_grade UNIQUE (course_id, grade_id)
);

-- -----------------------------------------------------------------------------
-- 7. 商品（二手书在售条目）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_listing (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    seller_id      BIGINT       NOT NULL,
    merchant_id    BIGINT       NOT NULL DEFAULT 0,
    school_id      BIGINT       NOT NULL DEFAULT 0,
    textbook_id    BIGINT       NOT NULL,
    course_id      BIGINT       NOT NULL DEFAULT 0,
    title          VARCHAR(160) NOT NULL,
    price          DECIMAL(10,2) NOT NULL,
    original_price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    condition_level VARCHAR(16) NOT NULL DEFAULT 'LIKE_NEW',
    description    VARCHAR(500) NOT NULL DEFAULT '',
    cover_url      VARCHAR(255) NOT NULL DEFAULT '',
    video_url      VARCHAR(255) NOT NULL DEFAULT '',
    image_count    INT          NOT NULL DEFAULT 0,
    is_set         TINYINT      NOT NULL DEFAULT 0,
    volume_count   INT          NOT NULL DEFAULT 1,
    pickup_place   VARCHAR(128) NOT NULL DEFAULT '',
    pickup_time    DATETIME     NULL,
    dorm           VARCHAR(64)  NOT NULL DEFAULT '',
    book_subtitle  VARCHAR(128) NOT NULL DEFAULT '',
    book_edition   VARCHAR(32)  NOT NULL DEFAULT '',
    book_pub_date  VARCHAR(32)  NOT NULL DEFAULT '',
    book_isbn10    VARCHAR(10)  NOT NULL DEFAULT '',
    book_category  VARCHAR(32)  NOT NULL DEFAULT '',
    book_gist      VARCHAR(1000) NOT NULL DEFAULT '',
    status         VARCHAR(16)  NOT NULL DEFAULT 'ON_SALE',
    view_count     INT          NOT NULL DEFAULT 0,
    favorite_count INT          NOT NULL DEFAULT 0,
    reject_reason  VARCHAR(255) NOT NULL DEFAULT '',
    published_at   DATETIME     NULL,
    boost_until    DATETIME     NULL,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted        TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 8. 商品图片（MD5 去重、防重复发布）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_listing_image (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    listing_id BIGINT       NOT NULL,
    url        VARCHAR(255) NOT NULL DEFAULT '',
    md5        VARCHAR(32)  NOT NULL DEFAULT '',
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 9. 收藏
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_favorite (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    user_id    BIGINT   NOT NULL,
    listing_id BIGINT   NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_favorite_uk_user_listing UNIQUE (user_id, listing_id)
);

-- -----------------------------------------------------------------------------
-- 10. 订单（担保交易核心表，订单号外部唯一）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_orders (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    order_no       VARCHAR(32)  NOT NULL,
    buyer_id       BIGINT       NOT NULL,
    seller_id      BIGINT       NOT NULL,
    listing_id     BIGINT       NOT NULL,
    textbook_id    BIGINT       NOT NULL DEFAULT 0,
    point_id       BIGINT       NOT NULL,
    amount         DECIMAL(10,2) NOT NULL,
    commission     DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    fee_status     VARCHAR(16)  NOT NULL DEFAULT 'UNPAID',
    fee_paid_at    DATETIME     NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING_PAY',
    confirm_deadline DATETIME   NULL,
    meet_change_count INT       NOT NULL DEFAULT 0,
    close_type     VARCHAR(24)  NOT NULL DEFAULT '',
    verify_code    VARCHAR(16)  NOT NULL DEFAULT '',
    verify_expire_at DATETIME   NULL,
    meet_place     VARCHAR(128) NOT NULL DEFAULT '',
    meet_time      DATETIME     NULL,
    sign_photo_url VARCHAR(255) NOT NULL DEFAULT '',
    sign_at        DATETIME     NULL,
    buyer_sign_photo VARCHAR(255) NOT NULL DEFAULT '',
    buyer_sign_at  DATETIME     NULL,
    sign_distance_m INT         NULL,
    buyer_done_at  DATETIME     NULL,
    seller_done_at DATETIME     NULL,
    auto_complete_at DATETIME   NULL,
    collect_started_at DATETIME NULL,
    collect_channel VARCHAR(16) NOT NULL DEFAULT '',
    collect_buyer_at DATETIME   NULL,
    collect_seller_at DATETIME  NULL,
    merchant_id    BIGINT       NOT NULL DEFAULT 0,
    pay_channel    VARCHAR(16)  NOT NULL DEFAULT 'MOCK',
    trade_no       VARCHAR(64)  NOT NULL DEFAULT '',
    remark         VARCHAR(255) NOT NULL DEFAULT '',
    refund_reason  VARCHAR(255) NOT NULL DEFAULT '',
    expire_at      DATETIME     NOT NULL,
    paid_at        DATETIME     NULL,
    verified_at    DATETIME     NULL,
    settled_at     DATETIME     NULL,
    completed_at   DATETIME     NULL,
    closed_at      DATETIME     NULL,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted        TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT biz_orders_uk_order_no UNIQUE (order_no)
);

-- -----------------------------------------------------------------------------
-- 11. 幂等/请求去重（分布式环境防重复提交与重复回调）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_idempotent (
    request_id VARCHAR(64) NOT NULL,
    scene      VARCHAR(32) NOT NULL DEFAULT '',
    result     VARCHAR(255) NOT NULL DEFAULT '',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (request_id, scene)
);

-- -----------------------------------------------------------------------------
-- 12. 自提点
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_pickup_point (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    school_id  BIGINT       NOT NULL,
    name       VARCHAR(64)  NOT NULL,
    address    VARCHAR(128) NOT NULL DEFAULT '',
    longitude  DECIMAL(10,6) NOT NULL DEFAULT 0,
    latitude   DECIMAL(10,6) NOT NULL DEFAULT 0,
    open_time  VARCHAR(16)  NOT NULL DEFAULT '12:00',
    close_time VARCHAR(16)  NOT NULL DEFAULT '21:00',
    capacity   INT          NOT NULL DEFAULT 200,
    manager_id BIGINT       NOT NULL DEFAULT 0,
    owner_id   BIGINT       NOT NULL DEFAULT 0,
    status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted    TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 13. 核销记录（线下交付唯一凭证的落库）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_pickup_verify (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    order_id    BIGINT      NOT NULL,
    order_no    VARCHAR(32) NOT NULL DEFAULT '',
    point_id    BIGINT      NOT NULL,
    operator_id BIGINT      NOT NULL,
    code        VARCHAR(64) NOT NULL DEFAULT '',
    method      VARCHAR(16) NOT NULL DEFAULT 'SCAN',
    client_ip   VARCHAR(45) NOT NULL DEFAULT '',
    verified_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_pickup_verify_uk_order UNIQUE (order_id)
);

-- -----------------------------------------------------------------------------
-- 14. 结算流水（T+1 打款，平台不碰资金池）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_settlement (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    order_id   BIGINT       NOT NULL,
    order_no   VARCHAR(32)  NOT NULL DEFAULT '',
    seller_id  BIGINT       NOT NULL,
    amount     DECIMAL(10,2) NOT NULL,
    commission DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status     VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    batch_no   VARCHAR(32)  NOT NULL DEFAULT '',
    settle_at  DATETIME     NULL,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_settlement_uk_order UNIQUE (order_id)
);

-- -----------------------------------------------------------------------------
-- 支付流水（订单服务费由卖方支付；真实通道开关见 app.pay-provider）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_payment (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    pay_no      VARCHAR(40)  NOT NULL,
    order_id    BIGINT       NOT NULL DEFAULT 0,
    order_no    VARCHAR(32)  NOT NULL DEFAULT '',
    user_id     BIGINT       NOT NULL,
    scene       VARCHAR(16)  NOT NULL DEFAULT 'ORDER_FEE',
    channel     VARCHAR(16)  NOT NULL DEFAULT 'MOCK',
    amount      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status      VARCHAR(16)  NOT NULL DEFAULT 'CREATED',
    trade_no    VARCHAR(64)  NOT NULL DEFAULT '',
    pay_url     VARCHAR(1200) NOT NULL DEFAULT '',
    paid_at     DATETIME     NULL,
    refunded_at DATETIME     NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted     TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT biz_payment_uk_pay_no UNIQUE (pay_no)
);

-- -----------------------------------------------------------------------------
-- 15. 评价（买卖双向）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_review (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    order_id    BIGINT       NOT NULL,
    reviewer_id BIGINT       NOT NULL,
    target_id   BIGINT       NOT NULL,
    reviewer_role VARCHAR(8) NOT NULL DEFAULT 'BUYER',
    rating      TINYINT      NOT NULL DEFAULT 5,
    content     VARCHAR(500) NOT NULL DEFAULT '',
    images      VARCHAR(500) NOT NULL DEFAULT '',
    anonymous   TINYINT      NOT NULL DEFAULT 0,
    status      VARCHAR(16)  NOT NULL DEFAULT 'VISIBLE',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_review_uk_order_role UNIQUE (order_id, reviewer_role)
);

-- -----------------------------------------------------------------------------
-- 16. 信用分流水（每次变动可追溯）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_credit_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    change_val  INT          NOT NULL,
    score_after INT          NOT NULL,
    reason      VARCHAR(64)  NOT NULL DEFAULT '',
    ref_type    VARCHAR(16)  NOT NULL DEFAULT '',
    ref_id      BIGINT       NOT NULL DEFAULT 0,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 17. 纠纷工单
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_ticket (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    order_id     BIGINT       NOT NULL DEFAULT 0,
    order_no     VARCHAR(32)  NOT NULL DEFAULT '',
    initiator_id BIGINT       NOT NULL,
    against_id   BIGINT       NOT NULL DEFAULT 0,
    type         VARCHAR(16)  NOT NULL DEFAULT 'REFUND',
    title        VARCHAR(128) NOT NULL DEFAULT '',
    description  VARCHAR(1000) NOT NULL DEFAULT '',
    images       VARCHAR(500) NOT NULL DEFAULT '',
    status       VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    result       VARCHAR(500) NOT NULL DEFAULT '',
    handler_id   BIGINT       NOT NULL DEFAULT 0,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_at    DATETIME     NULL,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 18. 工单往来消息
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_ticket_message (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    ticket_id  BIGINT        NOT NULL,
    sender_id  BIGINT        NOT NULL,
    sender_role VARCHAR(16)  NOT NULL DEFAULT 'USER',
    content    VARCHAR(1000) NOT NULL DEFAULT '',
    images     VARCHAR(500)  NOT NULL DEFAULT '',
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 19. 班级接龙（C2B 反向聚合，本项目特色模块）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_group_buy (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    course_id    BIGINT       NOT NULL DEFAULT 0,
    textbook_id  BIGINT       NOT NULL DEFAULT 0,
    leader_id    BIGINT       NOT NULL,
    title        VARCHAR(128) NOT NULL,
    target_count INT          NOT NULL DEFAULT 40,
    unit_price   DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    invite_code  VARCHAR(16)  NOT NULL DEFAULT '',
    current_count INT         NOT NULL DEFAULT 0,
    deadline     DATETIME     NOT NULL,
    status       VARCHAR(16)  NOT NULL DEFAULT 'OPEN',
    commission_rate DECIMAL(4,2) NOT NULL DEFAULT 0.10,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT biz_group_buy_uk_invite UNIQUE (invite_code)
);

CREATE TABLE IF NOT EXISTS biz_group_buy_item (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    group_buy_id BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL,
    quantity     INT         NOT NULL DEFAULT 1,
    contact      VARCHAR(32) NOT NULL DEFAULT '',
    status       VARCHAR(16) NOT NULL DEFAULT 'JOINED',
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_group_buy_item_uk_group_user UNIQUE (group_buy_id, user_id)
);

-- -----------------------------------------------------------------------------
-- 20. 站内消息 / 订阅消息模板
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS msg_notice (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    type       VARCHAR(16)  NOT NULL DEFAULT 'SYSTEM',
    title      VARCHAR(128) NOT NULL DEFAULT '',
    content    VARCHAR(500) NOT NULL DEFAULT '',
    ref_type   VARCHAR(16)  NOT NULL DEFAULT '',
    ref_id     BIGINT       NOT NULL DEFAULT 0,
    read_flag  TINYINT      NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 21. 埋点事件（漏斗分析的数据源）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_track_event (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL DEFAULT 0,
    session_id VARCHAR(64) NOT NULL DEFAULT '',
    event      VARCHAR(32) NOT NULL,
    ref_type   VARCHAR(16) NOT NULL DEFAULT '',
    ref_id     BIGINT      NOT NULL DEFAULT 0,
    page       VARCHAR(64) NOT NULL DEFAULT '',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 22. 每日统计（定时任务产出，看板直接读）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS stat_daily (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    stat_date     DATE         NOT NULL,
    school_id     BIGINT       NOT NULL DEFAULT 0,
    gmv           DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    order_count   INT          NOT NULL DEFAULT 0,
    verify_count  INT          NOT NULL DEFAULT 0,
    listing_count INT          NOT NULL DEFAULT 0,
    new_user_count INT         NOT NULL DEFAULT 0,
    refund_count  INT          NOT NULL DEFAULT 0,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT stat_daily_uk_date_school UNIQUE (stat_date, school_id)
);

-- -----------------------------------------------------------------------------
-- 23. 后台操作日志
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_admin_log (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    admin_id   BIGINT       NOT NULL,
    action     VARCHAR(64)  NOT NULL,
    target     VARCHAR(64)  NOT NULL DEFAULT '',
    detail     VARCHAR(500) NOT NULL DEFAULT '',
    ip         VARCHAR(45)  NOT NULL DEFAULT '',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 24. 短信验证码（登录 / 交易二次验证；生产接入阿里云 SMS，开发走 mock）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_sms_code (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    phone      VARCHAR(20) NOT NULL,
    code       VARCHAR(8)  NOT NULL,
    purpose    VARCHAR(16) NOT NULL DEFAULT 'LOGIN',
    expire_at  DATETIME    NOT NULL,
    used       TINYINT     NOT NULL DEFAULT 0,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 25. 认证审核记录（实名 / 学生 / 人脸，便于追溯三方调用结果）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_verify_record (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    verify_type VARCHAR(16)  NOT NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    provider    VARCHAR(32)  NOT NULL DEFAULT 'MOCK',
    payload     VARCHAR(500) NOT NULL DEFAULT '',
    result      VARCHAR(500) NOT NULL DEFAULT '',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 26. 商户（可供书籍量大的商家入驻，批量上下架）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_merchant (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    shop_name   VARCHAR(64)  NOT NULL,
    license_url VARCHAR(255) NOT NULL DEFAULT '',
    contact     VARCHAR(64)  NOT NULL DEFAULT '',
    status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    reject_reason VARCHAR(255) NOT NULL DEFAULT '',
    approved_by BIGINT       NOT NULL DEFAULT 0,
    approved_at DATETIME     NULL,
    listing_count INT        NOT NULL DEFAULT 0,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted     TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 27. 商品图片（扫码录入后按规范上传：封面/封底/出版日期页/随机四页正文）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_listing_photo (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    listing_id BIGINT       NOT NULL,
    photo_type VARCHAR(16)  NOT NULL,
    page_no    INT          NOT NULL DEFAULT 0,
    url        VARCHAR(255) NOT NULL,
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 28. 交易/退货的时间地点确认（任一方发起，另一方确认）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_meet (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    order_id     BIGINT       NOT NULL,
    meet_type    VARCHAR(16)  NOT NULL DEFAULT 'TRADE',
    proposer_id  BIGINT       NOT NULL,
    place        VARCHAR(128) NOT NULL,
    meet_time    DATETIME     NOT NULL,
    remark       VARCHAR(255) NOT NULL DEFAULT '',
    status       VARCHAR(16)  NOT NULL DEFAULT 'PROPOSED',
    confirmed_at DATETIME     NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 29. 退款退货单（协商 → 平台介入）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_refund (
    id               BIGINT        NOT NULL AUTO_INCREMENT,
    order_id         BIGINT        NOT NULL,
    applicant_id     BIGINT        NOT NULL,
    refund_type      VARCHAR(16)   NOT NULL DEFAULT 'RETURN',
    reason           VARCHAR(255)  NOT NULL,
    evidence_url     VARCHAR(255)  NOT NULL DEFAULT '',
    amount           DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status           VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    platform_verdict VARCHAR(16)   NOT NULL DEFAULT '',
    platform_remark  VARCHAR(255)  NOT NULL DEFAULT '',
    reject_reason    VARCHAR(255)  NOT NULL DEFAULT '',
    decided_by       BIGINT        NOT NULL DEFAULT 0,
    decided_at       DATETIME      NULL,
    refunded_at      DATETIME      NULL,
    created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 30. 爽约上报（未按约定出现且未沟通，每次扣 5 信誉分）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_no_show (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    order_id    BIGINT       NOT NULL,
    reporter_id BIGINT       NOT NULL,
    target_id   BIGINT       NOT NULL,
    photo_url   VARCHAR(255) NOT NULL DEFAULT '',
    description VARCHAR(255) NOT NULL DEFAULT '',
    credit_delta INT         NOT NULL DEFAULT -5,
    status      VARCHAR(16)  NOT NULL DEFAULT 'VALID',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 31. 会话（买卖双方围绕商品私信；下单后锁定订单聊天）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_conversation (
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
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_conversation_uk_listing_buyer UNIQUE (listing_id, buyer_id)
);

-- -----------------------------------------------------------------------------
-- 32. 消息（文本 / 时间地点确认卡片 / 退款卡片 / 签到卡片）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_message (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT       NOT NULL,
    sender_id       BIGINT       NOT NULL,
    msg_type        VARCHAR(16)  NOT NULL DEFAULT 'TEXT',
    content         VARCHAR(1000) NOT NULL DEFAULT '',
    ref_id          BIGINT       NOT NULL DEFAULT 0,
    risk_level      VARCHAR(16)  NOT NULL DEFAULT 'LOW',
    risk_type       VARCHAR(32)  NOT NULL DEFAULT '',
    read_flag       TINYINT      NOT NULL DEFAULT 0,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 34. 进阶码（平台下发给商户/运营的升级凭证，一码一用）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_upgrade_code (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(16)  NOT NULL,
    target_role VARCHAR(16)  NOT NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'UNUSED',
    batch_no    VARCHAR(32)  NOT NULL DEFAULT '',
    issued_by   BIGINT       NOT NULL DEFAULT 0,
    used_by     BIGINT       NOT NULL DEFAULT 0,
    used_at     DATETIME     NULL,
    expire_at   DATETIME     NULL,
    remark      VARCHAR(255) NOT NULL DEFAULT '',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT sys_upgrade_code_uk_code UNIQUE (code)
);

-- -----------------------------------------------------------------------------
-- 35. 推广关系（运营推广码绑定下线，一个用户只归属一个运营）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_promotion (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    promoter_id BIGINT       NOT NULL,
    invitee_id  BIGINT       NOT NULL,
    promo_code  VARCHAR(16)  NOT NULL,
    source      VARCHAR(16)  NOT NULL DEFAULT 'CODE',
    review_status VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    review_remark VARCHAR(255) NOT NULL DEFAULT '',
    reviewed_at  DATETIME     NULL,
    bound_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_promotion_uk_invitee UNIQUE (invitee_id)
);

-- -----------------------------------------------------------------------------
-- 36. 提成明细（下线订单核销完成后按比例计提，平台端可结算）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_commission (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    promoter_id  BIGINT        NOT NULL,
    order_id     BIGINT        NOT NULL,
    order_no     VARCHAR(32)   NOT NULL,
    order_amount DECIMAL(10,2) NOT NULL,
    rate         DECIMAL(6,4)  NOT NULL,
    amount       DECIMAL(10,2) NOT NULL,
    status       VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    settle_at    DATETIME      NULL,
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_commission_uk_order UNIQUE (order_id)
);

-- -----------------------------------------------------------------------------
-- 37. 运营拉新奖励（凭推广链接完成登录/注册的用户，按人头给运营计一次奖励）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_promotion_reward (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    promoter_id BIGINT        NOT NULL,
    invitee_id  BIGINT        NOT NULL,
    reward_type VARCHAR(16)   NOT NULL DEFAULT 'SIGNUP',
    amount      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status      VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    settle_at   DATETIME      NULL,
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_promotion_reward_uk_invitee_type UNIQUE (invitee_id, reward_type)
);

-- -----------------------------------------------------------------------------
-- 38. 线下认证与核实（运营线下核验身份证/学生证/商户资质）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_offline_verify (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    user_id        BIGINT        NOT NULL,
    verify_type    VARCHAR(16)   NOT NULL DEFAULT 'STUDENT',
    material_url   VARCHAR(1000) NOT NULL DEFAULT '',
    applicant_note VARCHAR(255)  NOT NULL DEFAULT '',
    status         VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    operator_id    BIGINT        NOT NULL DEFAULT 0,
    remark         VARCHAR(255)  NOT NULL DEFAULT '',
    verified_at    DATETIME      NULL,
    created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 用户附加身份：一个人一个账号，团长 / 商户 / 运营都是同一账号上叠加的身份。
-- 主身份仍存 sys_user.role（登录时选择的那重），本表只记"额外获得"的身份，
-- 例如商户用进阶码升级运营后：sys_user.role = 'MERCHANT'，本表 + ('OPERATOR')。
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS sys_user_role;
CREATE TABLE IF NOT EXISTS sys_user_role (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    user_id        BIGINT        NOT NULL,
    role           VARCHAR(16)   NOT NULL,
    source         VARCHAR(32)   NOT NULL DEFAULT 'UPGRADE',
    granted_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT sys_user_role_uk_user_role UNIQUE (user_id, role)
);

-- -----------------------------------------------------------------------------
-- 39. 商户会员（包月/包年；PRO 有效期内 100 本免平台服务费）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_merchant_membership (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    merchant_id  BIGINT        NOT NULL,
    user_id      BIGINT        NOT NULL,
    level        VARCHAR(16)   NOT NULL DEFAULT 'PRO',
    months       INT           NOT NULL DEFAULT 12,
    amount       DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    free_quota   INT           NOT NULL DEFAULT 100,
    used_quota   INT           NOT NULL DEFAULT 0,
    start_at     DATETIME      NOT NULL,
    expire_at    DATETIME      NOT NULL,
    status       VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE',
    pay_no       VARCHAR(40)   NOT NULL DEFAULT '',
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 40. 分销关系（A 邀请 B；B 成交时 A 拿一级 1%，A 的邀请人拿二级 0.5%）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_referral (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    inviter_id  BIGINT      NOT NULL,
    invitee_id  BIGINT      NOT NULL,
    code        VARCHAR(16) NOT NULL DEFAULT '',
    bound_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_referral_uk_invitee UNIQUE (invitee_id)
);

-- -----------------------------------------------------------------------------
-- 41. 分销提成（一单一条，两级各自记账）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_distribution_commission (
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
    status       VARCHAR(16)   NOT NULL DEFAULT 'SETTLED',
    settle_at    DATETIME      NULL,
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_distribution_commission_uk_order UNIQUE (order_id)
);

-- -----------------------------------------------------------------------------
-- 42. 用户钱包（分销提成/运营收益入账，提现时冻结）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_wallet (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    user_id    BIGINT        NOT NULL,
    balance    DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    frozen     DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_wallet_uk_user UNIQUE (user_id)
);

-- -----------------------------------------------------------------------------
-- 43. 钱包流水（每一笔入账/冻结/解冻/打款都可追溯）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_wallet_flow (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    user_id       BIGINT        NOT NULL,
    type          VARCHAR(24)   NOT NULL,
    amount        DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    balance_after DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    ref_type      VARCHAR(16)   NOT NULL DEFAULT '',
    ref_id        BIGINT        NOT NULL DEFAULT 0,
    remark        VARCHAR(128)  NOT NULL DEFAULT '',
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 44. 提现申请（线下打款，系统只保证状态与流水可对账）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_withdraw (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    withdraw_no  VARCHAR(40)   NOT NULL,
    user_id      BIGINT        NOT NULL,
    amount       DECIMAL(10,2) NOT NULL,
    account_type VARCHAR(16)   NOT NULL DEFAULT 'ALIPAY',
    account_name VARCHAR(64)   NOT NULL DEFAULT '',
    account_no   VARCHAR(64)   NOT NULL DEFAULT '',
    status       VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    remark       VARCHAR(255)  NOT NULL DEFAULT '',
    applied_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    paid_at      DATETIME      NULL,
    PRIMARY KEY (id),
    CONSTRAINT biz_withdraw_uk_withdraw_no UNIQUE (withdraw_no)
);

-- -----------------------------------------------------------------------------
-- 45. 收书需求（商户/运营发布，学生按需求提交卖书申请）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_recycle_demand (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    publisher_id    BIGINT        NOT NULL,
    merchant_id     BIGINT        NOT NULL DEFAULT 0,
    school_id       BIGINT        NOT NULL DEFAULT 0,
    textbook_id     BIGINT        NOT NULL DEFAULT 0,
    title           VARCHAR(128)  NOT NULL,
    condition_level VARCHAR(16)   NOT NULL DEFAULT 'GOOD',
    price           DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    quota           INT           NOT NULL DEFAULT 10,
    taken           INT           NOT NULL DEFAULT 0,
    status          VARCHAR(16)   NOT NULL DEFAULT 'OPEN',
    remark          VARCHAR(255)  NOT NULL DEFAULT '',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 46. 收书申请（学生提交，商户接单/完成，线下交付）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_recycle_order (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    demand_id   BIGINT        NOT NULL,
    seller_id   BIGINT        NOT NULL,
    merchant_id BIGINT        NOT NULL DEFAULT 0,
    title       VARCHAR(128)  NOT NULL DEFAULT '',
    price       DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status      VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    meet_place  VARCHAR(128)  NOT NULL DEFAULT '',
    remark      VARCHAR(255)  NOT NULL DEFAULT '',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at DATETIME     NULL,
    PRIMARY KEY (id),
    CONSTRAINT biz_recycle_order_uk_demand_seller UNIQUE (demand_id, seller_id)
);

-- -----------------------------------------------------------------------------
-- 47. 推广手记（运营发布，平台审核后公开展示）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_promo_note (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    operator_id   BIGINT        NOT NULL,
    title         VARCHAR(128)  NOT NULL,
    content       VARCHAR(2000) NOT NULL DEFAULT '',
    cover_url     VARCHAR(255)  NOT NULL DEFAULT '',
    status        VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    reject_reason VARCHAR(255)  NOT NULL DEFAULT '',
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 48. 求购需求（买家按 2 元/本付费发布，卖家应征）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_want_demand (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    buyer_id    BIGINT        NOT NULL,
    school_id   BIGINT        NOT NULL DEFAULT 0,
    textbook_id BIGINT        NOT NULL DEFAULT 0,
    isbn        VARCHAR(20)   NOT NULL DEFAULT '',
    title       VARCHAR(128)  NOT NULL,
    price_min   DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    price_max   DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    quantity    INT           NOT NULL DEFAULT 1,
    condition_level VARCHAR(16) NOT NULL DEFAULT 'GOOD',
    video_url   VARCHAR(255)  NOT NULL DEFAULT '',
    boost_until DATETIME      NULL,
    status      VARCHAR(16)   NOT NULL DEFAULT 'OPEN',
    note        VARCHAR(300)  NOT NULL DEFAULT '',
    expire_at   DATETIME      NULL,
    remind_at   DATETIME      NULL,
    reminded    TINYINT       NOT NULL DEFAULT 0,
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted     TINYINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 49. 求购应征（一个卖家对一条需求只能应征一次）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_want_reply (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    demand_id  BIGINT        NOT NULL,
    seller_id  BIGINT        NOT NULL,
    price      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    message    VARCHAR(200)  NOT NULL DEFAULT '',
    status     VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_want_reply_uk_demand_seller UNIQUE (demand_id, seller_id)
);

-- -----------------------------------------------------------------------------
-- 50. 加急销售（卖家付费置顶，biz_listing.boost_until 同步刷新）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_listing_boost (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    listing_id BIGINT        NOT NULL,
    seller_id  BIGINT        NOT NULL,
    days       INT           NOT NULL DEFAULT 3,
    amount     DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    pay_no     VARCHAR(40)   NOT NULL DEFAULT '',
    status     VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE',
    start_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expire_at  DATETIME      NOT NULL,
    created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 51. 内容审核记录（AI 规则审查 / 人工复核共用）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_content_audit (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    biz_type   VARCHAR(16)  NOT NULL,
    biz_id     BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL DEFAULT 0,
    content    VARCHAR(500) NOT NULL DEFAULT '',
    risk_level VARCHAR(16)  NOT NULL DEFAULT 'LOW',
    reason     VARCHAR(200) NOT NULL DEFAULT '',
    status     VARCHAR(16)  NOT NULL DEFAULT 'PASS',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 52. 用户封禁记录（sys_user.status=FROZEN 的审计留痕）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user_ban (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    operator_id BIGINT       NOT NULL,
    reason      VARCHAR(200) NOT NULL DEFAULT '',
    days        INT          NOT NULL DEFAULT 0,
    start_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    end_at      DATETIME     NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 53. 求购图片（发布需求时选填，最多 6 张，用于说明品相诉求/参考书影）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_want_image (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    demand_id  BIGINT       NOT NULL,
    url        VARCHAR(255) NOT NULL DEFAULT '',
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 54. 教务申请（v1.5：用户申请校级/院级教务，平台管理员审核）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_academic_apply (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    school_id     BIGINT       NOT NULL,
    college_id    BIGINT       NOT NULL DEFAULT 0,
    level         VARCHAR(16)  NOT NULL DEFAULT 'SCHOOL',
    real_name     VARCHAR(32)  NOT NULL DEFAULT '',
    phone         VARCHAR(20)  NOT NULL DEFAULT '',
    reason        VARCHAR(500) NOT NULL DEFAULT '',
    status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    review_remark VARCHAR(255) NOT NULL DEFAULT '',
    reviewed_by   BIGINT       NULL,
    reviewed_at   DATETIME     NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted       TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 55. 广场频道（公共频道 school_id=0 + 每个已录入学校自动创建的学校频道）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_channel (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    school_id  BIGINT       NOT NULL DEFAULT 0,
    name       VARCHAR(64)  NOT NULL,
    type       VARCHAR(16)  NOT NULL DEFAULT 'SCHOOL',
    intro      VARCHAR(255) NOT NULL DEFAULT '',
    status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_channel_uk_channel_school UNIQUE (school_id)
);

-- -----------------------------------------------------------------------------
-- 56. 频道动态（内容来自学校频道；公共频道是各校优质动态的聚合视图）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_channel_post (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    channel_id    BIGINT        NOT NULL,
    author_id     BIGINT        NOT NULL,
    content       VARCHAR(1000) NOT NULL,
    images        VARCHAR(2000) NOT NULL DEFAULT '',
    view_count    INT           NOT NULL DEFAULT 0,
    like_count    INT           NOT NULL DEFAULT 0,
    comment_count INT           NOT NULL DEFAULT 0,
    status        VARCHAR(16)   NOT NULL DEFAULT 'PUBLISHED',
    created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 57. 用户加入的频道（自己的学校频道与公共频道默认在列表中，不写本表）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_channel_follow (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    user_id    BIGINT   NOT NULL,
    channel_id BIGINT   NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_channel_follow_uk_channel_follow_user UNIQUE (user_id, channel_id)
);

-- -----------------------------------------------------------------------------
-- 58. 动态点赞
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_channel_post_like (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    post_id    BIGINT   NOT NULL,
    user_id    BIGINT   NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_channel_post_like_uk_post_like_user UNIQUE (post_id, user_id)
);

-- -----------------------------------------------------------------------------
-- 59. 动态评论
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_channel_post_comment (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    post_id          BIGINT       NOT NULL,
    user_id          BIGINT       NOT NULL,
    content          VARCHAR(500) NOT NULL,
    parent_id        BIGINT       NOT NULL DEFAULT 0,
    reply_to_user_id BIGINT       NOT NULL DEFAULT 0,
    like_count       INT          NOT NULL DEFAULT 0,
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- -----------------------------------------------------------------------------
-- 60. 评论点赞
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_channel_post_comment_like (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    comment_id BIGINT   NOT NULL,
    user_id    BIGINT   NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_channel_post_comment_like_uk_comment_like_user UNIQUE (comment_id, user_id)
);

-- -----------------------------------------------------------------------------
-- 61. 用户隐藏（不看）的评论
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS biz_channel_post_comment_hide (
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    comment_id BIGINT   NOT NULL,
    user_id    BIGINT   NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT biz_channel_post_comment_hide_uk_comment_hide_user UNIQUE (comment_id, user_id)
);


-- -----------------------------------------------------------------------------
-- 普通索引（MySQL 里写在 CREATE TABLE 的 KEY 行，H2 需要单独 CREATE INDEX）
-- -----------------------------------------------------------------------------
CREATE INDEX IF NOT EXISTS sys_school_idx_city ON sys_school (city);
CREATE INDEX IF NOT EXISTS sys_school_idx_status ON sys_school (status);
CREATE INDEX IF NOT EXISTS sys_school_college_idx_school ON sys_school_college (school_id, sort_no);
CREATE INDEX IF NOT EXISTS sys_school_major_idx_school ON sys_school_major (school_id, sort_no);
CREATE INDEX IF NOT EXISTS sys_school_major_idx_college ON sys_school_major (college_id, sort_no);
CREATE INDEX IF NOT EXISTS sys_category_idx_sort ON sys_category (sort);
CREATE INDEX IF NOT EXISTS sys_grade_idx_school ON sys_grade (school_id, sort);
CREATE INDEX IF NOT EXISTS sys_user_idx_phone ON sys_user (phone);
CREATE INDEX IF NOT EXISTS sys_user_idx_student ON sys_user (school_id, student_no);
CREATE INDEX IF NOT EXISTS sys_user_idx_role ON sys_user (role);
CREATE INDEX IF NOT EXISTS user_auth_idx_user ON user_auth (user_id);
CREATE INDEX IF NOT EXISTS sys_course_idx_school_major ON sys_course (school_id, major);
CREATE INDEX IF NOT EXISTS sys_course_idx_name ON sys_course (name);
CREATE INDEX IF NOT EXISTS sys_textbook_idx_title ON sys_textbook (title);
CREATE INDEX IF NOT EXISTS sys_textbook_idx_publisher ON sys_textbook (publisher);
CREATE INDEX IF NOT EXISTS sys_course_textbook_idx_textbook ON sys_course_textbook (textbook_id);
CREATE INDEX IF NOT EXISTS sys_course_grade_idx_grade ON sys_course_grade (grade_id);
CREATE INDEX IF NOT EXISTS biz_listing_idx_seller ON biz_listing (seller_id, status);
CREATE INDEX IF NOT EXISTS biz_listing_idx_textbook_status ON biz_listing (textbook_id, status);
CREATE INDEX IF NOT EXISTS biz_listing_idx_course_status ON biz_listing (course_id, status);
CREATE INDEX IF NOT EXISTS biz_listing_idx_status_time ON biz_listing (status, published_at);
CREATE INDEX IF NOT EXISTS biz_listing_idx_merchant_status ON biz_listing (merchant_id, status);
CREATE INDEX IF NOT EXISTS biz_listing_idx_school_status ON biz_listing (school_id, status);
CREATE INDEX IF NOT EXISTS biz_listing_idx_boost ON biz_listing (boost_until, status);
CREATE INDEX IF NOT EXISTS biz_listing_image_idx_listing ON biz_listing_image (listing_id, sort_no);
CREATE INDEX IF NOT EXISTS biz_listing_image_idx_md5 ON biz_listing_image (md5);
CREATE INDEX IF NOT EXISTS biz_favorite_idx_listing ON biz_favorite (listing_id);
CREATE INDEX IF NOT EXISTS biz_orders_idx_buyer ON biz_orders (buyer_id, status);
CREATE INDEX IF NOT EXISTS biz_orders_idx_seller ON biz_orders (seller_id, status);
CREATE INDEX IF NOT EXISTS biz_orders_idx_listing ON biz_orders (listing_id);
CREATE INDEX IF NOT EXISTS biz_orders_idx_status_expire ON biz_orders (status, expire_at);
CREATE INDEX IF NOT EXISTS biz_orders_idx_merchant_status ON biz_orders (merchant_id, status);
CREATE INDEX IF NOT EXISTS biz_pickup_point_idx_school ON biz_pickup_point (school_id, status);
ALTER TABLE biz_pickup_point ADD COLUMN IF NOT EXISTS owner_id BIGINT NOT NULL DEFAULT 0;
CREATE INDEX IF NOT EXISTS biz_pickup_point_idx_owner ON biz_pickup_point (owner_id, status);
CREATE INDEX IF NOT EXISTS biz_pickup_verify_idx_point_time ON biz_pickup_verify (point_id, verified_at);
CREATE INDEX IF NOT EXISTS biz_settlement_idx_seller_status ON biz_settlement (seller_id, status);
CREATE INDEX IF NOT EXISTS biz_payment_idx_order_scene ON biz_payment (order_no, scene);
CREATE INDEX IF NOT EXISTS biz_payment_idx_user_status ON biz_payment (user_id, status);
CREATE INDEX IF NOT EXISTS biz_review_idx_target ON biz_review (target_id, status);
CREATE INDEX IF NOT EXISTS biz_credit_log_idx_user_time ON biz_credit_log (user_id, created_at);
CREATE INDEX IF NOT EXISTS biz_ticket_idx_order ON biz_ticket (order_id);
CREATE INDEX IF NOT EXISTS biz_ticket_idx_status ON biz_ticket (status, created_at);
CREATE INDEX IF NOT EXISTS biz_ticket_message_idx_ticket ON biz_ticket_message (ticket_id, created_at);
CREATE INDEX IF NOT EXISTS biz_group_buy_idx_leader ON biz_group_buy (leader_id, status);
CREATE INDEX IF NOT EXISTS biz_group_buy_idx_status ON biz_group_buy (status, deadline);
CREATE INDEX IF NOT EXISTS biz_group_buy_item_idx_group ON biz_group_buy_item (group_buy_id);
CREATE INDEX IF NOT EXISTS msg_notice_idx_user_read ON msg_notice (user_id, read_flag, created_at);
CREATE INDEX IF NOT EXISTS biz_track_event_idx_event_time ON biz_track_event (event, created_at);
CREATE INDEX IF NOT EXISTS biz_track_event_idx_user ON biz_track_event (user_id, created_at);
CREATE INDEX IF NOT EXISTS sys_admin_log_idx_admin_time ON sys_admin_log (admin_id, created_at);
CREATE INDEX IF NOT EXISTS sys_sms_code_idx_phone_purpose ON sys_sms_code (phone, purpose, created_at);
CREATE INDEX IF NOT EXISTS sys_verify_record_idx_user_type ON sys_verify_record (user_id, verify_type);
CREATE INDEX IF NOT EXISTS sys_merchant_idx_user ON sys_merchant (user_id);
CREATE INDEX IF NOT EXISTS sys_merchant_idx_status ON sys_merchant (status);
CREATE INDEX IF NOT EXISTS biz_listing_photo_idx_listing ON biz_listing_photo (listing_id, photo_type);
CREATE INDEX IF NOT EXISTS biz_meet_idx_order ON biz_meet (order_id, meet_type, status);
CREATE INDEX IF NOT EXISTS biz_refund_idx_order ON biz_refund (order_id);
CREATE INDEX IF NOT EXISTS biz_refund_idx_status ON biz_refund (status);
CREATE INDEX IF NOT EXISTS biz_no_show_idx_order ON biz_no_show (order_id);
CREATE INDEX IF NOT EXISTS biz_conversation_idx_buyer ON biz_conversation (buyer_id, last_at);
CREATE INDEX IF NOT EXISTS biz_conversation_idx_seller ON biz_conversation (seller_id, last_at);
CREATE INDEX IF NOT EXISTS biz_message_idx_conv ON biz_message (conversation_id, created_at);
CREATE INDEX IF NOT EXISTS sys_upgrade_code_idx_role_status ON sys_upgrade_code (target_role, status);
CREATE INDEX IF NOT EXISTS biz_promotion_idx_promoter ON biz_promotion (promoter_id, bound_at);
CREATE INDEX IF NOT EXISTS biz_commission_idx_promoter ON biz_commission (promoter_id, status);
CREATE INDEX IF NOT EXISTS biz_promotion_reward_idx_promoter_status ON biz_promotion_reward (promoter_id, status);
CREATE INDEX IF NOT EXISTS biz_offline_verify_idx_user ON biz_offline_verify (user_id);
CREATE INDEX IF NOT EXISTS biz_offline_verify_idx_status ON biz_offline_verify (status);
CREATE INDEX IF NOT EXISTS sys_user_role_idx_role ON sys_user_role (role);
CREATE INDEX IF NOT EXISTS biz_merchant_membership_idx_merchant_status ON biz_merchant_membership (merchant_id, status);
CREATE INDEX IF NOT EXISTS biz_merchant_membership_idx_expire ON biz_merchant_membership (expire_at);
CREATE INDEX IF NOT EXISTS biz_referral_idx_inviter ON biz_referral (inviter_id, bound_at);
CREATE INDEX IF NOT EXISTS biz_distribution_commission_idx_level1 ON biz_distribution_commission (level1_id, status);
CREATE INDEX IF NOT EXISTS biz_distribution_commission_idx_level2 ON biz_distribution_commission (level2_id, status);
CREATE INDEX IF NOT EXISTS biz_wallet_flow_idx_user_time ON biz_wallet_flow (user_id, created_at);
CREATE INDEX IF NOT EXISTS biz_withdraw_idx_user_status ON biz_withdraw (user_id, status);
CREATE INDEX IF NOT EXISTS biz_withdraw_idx_status_time ON biz_withdraw (status, applied_at);
CREATE INDEX IF NOT EXISTS biz_recycle_demand_idx_school_status ON biz_recycle_demand (school_id, status);
CREATE INDEX IF NOT EXISTS biz_recycle_demand_idx_publisher ON biz_recycle_demand (publisher_id);
CREATE INDEX IF NOT EXISTS biz_recycle_order_idx_seller ON biz_recycle_order (seller_id, status);
CREATE INDEX IF NOT EXISTS biz_recycle_order_idx_merchant ON biz_recycle_order (merchant_id, status);
CREATE INDEX IF NOT EXISTS biz_promo_note_idx_operator ON biz_promo_note (operator_id, status);
CREATE INDEX IF NOT EXISTS biz_promo_note_idx_status ON biz_promo_note (status, created_at);
CREATE INDEX IF NOT EXISTS biz_want_demand_idx_school_status ON biz_want_demand (school_id, status);
CREATE INDEX IF NOT EXISTS biz_want_demand_idx_buyer ON biz_want_demand (buyer_id, status);
CREATE INDEX IF NOT EXISTS biz_want_demand_idx_isbn ON biz_want_demand (isbn);
CREATE INDEX IF NOT EXISTS biz_want_demand_idx_expire ON biz_want_demand (status, expire_at);
ALTER TABLE biz_want_demand ADD COLUMN IF NOT EXISTS boost_until DATETIME NULL;
CREATE INDEX IF NOT EXISTS biz_want_demand_idx_want_boost ON biz_want_demand (status, boost_until);
CREATE INDEX IF NOT EXISTS biz_want_reply_idx_demand ON biz_want_reply (demand_id, status);
CREATE INDEX IF NOT EXISTS biz_listing_boost_idx_listing ON biz_listing_boost (listing_id, status);
CREATE INDEX IF NOT EXISTS biz_listing_boost_idx_seller ON biz_listing_boost (seller_id, expire_at);
CREATE INDEX IF NOT EXISTS sys_content_audit_idx_status_time ON sys_content_audit (status, created_at);
CREATE INDEX IF NOT EXISTS sys_content_audit_idx_biz ON sys_content_audit (biz_type, biz_id);
CREATE INDEX IF NOT EXISTS sys_user_ban_idx_user ON sys_user_ban (user_id, status);
CREATE INDEX IF NOT EXISTS sys_user_ban_idx_operator ON sys_user_ban (operator_id);
CREATE INDEX IF NOT EXISTS biz_want_image_idx_demand ON biz_want_image (demand_id, sort_no);
CREATE INDEX IF NOT EXISTS sys_academic_apply_idx_user ON sys_academic_apply (user_id, status);
CREATE INDEX IF NOT EXISTS sys_academic_apply_idx_status_time ON sys_academic_apply (status, created_at);
CREATE INDEX IF NOT EXISTS biz_channel_idx_channel_type ON biz_channel (type, sort_no);
CREATE INDEX IF NOT EXISTS biz_channel_post_idx_channel_status_created ON biz_channel_post (channel_id, status, created_at);
CREATE INDEX IF NOT EXISTS biz_channel_post_idx_status_created ON biz_channel_post (status, created_at);
CREATE INDEX IF NOT EXISTS biz_channel_post_idx_author ON biz_channel_post (author_id, created_at);
CREATE INDEX IF NOT EXISTS biz_channel_follow_idx_channel ON biz_channel_follow (channel_id);
CREATE INDEX IF NOT EXISTS biz_channel_post_like_idx_user ON biz_channel_post_like (user_id);
CREATE INDEX IF NOT EXISTS biz_channel_post_comment_idx_comment_post ON biz_channel_post_comment (post_id, parent_id, created_at);
CREATE INDEX IF NOT EXISTS biz_channel_post_comment_idx_comment_parent ON biz_channel_post_comment (parent_id, created_at);
CREATE INDEX IF NOT EXISTS biz_channel_post_comment_like_idx_comment_like_user ON biz_channel_post_comment_like (user_id);
CREATE INDEX IF NOT EXISTS biz_channel_post_comment_hide_idx_comment_hide_user ON biz_channel_post_comment_hide (user_id);
