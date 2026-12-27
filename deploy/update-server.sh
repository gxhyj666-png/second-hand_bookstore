#!/usr/bin/env bash
# 服务器端更新脚本：由 tools/update-server.ps1 上传并执行，也可以在服务器上手工跑。
#   bash /opt/update-server.sh             # 保留现有数据，做增量迁移
#   bash /opt/update-server.sh --fresh     # 删库重建（演示数据回到种子状态）
# 最后一行固定输出 RESULT=true|false CODE=... MSG=...
set -uo pipefail

REPO_DIR="${REPO_DIR:-/opt/second-hand_bookstore}"
BUNDLE="${BUNDLE:-/opt/update.bundle}"
FRESH="no"
[ "${1:-}" = "--fresh" ] && FRESH="yes"

fail() {
  echo "RESULT=false CODE=$1 MSG=$2"
  exit 1
}
ok() { echo "RESULT=true CODE=OK MSG=$1"; exit 0; }

echo "[1/8] 检查 docker"
systemctl is-active --quiet docker || systemctl start docker >/dev/null 2>&1
systemctl is-active --quiet docker || fail E_DOCKER "docker 没起来"
docker compose version >/dev/null 2>&1 || fail E_COMPOSE "docker compose 插件不可用"

echo "[2/8] 准备代码目录"
[ -f "$BUNDLE" ] || fail E_BUNDLE "服务器上找不到 $BUNDLE"
if [ ! -d "$REPO_DIR/.git" ]; then
  mkdir -p "$(dirname "$REPO_DIR")"
  git clone "$BUNDLE" "$REPO_DIR" >/dev/null 2>&1 || fail E_CLONE "从 bundle 克隆失败"
fi

echo "[3/8] 更新代码"
cd "$REPO_DIR" || fail E_CD "进不去 $REPO_DIR"
git fetch "$BUNDLE" 'refs/heads/*:refs/remotes/bundle/*' --force >/dev/null 2>&1 || fail E_GIT_FETCH "git fetch 失败"
git reset --hard bundle/main >/dev/null 2>&1 || fail E_GIT_RESET "git reset 失败"
COMMIT=$(git log --oneline -1 | cut -c1-7)

if [ -f /opt/server.env ]; then
  cp /opt/server.env "$REPO_DIR/.env"
  echo "      已写入 $REPO_DIR/.env（短信/实名等运行期开关）"
fi

echo "[4/8] 数据库"
if [ "$FRESH" = "yes" ]; then
  docker compose down -v >/dev/null 2>&1 || fail E_DB_DROP "清空数据卷失败"
fi
docker compose up -d mysql >/dev/null 2>&1 || fail E_DB_UP "mysql 启动失败"
for i in $(seq 1 40); do
  docker exec tl-mysql mysqladmin ping -uroot -proot --silent >/dev/null 2>&1 && break
  sleep 3
done
docker exec tl-mysql mysqladmin ping -uroot -proot --silent >/dev/null 2>&1 || fail E_DB_PING "mysql 没有就绪"

if [ "$FRESH" != "yes" ]; then
  docker exec -i tl-mysql mysql -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "数据库迁移失败"
CREATE TABLE IF NOT EXISTS sys_user_role (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  role VARCHAR(16) NOT NULL,
  source VARCHAR(32) DEFAULT 'UPGRADE',
  granted_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_role (user_id, role),
  KEY idx_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
SQL
  for pair in "biz_listing" "biz_orders"; do
    docker exec -i tl-mysql mysql -uroot -proot textbook_loop >/dev/null 2>&1 <<SQL || fail E_DB_INDEX "给 $pair 建索引失败"
SET @e := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema='textbook_loop' AND table_name='$pair' AND index_name='idx_merchant_status');
SET @s := IF(@e=0, 'CREATE INDEX idx_merchant_status ON $pair (merchant_id, status)', 'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
SQL
  done
  docker exec -i tl-mysql mysql -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "角色数据迁移失败"
UPDATE sys_user SET role='MERCHANT' WHERE merchant_id > 0 AND role IN ('STUDENT','LEADER');
UPDATE sys_upgrade_code SET status='REVOKED', remark='商户进阶码已停用'
  WHERE target_role='MERCHANT' AND status='UNUSED';
SQL
  # 教材分类：DDL 里的中文 DEFAULT 在容器初始化时按非 utf8mb4 客户端导入过，默认值成了乱码
  # （`å…¬å…±è¯¾`）；这里用 utf8mb4 连接重设默认值并修回历史乱码行（幂等）。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "教材分类默认值修复失败"
ALTER TABLE sys_textbook MODIFY COLUMN category VARCHAR(32) NOT NULL DEFAULT '通识' COMMENT '公共课/专业基础/专业核心/通识';
UPDATE sys_textbook SET category='通识' WHERE category NOT IN ('公共课','专业基础','专业核心','通识');
SQL
  # 运营拉新奖励（0.1 元/人）：新表 + 历史推广关系回填一人一条（幂等，唯一键兜住重复）
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "运营拉新奖励表迁移失败"
CREATE TABLE IF NOT EXISTS biz_promotion_reward (
  id BIGINT NOT NULL AUTO_INCREMENT,
  promoter_id BIGINT NOT NULL,
  invitee_id BIGINT NOT NULL,
  reward_type VARCHAR(16) NOT NULL DEFAULT 'SIGNUP',
  amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  settle_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_invitee_type (invitee_id, reward_type),
  KEY idx_promoter_status (promoter_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='运营拉新奖励';
INSERT IGNORE INTO biz_promotion_reward (promoter_id, invitee_id, reward_type, amount, status)
SELECT promoter_id, invitee_id, 'SIGNUP', 0.10, 'PENDING' FROM biz_promotion;
SQL
  # 套装书（v1.1）：biz_listing 增加 is_set / volume_count。MySQL 8 没有 ADD COLUMN IF NOT EXISTS，
  # 用 information_schema 判存在性后按需 ALTER（幂等）。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "套装书字段迁移失败"
SET @has_is_set := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'is_set');
SET @sql := IF(@has_is_set = 0,
  'ALTER TABLE biz_listing ADD COLUMN is_set TINYINT NOT NULL DEFAULT 0 COMMENT ''是否套装：0 单册 / 1 成套（整套按一件商品交易，不拆卖）''',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @has_volume := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'volume_count');
SET @sql2 := IF(@has_volume = 0,
  'ALTER TABLE biz_listing ADD COLUMN volume_count INT NOT NULL DEFAULT 1 COMMENT ''册数：单册固定 1，套装 2-50''',
  'SELECT 1');
PREPARE stmt2 FROM @sql2; EXECUTE stmt2; DEALLOCATE PREPARE stmt2;
SQL
  # 移动端跳转支付：支付宝手机网站支付链接约 1KB，biz_payment.pay_url 放宽到 1200（幂等）。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "支付链接字段扩容失败"
SET @pay_url_len := (SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_payment' AND COLUMN_NAME = 'pay_url');
SET @sql_pay_url := IF(@pay_url_len IS NOT NULL AND @pay_url_len < 1200,
  'ALTER TABLE biz_payment MODIFY COLUMN pay_url VARCHAR(1200) NOT NULL DEFAULT '''' COMMENT ''支付链接或二维码内容（预下单返回；支付宝手机网站支付链接约 1KB）''',
  'SELECT 1');
PREPARE stmt_pay FROM @sql_pay_url; EXECUTE stmt_pay; DEALLOCATE PREPARE stmt_pay;
SQL
  # 绑定交易账户：sys_user 增加微信 / 支付宝线下收款账号（平台不代收货款，只作渠道说明与默认偏好）。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "绑定交易账户字段迁移失败"
SET @has_pay_wechat := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'pay_wechat_account');
SET @sql_pay_wechat := IF(@has_pay_wechat = 0,
  'ALTER TABLE sys_user ADD COLUMN pay_wechat_account VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''绑定的微信收款账号（线下收款信息，平台不代收货款）''',
  'SELECT 1');
PREPARE stmt_pay_wechat FROM @sql_pay_wechat; EXECUTE stmt_pay_wechat; DEALLOCATE PREPARE stmt_pay_wechat;
SET @has_pay_alipay := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'pay_alipay_account');
SET @sql_pay_alipay := IF(@has_pay_alipay = 0,
  'ALTER TABLE sys_user ADD COLUMN pay_alipay_account VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''绑定的支付宝收款账号（线下收款信息，平台不代收货款）''',
  'SELECT 1');
PREPARE stmt_pay_alipay FROM @sql_pay_alipay; EXECUTE stmt_pay_alipay; DEALLOCATE PREPARE stmt_pay_alipay;
SQL
  # 发布/编辑表单的选填书籍信息：biz_listing 增加副标题/版次/出版日期/ISBN-10/分类/内容简介。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "书籍补充信息字段迁移失败"
SET @has_book_subtitle := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'book_subtitle');
SET @sql_book_subtitle := IF(@has_book_subtitle = 0,
  'ALTER TABLE biz_listing ADD COLUMN book_subtitle VARCHAR(128) NOT NULL DEFAULT '''' COMMENT ''书籍副标题（选填）''',
  'SELECT 1');
PREPARE stmt_book_subtitle FROM @sql_book_subtitle; EXECUTE stmt_book_subtitle; DEALLOCATE PREPARE stmt_book_subtitle;
SET @has_book_edition := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'book_edition');
SET @sql_book_edition := IF(@has_book_edition = 0,
  'ALTER TABLE biz_listing ADD COLUMN book_edition VARCHAR(32) NOT NULL DEFAULT '''' COMMENT ''版次（选填）''',
  'SELECT 1');
PREPARE stmt_book_edition FROM @sql_book_edition; EXECUTE stmt_book_edition; DEALLOCATE PREPARE stmt_book_edition;
SET @has_book_pub_date := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'book_pub_date');
SET @sql_book_pub_date := IF(@has_book_pub_date = 0,
  'ALTER TABLE biz_listing ADD COLUMN book_pub_date VARCHAR(32) NOT NULL DEFAULT '''' COMMENT ''出版日期（选填）''',
  'SELECT 1');
PREPARE stmt_book_pub_date FROM @sql_book_pub_date; EXECUTE stmt_book_pub_date; DEALLOCATE PREPARE stmt_book_pub_date;
SET @has_book_isbn10 := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'book_isbn10');
SET @sql_book_isbn10 := IF(@has_book_isbn10 = 0,
  'ALTER TABLE biz_listing ADD COLUMN book_isbn10 VARCHAR(10) NOT NULL DEFAULT '''' COMMENT ''ISBN-10（选填）''',
  'SELECT 1');
PREPARE stmt_book_isbn10 FROM @sql_book_isbn10; EXECUTE stmt_book_isbn10; DEALLOCATE PREPARE stmt_book_isbn10;
SET @has_book_category := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'book_category');
SET @sql_book_category := IF(@has_book_category = 0,
  'ALTER TABLE biz_listing ADD COLUMN book_category VARCHAR(32) NOT NULL DEFAULT '''' COMMENT ''分类（选填）''',
  'SELECT 1');
PREPARE stmt_book_category FROM @sql_book_category; EXECUTE stmt_book_category; DEALLOCATE PREPARE stmt_book_category;
SET @has_book_gist := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'book_gist');
SET @sql_book_gist := IF(@has_book_gist = 0,
  'ALTER TABLE biz_listing ADD COLUMN book_gist VARCHAR(1000) NOT NULL DEFAULT '''' COMMENT ''内容简介（选填）''',
  'SELECT 1');
PREPARE stmt_book_gist FROM @sql_book_gist; EXECUTE stmt_book_gist; DEALLOCATE PREPARE stmt_book_gist;
SQL
  # 货款收款确认：卖家在待核销阶段发起收款、买卖双方各自确认已结清（平台不代收货款）。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "货款收款字段迁移失败"
SET @has_pay_wechat_qr := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'pay_wechat_qr');
SET @sql_pay_wechat_qr := IF(@has_pay_wechat_qr = 0,
  'ALTER TABLE sys_user ADD COLUMN pay_wechat_qr VARCHAR(255) NOT NULL DEFAULT '''' COMMENT ''微信收款码图片（卖家上传，买家可扫码/长按识别付款）''',
  'SELECT 1');
PREPARE stmt_pay_wechat_qr FROM @sql_pay_wechat_qr; EXECUTE stmt_pay_wechat_qr; DEALLOCATE PREPARE stmt_pay_wechat_qr;
SET @has_pay_alipay_qr := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'pay_alipay_qr');
SET @sql_pay_alipay_qr := IF(@has_pay_alipay_qr = 0,
  'ALTER TABLE sys_user ADD COLUMN pay_alipay_qr VARCHAR(255) NOT NULL DEFAULT '''' COMMENT ''支付宝收款码图片（卖家上传）''',
  'SELECT 1');
PREPARE stmt_pay_alipay_qr FROM @sql_pay_alipay_qr; EXECUTE stmt_pay_alipay_qr; DEALLOCATE PREPARE stmt_pay_alipay_qr;
SET @has_collect_started := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'collect_started_at');
SET @sql_collect_started := IF(@has_collect_started = 0,
  'ALTER TABLE biz_orders ADD COLUMN collect_started_at DATETIME NULL COMMENT ''卖家发起货款收款时间（WAIT_VERIFY）''',
  'SELECT 1');
PREPARE stmt_collect_started FROM @sql_collect_started; EXECUTE stmt_collect_started; DEALLOCATE PREPARE stmt_collect_started;
SET @has_collect_channel := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'collect_channel');
SET @sql_collect_channel := IF(@has_collect_channel = 0,
  'ALTER TABLE biz_orders ADD COLUMN collect_channel VARCHAR(16) NOT NULL DEFAULT '''' COMMENT ''卖家发起收款时选择的渠道 WECHAT/ALIPAY''',
  'SELECT 1');
PREPARE stmt_collect_channel FROM @sql_collect_channel; EXECUTE stmt_collect_channel; DEALLOCATE PREPARE stmt_collect_channel;
SET @has_collect_buyer := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'collect_buyer_at');
SET @sql_collect_buyer := IF(@has_collect_buyer = 0,
  'ALTER TABLE biz_orders ADD COLUMN collect_buyer_at DATETIME NULL COMMENT ''买家确认已付款时间''',
  'SELECT 1');
PREPARE stmt_collect_buyer FROM @sql_collect_buyer; EXECUTE stmt_collect_buyer; DEALLOCATE PREPARE stmt_collect_buyer;
SET @has_collect_seller := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'collect_seller_at');
SET @sql_collect_seller := IF(@has_collect_seller = 0,
  'ALTER TABLE biz_orders ADD COLUMN collect_seller_at DATETIME NULL COMMENT ''卖家确认已收款时间''',
  'SELECT 1');
PREPARE stmt_collect_seller FROM @sql_collect_seller; EXECUTE stmt_collect_seller; DEALLOCATE PREPARE stmt_collect_seller;
SQL
  # 卖家「我的取书点」：biz_pickup_point 增加 owner_id（0=学校/平台自提点，>0=卖家个人取书点）。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "取书点归属字段迁移失败"
SET @has_owner := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_pickup_point' AND COLUMN_NAME = 'owner_id');
SET @sql_owner := IF(@has_owner = 0,
  'ALTER TABLE biz_pickup_point ADD COLUMN owner_id BIGINT NOT NULL DEFAULT 0 COMMENT ''添加者用户ID；0=学校/平台自提点''',
  'SELECT 1');
PREPARE stmt_owner FROM @sql_owner; EXECUTE stmt_owner; DEALLOCATE PREPARE stmt_owner;
SET @has_owner_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_pickup_point' AND INDEX_NAME = 'idx_owner');
SET @sql_owner_idx := IF(@has_owner_idx = 0,
  'CREATE INDEX idx_owner ON biz_pickup_point(owner_id, status)',
  'SELECT 1');
PREPARE stmt_owner_idx FROM @sql_owner_idx; EXECUTE stmt_owner_idx; DEALLOCATE PREPARE stmt_owner_idx;
SQL
  # 商业化 v1.2：订单增加服务费与确认流程字段，新增支付流水表。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "支付与订单流程迁移失败"
SET @has_fee_status := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'fee_status');
SET @sql3 := IF(@has_fee_status = 0,
  'ALTER TABLE biz_orders ADD COLUMN fee_status VARCHAR(16) NOT NULL DEFAULT ''UNPAID'' COMMENT ''平台服务费状态：UNPAID/PAID/REFUNDED''',
  'SELECT 1');
PREPARE stmt3 FROM @sql3; EXECUTE stmt3; DEALLOCATE PREPARE stmt3;
SET @has_fee_paid := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'fee_paid_at');
SET @sql4 := IF(@has_fee_paid = 0,
  'ALTER TABLE biz_orders ADD COLUMN fee_paid_at DATETIME NULL COMMENT ''服务费支付时间''',
  'SELECT 1');
PREPARE stmt4 FROM @sql4; EXECUTE stmt4; DEALLOCATE PREPARE stmt4;
SET @has_deadline := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'confirm_deadline');
SET @sql5 := IF(@has_deadline = 0,
  'ALTER TABLE biz_orders ADD COLUMN confirm_deadline DATETIME NULL COMMENT ''卖家确认截止时间（下单后 10 分钟）''',
  'SELECT 1');
PREPARE stmt5 FROM @sql5; EXECUTE stmt5; DEALLOCATE PREPARE stmt5;
SET @has_meet_change := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_orders' AND COLUMN_NAME = 'meet_change_count');
SET @sql6 := IF(@has_meet_change = 0,
  'ALTER TABLE biz_orders ADD COLUMN meet_change_count INT NOT NULL DEFAULT 0 COMMENT ''卖家修改地点时间次数（只允许 1 次）''',
  'SELECT 1');
PREPARE stmt6 FROM @sql6; EXECUTE stmt6; DEALLOCATE PREPARE stmt6;
CREATE TABLE IF NOT EXISTS biz_payment (
  id BIGINT NOT NULL AUTO_INCREMENT,
  pay_no VARCHAR(40) NOT NULL COMMENT '平台支付流水号',
  order_id BIGINT NOT NULL,
  order_no VARCHAR(32) NOT NULL,
  user_id BIGINT NOT NULL COMMENT '付款方（卖家付服务费）',
  scene VARCHAR(16) NOT NULL DEFAULT 'ORDER_FEE' COMMENT 'ORDER_FEE 服务费 / REFUND 退款',
  channel VARCHAR(16) NOT NULL DEFAULT 'MOCK' COMMENT 'WECHAT / ALIPAY / MOCK',
  amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  status VARCHAR(16) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED / PAID / FAILED / REFUNDED',
  trade_no VARCHAR(64) NOT NULL DEFAULT '',
  pay_url VARCHAR(1200) NOT NULL DEFAULT '',
  paid_at DATETIME NULL,
  refunded_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pay_no (pay_no),
  KEY idx_order_scene (order_no, scene),
  KEY idx_user_status (user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付流水';
SET @has_pay_deleted := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_payment' AND COLUMN_NAME = 'deleted');
SET @sql7 := IF(@has_pay_deleted = 0,
  'ALTER TABLE biz_payment ADD COLUMN deleted TINYINT NOT NULL DEFAULT 0',
  'SELECT 1');
PREPARE stmt7 FROM @sql7; EXECUTE stmt7; DEALLOCATE PREPARE stmt7;
SQL
  # P1 多校：sys_school 补区县/坐标/批次/层次/标签，新增院系专业字典，biz_listing 补 school_id。
  docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "多校字段迁移失败"
SET @has_district := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_school' AND COLUMN_NAME = 'district');
SET @sql8 := IF(@has_district = 0,
  'ALTER TABLE sys_school ADD COLUMN district VARCHAR(32) NOT NULL DEFAULT '''' COMMENT ''所在区县（多校距离排序展示用）''',
  'SELECT 1');
PREPARE stmt8 FROM @sql8; EXECUTE stmt8; DEALLOCATE PREPARE stmt8;
SET @has_lat := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_school' AND COLUMN_NAME = 'latitude');
SET @sql9 := IF(@has_lat = 0,
  'ALTER TABLE sys_school ADD COLUMN latitude DECIMAL(10,7) NOT NULL DEFAULT 0 COMMENT ''纬度（GCJ-02，与前端定位同一坐标系）''',
  'SELECT 1');
PREPARE stmt9 FROM @sql9; EXECUTE stmt9; DEALLOCATE PREPARE stmt9;
SET @has_lng := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_school' AND COLUMN_NAME = 'longitude');
SET @sql10 := IF(@has_lng = 0,
  'ALTER TABLE sys_school ADD COLUMN longitude DECIMAL(10,7) NOT NULL DEFAULT 0 COMMENT ''经度（GCJ-02）''',
  'SELECT 1');
PREPARE stmt10 FROM @sql10; EXECUTE stmt10; DEALLOCATE PREPARE stmt10;
SET @has_batch := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_school' AND COLUMN_NAME = 'batch');
SET @sql11 := IF(@has_batch = 0,
  'ALTER TABLE sys_school ADD COLUMN batch VARCHAR(16) NOT NULL DEFAULT '''' COMMENT ''招生批次：本科一批/本科二批/专科批''',
  'SELECT 1');
PREPARE stmt11 FROM @sql11; EXECUTE stmt11; DEALLOCATE PREPARE stmt11;
SET @has_level := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_school' AND COLUMN_NAME = 'level');
SET @sql12 := IF(@has_level = 0,
  'ALTER TABLE sys_school ADD COLUMN level VARCHAR(16) NOT NULL DEFAULT ''UNDERGRADUATE'' COMMENT ''办学层次 UNDERGRADUATE/JUNIOR''',
  'SELECT 1');
PREPARE stmt12 FROM @sql12; EXECUTE stmt12; DEALLOCATE PREPARE stmt12;
SET @has_tags := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_school' AND COLUMN_NAME = 'tags');
SET @sql13 := IF(@has_tags = 0,
  'ALTER TABLE sys_school ADD COLUMN tags VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''学校标签，逗号分隔 985/211/双一流''',
  'SELECT 1');
PREPARE stmt13 FROM @sql13; EXECUTE stmt13; DEALLOCATE PREPARE stmt13;
CREATE TABLE IF NOT EXISTS sys_school_college (
  id BIGINT NOT NULL AUTO_INCREMENT,
  school_id BIGINT NOT NULL COMMENT '学校 ID',
  name VARCHAR(64) NOT NULL COMMENT '二级学院名称',
  sort_no INT NOT NULL DEFAULT 0 COMMENT '排序号（越小越靠前）',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_school (school_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学校二级学院';
CREATE TABLE IF NOT EXISTS sys_school_major (
  id BIGINT NOT NULL AUTO_INCREMENT,
  school_id BIGINT NOT NULL COMMENT '学校 ID（冗余，便于按校一次取全）',
  college_id BIGINT NOT NULL COMMENT '所属二级学院 ID',
  name VARCHAR(64) NOT NULL COMMENT '专业名称',
  sort_no INT NOT NULL DEFAULT 0 COMMENT '排序号',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_school (school_id, sort_no),
  KEY idx_college (college_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学校专业';
SET @has_listing_school := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND COLUMN_NAME = 'school_id');
SET @sql14 := IF(@has_listing_school = 0,
  'ALTER TABLE biz_listing ADD COLUMN school_id BIGINT NOT NULL DEFAULT 0 COMMENT ''所属学校（多校检索过滤，成交按校统计）''',
  'SELECT 1');
PREPARE stmt14 FROM @sql14; EXECUTE stmt14; DEALLOCATE PREPARE stmt14;
SET @has_listing_school_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_listing' AND INDEX_NAME = 'idx_school_status');
SET @sql15 := IF(@has_listing_school_idx = 0,
  'ALTER TABLE biz_listing ADD KEY idx_school_status (school_id, status)',
  'SELECT 1');
PREPARE stmt15 FROM @sql15; EXECUTE stmt15; DEALLOCATE PREPARE stmt15;
UPDATE biz_listing l
  LEFT JOIN sys_course c ON c.id = l.course_id
  LEFT JOIN sys_user u ON u.id = l.seller_id
SET l.school_id = COALESCE(NULLIF(c.school_id, 0), NULLIF(u.school_id, 0), 1)
WHERE l.school_id = 0;

-- P2（v1.4）：会员 / 两级分销 / 提现 / 收书 / 推广手记
SET @has_referral_code := (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'referral_code');
SET @sql16 := IF(@has_referral_code = 0,
  'ALTER TABLE sys_user ADD COLUMN referral_code VARCHAR(16) NULL COMMENT ''我的分销码（他人下单时我拿一级提成）''',
  'SELECT 1');
PREPARE stmt16 FROM @sql16; EXECUTE stmt16; DEALLOCATE PREPARE stmt16;
SET @has_referral_code_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND INDEX_NAME = 'uk_referral_code');
SET @sql17 := IF(@has_referral_code_idx = 0,
  'ALTER TABLE sys_user ADD UNIQUE KEY uk_referral_code (referral_code)',
  'SELECT 1');
PREPARE stmt17 FROM @sql17; EXECUTE stmt17; DEALLOCATE PREPARE stmt17;
CREATE TABLE IF NOT EXISTS biz_merchant_membership (
  id BIGINT NOT NULL AUTO_INCREMENT,
  merchant_id BIGINT NOT NULL COMMENT '商户 ID',
  user_id BIGINT NOT NULL COMMENT '商户账号用户 ID',
  level VARCHAR(16) NOT NULL DEFAULT 'PRO' COMMENT '会员等级 PRO',
  months INT NOT NULL DEFAULT 1 COMMENT '购买月数',
  amount DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '实付金额',
  free_quota INT NOT NULL DEFAULT 100 COMMENT '免服务费本数',
  used_quota INT NOT NULL DEFAULT 0 COMMENT '已用本数',
  start_at DATETIME NOT NULL COMMENT '生效时间',
  expire_at DATETIME NOT NULL COMMENT '到期时间',
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/EXPIRED',
  pay_no VARCHAR(64) NOT NULL DEFAULT '' COMMENT '支付流水号',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_merchant_status (merchant_id, status),
  KEY idx_expire (expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商户会员';
CREATE TABLE IF NOT EXISTS biz_referral (
  id BIGINT NOT NULL AUTO_INCREMENT,
  inviter_id BIGINT NOT NULL COMMENT '邀请人',
  invitee_id BIGINT NOT NULL COMMENT '被邀请人',
  code VARCHAR(16) NOT NULL DEFAULT '' COMMENT '绑定时使用的邀请码',
  bound_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_invitee (invitee_id),
  KEY idx_inviter (inviter_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分销绑定关系（只绑一次）';
CREATE TABLE IF NOT EXISTS biz_distribution_commission (
  id BIGINT NOT NULL AUTO_INCREMENT,
  order_id BIGINT NOT NULL COMMENT '订单 ID',
  order_no VARCHAR(40) NOT NULL DEFAULT '' COMMENT '订单号',
  order_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '成交价',
  level1_id BIGINT NOT NULL DEFAULT 0 COMMENT '一级分销人',
  level1_rate DECIMAL(6,4) NOT NULL DEFAULT 0.0100 COMMENT '一级比例',
  level1_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '一级金额',
  level2_id BIGINT NOT NULL DEFAULT 0 COMMENT '二级分销人',
  level2_rate DECIMAL(6,4) NOT NULL DEFAULT 0.0050 COMMENT '二级比例',
  level2_amount DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '二级金额',
  status VARCHAR(16) NOT NULL DEFAULT 'SETTLED' COMMENT 'SETTLED/CANCELLED',
  settle_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order (order_id),
  KEY idx_level1 (level1_id, status),
  KEY idx_level2 (level2_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分销提成（一单一结）';
CREATE TABLE IF NOT EXISTS biz_wallet (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  balance DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '余额（含冻结）',
  frozen DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '冻结中（提现审核中）',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户钱包';
CREATE TABLE IF NOT EXISTS biz_wallet_flow (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  type VARCHAR(32) NOT NULL COMMENT 'DISTRIBUTION/COMMISSION/REWARD/WITHDRAW_*',
  amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  balance_after DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  ref_type VARCHAR(32) NOT NULL DEFAULT '',
  ref_id BIGINT NOT NULL DEFAULT 0,
  remark VARCHAR(255) NOT NULL DEFAULT '',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='钱包流水';
CREATE TABLE IF NOT EXISTS biz_withdraw (
  id BIGINT NOT NULL AUTO_INCREMENT,
  withdraw_no VARCHAR(48) NOT NULL,
  user_id BIGINT NOT NULL,
  amount DECIMAL(10,2) NOT NULL,
  account_type VARCHAR(16) NOT NULL DEFAULT 'ALIPAY' COMMENT 'ALIPAY/WECHAT/BANK',
  account_name VARCHAR(64) NOT NULL DEFAULT '',
  account_no VARCHAR(128) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/REJECTED',
  remark VARCHAR(255) NOT NULL DEFAULT '',
  applied_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  paid_at DATETIME NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_withdraw_no (withdraw_no),
  KEY idx_user_status (user_id, status),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提现申请';
CREATE TABLE IF NOT EXISTS biz_recycle_demand (
  id BIGINT NOT NULL AUTO_INCREMENT,
  publisher_id BIGINT NOT NULL,
  merchant_id BIGINT NOT NULL DEFAULT 0,
  school_id BIGINT NOT NULL DEFAULT 0,
  textbook_id BIGINT NOT NULL DEFAULT 0,
  title VARCHAR(120) NOT NULL,
  condition_level VARCHAR(16) NOT NULL DEFAULT 'GOOD',
  price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  quota INT NOT NULL DEFAULT 10,
  taken INT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
  remark VARCHAR(255) NOT NULL DEFAULT '',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_school_status (school_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收书需求';
CREATE TABLE IF NOT EXISTS biz_recycle_order (
  id BIGINT NOT NULL AUTO_INCREMENT,
  demand_id BIGINT NOT NULL,
  seller_id BIGINT NOT NULL,
  merchant_id BIGINT NOT NULL DEFAULT 0,
  title VARCHAR(120) NOT NULL DEFAULT '',
  price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/COMPLETED/CANCELLED',
  meet_place VARCHAR(120) NOT NULL DEFAULT '',
  remark VARCHAR(255) NOT NULL DEFAULT '',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  completed_at DATETIME NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_demand_seller (demand_id, seller_id),
  KEY idx_seller (seller_id, status),
  KEY idx_merchant (merchant_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收书报名单';
CREATE TABLE IF NOT EXISTS biz_promo_note (
  id BIGINT NOT NULL AUTO_INCREMENT,
  operator_id BIGINT NOT NULL,
  title VARCHAR(120) NOT NULL,
  content VARCHAR(2000) NOT NULL DEFAULT '',
  cover_url VARCHAR(255) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  reject_reason VARCHAR(255) NOT NULL DEFAULT '',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_operator (operator_id),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='运营推广手记';
-- P3：求购 / 加急 / 内容审核 / 封禁
CREATE TABLE IF NOT EXISTS biz_want_demand (
  id BIGINT NOT NULL AUTO_INCREMENT,
  buyer_id BIGINT NOT NULL,
  school_id BIGINT NOT NULL DEFAULT 0,
  textbook_id BIGINT NOT NULL DEFAULT 0,
  isbn VARCHAR(20) NOT NULL DEFAULT '' COMMENT '求购 ISBN',
  title VARCHAR(128) NOT NULL,
  price_min DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  price_max DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  quantity INT NOT NULL DEFAULT 1,
  condition_level VARCHAR(16) NOT NULL DEFAULT 'GOOD' COMMENT '期望成色',
  video_url VARCHAR(255) NOT NULL DEFAULT '' COMMENT '求购展示视频',
  status VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT 'PENDING_PAY/OPEN/MATCHED/CLOSED',
  note VARCHAR(300) NOT NULL DEFAULT '',
  expire_at DATETIME NULL COMMENT '截止时间',
  remind_at DATETIME NULL COMMENT '到期提醒时间',
  reminded TINYINT NOT NULL DEFAULT 0 COMMENT '是否已提醒',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_school_status (school_id, status),
  KEY idx_buyer (buyer_id, status),
  KEY idx_isbn (isbn),
  KEY idx_expire (status, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='求购需求';
CREATE TABLE IF NOT EXISTS biz_want_reply (
  id BIGINT NOT NULL AUTO_INCREMENT,
  demand_id BIGINT NOT NULL,
  seller_id BIGINT NOT NULL,
  price DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  message VARCHAR(200) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/REJECTED',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_demand_seller (demand_id, seller_id),
  KEY idx_demand (demand_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='求购应征';
CREATE TABLE IF NOT EXISTS biz_listing_boost (
  id BIGINT NOT NULL AUTO_INCREMENT,
  listing_id BIGINT NOT NULL,
  seller_id BIGINT NOT NULL,
  days INT NOT NULL DEFAULT 3,
  amount DECIMAL(10,2) NOT NULL DEFAULT 0.00,
  pay_no VARCHAR(40) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  start_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  expire_at DATETIME NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_listing (listing_id, status),
  KEY idx_seller (seller_id, expire_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品加急';
CREATE TABLE IF NOT EXISTS sys_content_audit (
  id BIGINT NOT NULL AUTO_INCREMENT,
  biz_type VARCHAR(16) NOT NULL,
  biz_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL DEFAULT 0,
  content VARCHAR(500) NOT NULL DEFAULT '',
  risk_level VARCHAR(16) NOT NULL DEFAULT 'LOW',
  reason VARCHAR(200) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL DEFAULT 'PASS',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_status_time (status, created_at),
  KEY idx_biz (biz_type, biz_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内容审核';
CREATE TABLE IF NOT EXISTS sys_user_ban (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  operator_id BIGINT NOT NULL,
  reason VARCHAR(200) NOT NULL DEFAULT '',
  days INT NOT NULL DEFAULT 0,
  start_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  end_at DATETIME NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_user (user_id, status),
  KEY idx_operator (operator_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户封禁';
SQL
fi

# P3 给商品加置顶到期列（幂等，MySQL 8 没有 ADD COLUMN IF NOT EXISTS）
BOOST_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_listing' and COLUMN_NAME='boost_until'" 2>/dev/null)
if [ "$BOOST_COL" = "0" ]; then
  docker exec tl-mysql mysql -uroot -proot textbook_loop -e "ALTER TABLE biz_listing ADD COLUMN boost_until DATETIME NULL COMMENT '加急置顶到期时间' AFTER published_at, ADD KEY idx_boost (boost_until, status)" 2>/dev/null \
    || fail E_SCHEMA "biz_listing 增加 boost_until 失败"
fi

# v1.5.1 求购多图与付费发布：新增求购图片表（幂等，老库直接补建）
docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "求购图片表迁移失败"
CREATE TABLE IF NOT EXISTS biz_want_image (
  id BIGINT NOT NULL AUTO_INCREMENT,
  demand_id BIGINT NOT NULL,
  url VARCHAR(255) NOT NULL DEFAULT '',
  sort_no INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_demand (demand_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='求购图片';
SQL

# v1.7 求购升级：补 ISBN / 成色 / 视频 / 截止时间 / 提醒（幂等，MySQL 8 无 ADD COLUMN IF NOT EXISTS）
WANT_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_want_demand' and COLUMN_NAME='isbn'" 2>/dev/null)
if [ "$WANT_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE biz_want_demand
      ADD COLUMN isbn VARCHAR(20) NOT NULL DEFAULT '' COMMENT '求购 ISBN' AFTER textbook_id,
      ADD COLUMN condition_level VARCHAR(16) NOT NULL DEFAULT 'GOOD' COMMENT '期望成色' AFTER quantity,
      ADD COLUMN video_url VARCHAR(255) NOT NULL DEFAULT '' COMMENT '求购展示视频' AFTER condition_level,
      ADD COLUMN expire_at DATETIME NULL COMMENT '截止时间' AFTER note,
      ADD COLUMN remind_at DATETIME NULL COMMENT '到期提醒时间' AFTER expire_at,
      ADD COLUMN reminded TINYINT NOT NULL DEFAULT 0 COMMENT '是否已提醒' AFTER remind_at" 2>/dev/null \
    || fail E_SCHEMA "biz_want_demand 增加 v1.7 列失败"
fi
WANT_ISBN_IDX=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.STATISTICS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_want_demand' and INDEX_NAME='idx_isbn'" 2>/dev/null)
if [ "$WANT_ISBN_IDX" = "0" ]; then
  docker exec tl-mysql mysql -uroot -proot textbook_loop -e "ALTER TABLE biz_want_demand ADD KEY idx_isbn (isbn)" 2>/dev/null \
    || fail E_SCHEMA "biz_want_demand 增加 idx_isbn 失败"
fi
WANT_EXPIRE_IDX=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.STATISTICS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_want_demand' and INDEX_NAME='idx_expire'" 2>/dev/null)
if [ "$WANT_EXPIRE_IDX" = "0" ]; then
  docker exec tl-mysql mysql -uroot -proot textbook_loop -e "ALTER TABLE biz_want_demand ADD KEY idx_expire (status, expire_at)" 2>/dev/null \
    || fail E_SCHEMA "biz_want_demand 增加 idx_expire 失败"
fi

# 售后仅退款：biz_refund 补卖家拒绝原因列（幂等）
REFUND_REJECT_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_refund' and COLUMN_NAME='reject_reason'" 2>/dev/null)
if [ "$REFUND_REJECT_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE biz_refund
      ADD COLUMN reject_reason VARCHAR(255) NOT NULL DEFAULT '' COMMENT '卖家拒绝退款时填写的原因（买家可见）' AFTER platform_remark" 2>/dev/null \
    || fail E_SCHEMA "biz_refund 增加 reject_reason 失败"
fi

# 回填商户归属：商户账号在个体端发布的商品/订单历史上 merchant_id 为 0（幂等）
docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
  UPDATE biz_listing l JOIN sys_user u ON u.id = l.seller_id
    SET l.merchant_id = u.merchant_id
    WHERE (l.merchant_id IS NULL OR l.merchant_id = 0) AND u.merchant_id > 0;
  UPDATE biz_orders o JOIN sys_user u ON u.id = o.seller_id
    SET o.merchant_id = u.merchant_id
    WHERE (o.merchant_id IS NULL OR o.merchant_id = 0) AND u.merchant_id > 0;" 2>/dev/null \
  || fail E_DB_MIGRATE "回填商户归属失败"

# v1.8 交易闭环：商品补取书地点时间，订单补买家签到与双方确认（幂等，MySQL 8 无 ADD COLUMN IF NOT EXISTS）
PICKUP_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_listing' and COLUMN_NAME='pickup_place'" 2>/dev/null)
if [ "$PICKUP_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE biz_listing
      ADD COLUMN pickup_place VARCHAR(128) NOT NULL DEFAULT '' COMMENT '取书地点（v1.8 发布/编辑必填）' AFTER dorm,
      ADD COLUMN pickup_time DATETIME NULL COMMENT '取书时间（v1.8 发布/编辑必填）' AFTER pickup_place" 2>/dev/null \
    || fail E_SCHEMA "biz_listing 增加 v1.8 列失败"
fi
SIGN_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_orders' and COLUMN_NAME='buyer_sign_photo'" 2>/dev/null)
if [ "$SIGN_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE biz_orders
      ADD COLUMN buyer_sign_photo VARCHAR(255) NOT NULL DEFAULT '' COMMENT '买家到场签到照' AFTER sign_at,
      ADD COLUMN buyer_sign_at DATETIME NULL COMMENT '买家签到时间' AFTER buyer_sign_photo,
      ADD COLUMN sign_distance_m INT NULL COMMENT '买家签到点与约定地点距离（米）' AFTER buyer_sign_at,
      ADD COLUMN buyer_done_at DATETIME NULL COMMENT '买家确认完成时间' AFTER sign_distance_m,
      ADD COLUMN seller_done_at DATETIME NULL COMMENT '卖家确认完成时间' AFTER buyer_done_at,
      ADD COLUMN auto_complete_at DATETIME NULL COMMENT '核销后 24 小时自动完成时间' AFTER seller_done_at" 2>/dev/null \
    || fail E_SCHEMA "biz_orders 增加 v1.8 列失败"
fi

# v1.4：新增 sys_category / sys_grade 表，补学校/用户/求购/私信/推广增量列（幂等）
docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "v1.4 新表迁移失败"
CREATE TABLE IF NOT EXISTS sys_category (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(32) NOT NULL,
  sort INT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sort (sort)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='图书类别';
CREATE TABLE IF NOT EXISTS sys_grade (
  id BIGINT NOT NULL AUTO_INCREMENT,
  school_id BIGINT NOT NULL DEFAULT 0,
  name VARCHAR(32) NOT NULL,
  sort INT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_school (school_id, sort)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='年级';
SQL

V14_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='sys_school' and COLUMN_NAME='intro'" 2>/dev/null)
if [ "$V14_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE sys_school
      ADD COLUMN intro VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '学校介绍' AFTER student_num,
      ADD COLUMN president VARCHAR(64) NOT NULL DEFAULT '' COMMENT '校长' AFTER intro,
      ADD COLUMN address VARCHAR(255) NOT NULL DEFAULT '' COMMENT '详细地址' AFTER president" 2>/dev/null \
    || fail E_SCHEMA "sys_school 增加 v1.4 列失败"
fi
V14_RISK_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='sys_user' and COLUMN_NAME='risk_flag'" 2>/dev/null)
if [ "$V14_RISK_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE sys_user
      ADD COLUMN risk_flag TINYINT NOT NULL DEFAULT 0 COMMENT '逃单嫌疑（私信风控标记）：0 否 1 是' AFTER status,
      ADD COLUMN risk_reason VARCHAR(255) NOT NULL DEFAULT '' COMMENT '风控标记原因' AFTER risk_flag,
      ADD COLUMN risk_at DATETIME NULL COMMENT '风控标记时间' AFTER risk_reason" 2>/dev/null \
    || fail E_SCHEMA "sys_user 增加 v1.4 风控列失败"
fi
V14_BOOST_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_want_demand' and COLUMN_NAME='boost_until'" 2>/dev/null)
if [ "$V14_BOOST_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE biz_want_demand
      ADD COLUMN boost_until DATETIME NULL COMMENT '加急置顶到期时间' AFTER video_url,
      ADD KEY idx_want_boost (status, boost_until)" 2>/dev/null \
    || fail E_SCHEMA "biz_want_demand 增加 boost_until 失败"
fi
V14_MSG_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_message' and COLUMN_NAME='risk_level'" 2>/dev/null)
if [ "$V14_MSG_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE biz_message
      ADD COLUMN risk_level VARCHAR(16) NOT NULL DEFAULT 'LOW' COMMENT '私信风控等级 LOW/MID/HIGH' AFTER ref_id,
      ADD COLUMN risk_type VARCHAR(32) NOT NULL DEFAULT '' COMMENT '风险类型 PHONE/WECHAT/QQ/DOUYIN/CONTACT' AFTER risk_level" 2>/dev/null \
    || fail E_SCHEMA "biz_message 增加风控列失败"
fi
V14_PROMO_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_promotion' and COLUMN_NAME='review_status'" 2>/dev/null)
if [ "$V14_PROMO_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE biz_promotion
      ADD COLUMN review_status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '下线审核状态' AFTER source,
      ADD COLUMN review_remark VARCHAR(255) NOT NULL DEFAULT '' COMMENT '下线审核备注' AFTER review_status,
      ADD COLUMN reviewed_at DATETIME NULL COMMENT '下线审核时间' AFTER review_remark" 2>/dev/null \
    || fail E_SCHEMA "biz_promotion 增加审核列失败"
fi

# v1.5：两级教务（sys_academic_apply + sys_user 教务级别列）、课程适用年级表（sys_course_grade）、学校标签/介绍扩容（幂等）
docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "v1.5 新表迁移失败"
CREATE TABLE IF NOT EXISTS sys_course_grade (
  id BIGINT NOT NULL AUTO_INCREMENT,
  course_id BIGINT NOT NULL,
  grade_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_course_grade (course_id, grade_id),
  KEY idx_grade (grade_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程适用年级';
CREATE TABLE IF NOT EXISTS sys_academic_apply (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  school_id BIGINT NOT NULL,
  college_id BIGINT NOT NULL DEFAULT 0,
  level VARCHAR(16) NOT NULL DEFAULT 'SCHOOL',
  real_name VARCHAR(32) NOT NULL DEFAULT '',
  phone VARCHAR(20) NOT NULL DEFAULT '',
  reason VARCHAR(500) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  review_remark VARCHAR(255) NOT NULL DEFAULT '',
  reviewed_by BIGINT NULL,
  reviewed_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user (user_id, status),
  KEY idx_status_time (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教务申请';
SQL
V15_ACAD_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='sys_user' and COLUMN_NAME='academic_level'" 2>/dev/null)
if [ "$V15_ACAD_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    ALTER TABLE sys_user
      ADD COLUMN academic_level VARCHAR(16) NOT NULL DEFAULT 'SCHOOL' COMMENT '教务级别 SCHOOL 校级 / COLLEGE 院级' AFTER role,
      ADD COLUMN academic_college_id BIGINT NOT NULL DEFAULT 0 COMMENT '院级教务所属二级学院 ID' AFTER academic_level" 2>/dev/null \
    || fail E_SCHEMA "sys_user 增加 v1.5 教务级别列失败"
fi
V15_SCHOOL_TAGS=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select CHARACTER_MAXIMUM_LENGTH from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='sys_school' and COLUMN_NAME='tags'" 2>/dev/null)
if [ -n "$V15_SCHOOL_TAGS" ] && [ "$V15_SCHOOL_TAGS" -lt 255 ] 2>/dev/null; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "ALTER TABLE sys_school MODIFY COLUMN tags VARCHAR(255) NOT NULL DEFAULT '' COMMENT '学校标签，逗号分隔'" 2>/dev/null \
    || fail E_SCHEMA "sys_school.tags 扩容失败"
fi
V15_SCHOOL_INTRO=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select DATA_TYPE from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='sys_school' and COLUMN_NAME='intro'" 2>/dev/null)
if [ -n "$V15_SCHOOL_INTRO" ] && [ "$V15_SCHOOL_INTRO" != "longtext" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "ALTER TABLE sys_school MODIFY COLUMN intro LONGTEXT NULL COMMENT '学校介绍（富文本 HTML）'" 2>/dev/null \
    || fail E_SCHEMA "sys_school.intro 扩容失败"
fi
docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "
    INSERT INTO sys_grade (school_id, name, sort, status)
    SELECT 0, g.name, g.sort, 'ENABLED' FROM (
      SELECT '大一' name, 1 sort UNION ALL SELECT '大二',2 UNION ALL SELECT '大三',3
      UNION ALL SELECT '大四',4 UNION ALL SELECT '研一',5 UNION ALL SELECT '研二',6
      UNION ALL SELECT '研三',7 UNION ALL SELECT '博士',8 UNION ALL SELECT '博士后',9
    ) g WHERE NOT EXISTS (SELECT 1 FROM sys_grade x WHERE x.school_id=0 AND x.name=g.name AND x.deleted=0)" 2>/dev/null \
    || fail E_SCHEMA "平台年级种子补齐失败"

# v1.6：逐级定位（学校→二级学院→专业→年级→课程→在售）编码列与课程院系关联（幂等）
while IFS='|' read -r V16_T V16_C V16_D; do
  [ -z "$V16_T" ] && continue
  V16_HAS=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='$V16_T' and COLUMN_NAME='$V16_C'" 2>/dev/null)
  if [ "$V16_HAS" = "0" ]; then
    docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "ALTER TABLE $V16_T ADD COLUMN $V16_C $V16_D" 2>/dev/null \
      || fail E_SCHEMA "v1.6 $V16_T.$V16_C 补列失败"
  fi
done <<'V16COLS'
sys_school|code|VARCHAR(32) NOT NULL DEFAULT '' COMMENT '教育部学校代码' AFTER name
sys_school_college|code|VARCHAR(32) NOT NULL DEFAULT '' COMMENT '二级学院编码' AFTER name
sys_school_major|code|VARCHAR(32) NOT NULL DEFAULT '' COMMENT '教育部专业代码' AFTER name
sys_grade|code|VARCHAR(16) NOT NULL DEFAULT '' COMMENT '年级编码' AFTER name
sys_course|college_id|BIGINT NOT NULL DEFAULT 0 COMMENT '开课学院 ID' AFTER college
sys_course|major_id|BIGINT NOT NULL DEFAULT 0 COMMENT '适用专业 ID' AFTER major
V16COLS
docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "v1.6 编码回填失败"
UPDATE sys_school SET code='4145011825' WHERE name='桂林航天工业学院' AND (code IS NULL OR code='' OR code='11825');
UPDATE sys_school SET code='4145010595' WHERE name='桂林电子科技大学' AND (code IS NULL OR code='' OR code='10595');
UPDATE sys_school SET code='4144010590' WHERE name='深圳大学' AND (code IS NULL OR code='' OR code='10590');
UPDATE sys_grade SET code=CASE name
  WHEN '大一' THEN '01' WHEN '大二' THEN '02' WHEN '大三' THEN '03' WHEN '大四' THEN '04'
  WHEN '研一' THEN '05' WHEN '研二' THEN '06' WHEN '研三' THEN '07' WHEN '博士' THEN '08'
  WHEN '博士后' THEN '09' ELSE code END
  WHERE (code IS NULL OR code='') AND name IN ('大一','大二','大三','大四','研一','研二','研三','博士','博士后');
UPDATE sys_school_college SET code=LPAD(sort_no + 1, 2, '0') WHERE (code IS NULL OR code='');
UPDATE sys_school_major SET code=CASE name
  WHEN '工业工程' THEN '120701' WHEN '物流管理' THEN '120601' WHEN '物流工程' THEN '120602'
  WHEN '大数据管理与应用' THEN '120108T' WHEN '财务管理' THEN '120204' WHEN '人力资源管理' THEN '120206'
  WHEN '旅游管理与服务教育' THEN '120904T' WHEN '航空服务艺术与管理' THEN '130208T'
  WHEN '播音与主持艺术' THEN '130309' WHEN '酒店管理' THEN '120902' WHEN '智能制造工程' THEN '080213T'
  WHEN '机械电子工程' THEN '080204' WHEN '材料成型及控制工程' THEN '080203'
  WHEN '机械设计制造及其自动化' THEN '080202' WHEN '人工智能' THEN '080717T'
  WHEN '通信工程' THEN '080703' WHEN '电子信息工程' THEN '080701' WHEN '自动化' THEN '080801'
  WHEN '测控技术与仪器' THEN '080301' WHEN '新能源汽车工程' THEN '080216T' WHEN '车辆工程' THEN '080207'
  WHEN '汽车服务工程' THEN '080208' WHEN '建筑环境与能源应用工程' THEN '081002'
  WHEN '能源与动力工程' THEN '080501' WHEN '工程管理' THEN '120103' WHEN '安全工程' THEN '082901'
  WHEN '软件工程' THEN '080902' WHEN '计算机科学与技术' THEN '080901'
  WHEN '空间信息与数字技术' THEN '080908T' WHEN '物联网工程' THEN '080905'
  WHEN '商务英语' THEN '050262' WHEN '汉语国际教育' THEN '050103' WHEN '国际商务' THEN '120205'
  WHEN '数字媒体艺术' THEN '130508' WHEN '视觉传达设计' THEN '130502' WHEN '产品设计' THEN '130504'
  WHEN '数据科学与大数据技术' THEN '080910T' WHEN '无人驾驶航空器系统工程' THEN '082009T'
  WHEN '飞行器质量与可靠性' THEN '082006T' WHEN '飞行器制造工程' THEN '082003'
  WHEN '飞行器动力工程' THEN '082004' WHEN '信息安全' THEN '080904K' WHEN '会计学' THEN '120203K'
  WHEN '市场营销' THEN '120202' WHEN '金融学' THEN '020301K' WHEN '国际经济与贸易' THEN '020401'
  WHEN '工商管理' THEN '120201K' ELSE code END
  WHERE code IS NULL OR code='';
UPDATE sys_course c SET college_id=COALESCE((SELECT MIN(k.id) FROM sys_school_college k WHERE k.school_id=c.school_id AND k.name=c.college AND k.deleted=0),0)
  WHERE c.college_id IS NULL OR c.college_id=0;
UPDATE sys_course c SET major_id=COALESCE((SELECT MIN(m.id) FROM sys_school_major m WHERE m.school_id=c.school_id AND m.name=c.major AND m.deleted=0),0)
  WHERE (c.major_id IS NULL OR c.major_id=0) AND c.major IS NOT NULL AND c.major<>'';
DELETE FROM sys_course_grade WHERE grade_id IN (SELECT id FROM sys_grade WHERE school_id=0 AND name='研究生' AND (code IS NULL OR code=''));
UPDATE sys_grade SET deleted=1, status='DISABLED' WHERE school_id=0 AND name='研究生' AND (code IS NULL OR code='');
SQL

# v1.17 广场：新增 5 张表（频道 / 动态 / 关注 / 点赞 / 评论），并按已录入学校幂等补建公共频道与学校频道（幂等，可重复执行）
docker exec -i tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop >/dev/null 2>&1 <<'SQL' || fail E_DB_MIGRATE "广场建表/频道初始化失败"
CREATE TABLE IF NOT EXISTS biz_channel (
  id BIGINT NOT NULL AUTO_INCREMENT,
  school_id BIGINT NOT NULL DEFAULT 0,
  name VARCHAR(64) NOT NULL,
  type VARCHAR(16) NOT NULL DEFAULT 'SCHOOL',
  intro VARCHAR(255) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
  sort_no INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_channel_school (school_id),
  KEY idx_channel_type (type, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='广场频道';
CREATE TABLE IF NOT EXISTS biz_channel_post (
  id BIGINT NOT NULL AUTO_INCREMENT,
  channel_id BIGINT NOT NULL,
  author_id BIGINT NOT NULL,
  content VARCHAR(1000) NOT NULL,
  images VARCHAR(2000) NOT NULL DEFAULT '',
  view_count INT NOT NULL DEFAULT 0,
  like_count INT NOT NULL DEFAULT 0,
  comment_count INT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_channel_status_created (channel_id, status, created_at),
  KEY idx_status_created (status, created_at),
  KEY idx_author (author_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='频道动态';
CREATE TABLE IF NOT EXISTS biz_channel_follow (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  channel_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_channel_follow_user (user_id, channel_id),
  KEY idx_channel (channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户加入的频道';
CREATE TABLE IF NOT EXISTS biz_channel_post_like (
  id BIGINT NOT NULL AUTO_INCREMENT,
  post_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_post_like_user (post_id, user_id),
  KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态点赞';
CREATE TABLE IF NOT EXISTS biz_channel_post_comment (
  id BIGINT NOT NULL AUTO_INCREMENT,
  post_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  content VARCHAR(500) NOT NULL,
  parent_id BIGINT NOT NULL DEFAULT 0,
  reply_to_user_id BIGINT NOT NULL DEFAULT 0,
  like_count INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_comment_post (post_id, parent_id, created_at),
  KEY idx_comment_parent (parent_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='动态评论';
CREATE TABLE IF NOT EXISTS biz_channel_post_comment_like (
  id BIGINT NOT NULL AUTO_INCREMENT,
  comment_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_comment_like_user (comment_id, user_id),
  KEY idx_comment_like_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评论点赞';
CREATE TABLE IF NOT EXISTS biz_channel_post_comment_hide (
  id BIGINT NOT NULL AUTO_INCREMENT,
  comment_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_comment_hide_user (comment_id, user_id),
  KEY idx_comment_hide_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户不看的评论';

-- 公共频道（school_id=0 唯一）
INSERT IGNORE INTO biz_channel (school_id, name, type, intro, status, sort_no)
VALUES (0, '公共频道', 'PUBLIC', '聚合各校频道的近期优质内容', 'ENABLED', 0);

-- 平台已录入的学校自动生成专属频道（按 unique(school_id) 幂等；改名/启停由后端 DataInitializer.syncAllSchoolChannels 启动时同步）
INSERT IGNORE INTO biz_channel (school_id, name, type, intro, status, sort_no)
SELECT s.id, s.name, 'SCHOOL', CONCAT(s.name, '的校园频道，分享学习与校园生活'),
       IF(s.status='ENABLED', 'ENABLED', 'DISABLED'), 0
FROM sys_school s WHERE s.deleted = 0;
SQL

# v1.17.1 广场动态浏览量：老库补 view_count 列（幂等，MySQL 8 无 ADD COLUMN IF NOT EXISTS）
PLAZA_VIEW_COL=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_channel_post' and COLUMN_NAME='view_count'" 2>/dev/null)
if [ "$PLAZA_VIEW_COL" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "ALTER TABLE biz_channel_post ADD COLUMN view_count INT NOT NULL DEFAULT 0 COMMENT '浏览量（进入动态详情页累加）' AFTER images" 2>/dev/null \
    || fail E_DB_MIGRATE "广场动态浏览量补列失败"
fi

# v1.17.2 广场评论回复/评论点赞：老库评论表补 parent_id / reply_to_user_id / like_count（幂等）
for PLAZA_COMMENT_COL in "parent_id:BIGINT NOT NULL DEFAULT 0 COMMENT '根评论 ID：0 为一级评论，非 0 为该评论下的回复' AFTER content" \
                          "reply_to_user_id:BIGINT NOT NULL DEFAULT 0 COMMENT '被回复用户 ID' AFTER parent_id" \
                          "like_count:INT NOT NULL DEFAULT 0 COMMENT '评论点赞数' AFTER reply_to_user_id"; do
  COL_NAME=${PLAZA_COMMENT_COL%%:*}
  COL_DDL=${PLAZA_COMMENT_COL#*:}
  COL_EXISTS=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.COLUMNS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_channel_post_comment' and COLUMN_NAME='$COL_NAME'" 2>/dev/null)
  if [ "$COL_EXISTS" = "0" ]; then
    docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "ALTER TABLE biz_channel_post_comment ADD COLUMN $COL_NAME $COL_DDL" 2>/dev/null \
      || fail E_DB_MIGRATE "广场评论补列 $COL_NAME 失败"
  fi
done
PLAZA_COMMENT_IDX=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e "select count(*) from information_schema.STATISTICS where TABLE_SCHEMA='textbook_loop' and TABLE_NAME='biz_channel_post_comment' and INDEX_NAME='idx_comment_parent'" 2>/dev/null)
if [ "$PLAZA_COMMENT_IDX" = "0" ]; then
  docker exec tl-mysql mysql --default-character-set=utf8mb4 -uroot -proot textbook_loop -e "ALTER TABLE biz_channel_post_comment ADD KEY idx_comment_parent (parent_id, created_at)" 2>/dev/null \
    || fail E_DB_MIGRATE "广场评论回复索引创建失败"
fi

echo "[5/8] 构建并启动容器（含前端，约 5-10 分钟）"
# 上传的图片/视频挂在宿主机 /opt/uploads，容器重建不会丢
mkdir -p /opt/uploads || fail E_BUILD "创建 /opt/uploads 失败"
docker compose up -d --build >/dev/null 2>&1 || fail E_BUILD "docker compose up --build 失败"

echo "[6/8] 等后端健康"
HEALTH="no"
for i in $(seq 1 120); do
  if curl -fs http://127.0.0.1:8088/v1/health >/dev/null 2>&1; then HEALTH="yes"; break; fi
  sleep 5
done
[ "$HEALTH" = "yes" ] || fail E_HEALTH "后端 600 秒内没起来（docker logs tl-server 看原因）"

echo "[7/8] 校验表数量"
TABLES=$(docker exec tl-mysql mysql -uroot -proot textbook_loop -N -e 'show tables' 2>/dev/null | wc -l | tr -d ' ')
[ "$TABLES" = "68" ] || fail E_TABLES "表数量是 $TABLES，期望 68"

echo "[8/8] 校验前端与登录"
WEB=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1/)
ADMIN=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/)
# 启用 HTTPS 后 80 会 301 到 https 域名，所以 200/301/302 都算正常；https 单独再验一次
case "$WEB" in
  200|301|302) ;;
  *) fail E_WEB "用户端返回 $WEB" ;;
esac
[ "$ADMIN" = "200" ] || fail E_ADMIN "后台返回 $ADMIN"

HTTPS_IP_VALUE=$(grep -E '^HTTPS_IP=' "$REPO_DIR/.env" 2>/dev/null | head -n1 | cut -d= -f2- | tr -d '\r' || true)
HTTPS_DOMAIN_VALUE=$(grep -E '^HTTPS_DOMAIN=' "$REPO_DIR/.env" 2>/dev/null | head -n1 | cut -d= -f2- | tr -d '\r' || true)
# 优先验证 IP 证书（sslip.io 域名未备案会被阿里云拦截）；没有 IP 证书时再看域名证书
HTTPS_HOST=""
if [ -n "$HTTPS_IP_VALUE" ] && [ -f "/opt/letsencrypt/live/ip-$HTTPS_IP_VALUE/fullchain.pem" ]; then
  HTTPS_HOST="$HTTPS_IP_VALUE"
  openssl x509 -in "/opt/letsencrypt/live/ip-$HTTPS_IP_VALUE/fullchain.pem" -noout -checkend 86400 >/dev/null 2>&1 \
    || echo "WARN IP 证书将在 24 小时内过期，请检查 /opt/renew-cert.sh 与 crontab"
elif [ -n "$HTTPS_DOMAIN_VALUE" ] && [ -f "/opt/letsencrypt/live/$HTTPS_DOMAIN_VALUE/fullchain.pem" ]; then
  HTTPS_HOST="$HTTPS_DOMAIN_VALUE"
elif [ -n "$HTTPS_IP_VALUE" ]; then
  echo "WARN 已配置 HTTPS_IP=$HTTPS_IP_VALUE 但未找到 IP 证书，web 将回退 HTTP"
fi
if [ -n "$HTTPS_HOST" ]; then
  # web 容器刚重建时 nginx 可能还没开始监听（实测出现过 000 的假阴性），重试最多 10 次、每次 3 秒
  HTTPS_CODE=""
  CORS_CODE=""
  for _try in $(seq 1 10); do
    HTTPS_CODE=$(curl -s -o /dev/null -w '%{http_code}' "https://$HTTPS_HOST/" || true)
    if [ "$HTTPS_CODE" = "200" ]; then
      # 同源 CORS 自检：带 Origin 的 GET 不能被 SameOriginCorsFilter 拦成 403
      # 必须走 https（80 已 301 到 https），用 127.0.0.1 会被跳转成 301
      CORS_CODE=$(curl -s -o /dev/null -w '%{http_code}' \
        -H "Origin: https://$HTTPS_HOST" \
        "https://$HTTPS_HOST/api/v1/listings?page=1&size=1" || true)
      [ "$CORS_CODE" = "200" ] && break
    fi
    sleep 3
  done
  [ "$HTTPS_CODE" = "200" ] || fail E_HTTPS "https://$HTTPS_HOST/ 返回 $HTTPS_CODE"
  [ "$CORS_CODE" = "200" ] || fail E_CORS "带 Origin 的同源请求被拦（$CORS_CODE）"
else
  HTTPS_CODE="off"
fi
# 幂等安装证书续期 crontab（IP 证书约 6 天有效，每天 3:17 检查续期）
if ! crontab -l 2>/dev/null | grep -q '/opt/renew-cert.sh'; then
  (crontab -l 2>/dev/null || true; echo "17 3 * * * bash /opt/renew-cert.sh >> /var/log/tl-cert.log 2>&1") | crontab - \
    && echo "已安装证书续期 crontab" || echo "WARN 安装证书续期 crontab 失败，请手动添加"
fi
LOGIN=$(curl -s -X POST http://127.0.0.1:8088/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"account":"13800000003","password":"123456","loginType":"MERCHANT"}')
echo "$LOGIN" | grep -q '"role":"MERCHANT"' || fail E_LOGIN "商户登录返回异常"

ok "commit=$COMMIT tables=$TABLES https=$HTTPS_CODE"
