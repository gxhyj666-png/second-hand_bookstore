# AGENTS.md — 同窗书项目记忆与协作约定

> 任何 AI 助手（或第一次接手的人）在动代码前，**先读完本文件**，再读 `docs/09-项目状态与交接.md`。
> 本文件是"项目宪法"：写清楚这是什么、怎么跑、改哪里、别踩哪些坑。最后更新：2026-11-28。

## 1. 这是什么

**同窗书**：校园二手教材循环交易平台，毕业设计项目。核心链路是
「课程 → 指定教材 → 二手书供给 → 线下约见 → 卖家核销 → 售后仲裁」，把"学长学姐卖书 / 班委统一收书"变成可检索、可担保、可追责的闭环。

- 仓库根：`D:\Users\86180\Desktop\second-hand_bookstore`（远端 `github.com/gxhyj666-png/second-hand_bookstore`，主分支 `main`）
- 形态：**前后端分离的单体应用**（不是微服务）。后端只出 JSON REST，`web/`、`admin/` 各自 `vite build` 出静态 dist。
- 三端：**个体端 + 商户端**（`web/`，Vant 响应式 H5，可 Capacitor 出 APK）、**平台端**（`admin/`，Element Plus）、**服务端**（`server/`）。`miniapp/` 是旧流程参考实现，**非主交付**。

## 2. 技术栈（版本以 pom/package.json 为准）

| 层 | 技术 |
| --- | --- |
| 后端 | Java 17、Spring Boot 3.2.5、MyBatis-Plus 3.5.5、JJWT 0.12.5、H2 2.2.224 / MySQL 8.0 |
| 用户端 | Vue 3.5、Vite 5.4、Vant 4.9、Pinia、axios（hash 路由，纯 CSR） |
| 管理后台 | Vue 3.4、Vite 5.4、Element Plus 2.7、ECharts 5.5 |
| 构建 | Maven Wrapper（仓库根 `mvnw.cmd`，免装 Maven）、pnpm 11.8（锁文件已提交） |
| 部署 | Docker Compose 四容器（mysql / server / web / admin）+ Nginx，阿里云 ECS 2C4G |

## 3. 目录地图

```
pom.xml                 聚合 POM（只含 <module>server</module>，让 IDEA 识别成 Maven 工程）
mvnw / mvnw.cmd / .mvn  Maven Wrapper（根目录，boot 别删）
.run/                   IDEA 共享运行配置（后端 dev / 后端 mysql / Web / Admin / Dev all）
server/                 后端（src/main/java/com/textbook/loop/）
  controller/ service/ domain/ mapper/ security/ config/ sms/ bootstrap/ common/
  src/main/resources/   application*.yml、schema-h2.sql（生成物，勿手改）
web/ admin/ miniapp/    三个前端
db/schema.sql           MySQL 8 正式 DDL（57 表）；schema-h2.sql 由 tools/gen-h2-schema.js 生成
tools/                  脚本：setup-dev / start-backend / reset-dev / smoke / e2e-trade / gen-entities / gen-h2-schema / md2docx
docs/                   01–08 设计文档，09 状态交接，10 新会话提示；docs/word/ 是 Word 版
deploy/                 ECS 部署脚本与手册
```

## 4. 常用命令（Windows / PowerShell 5.1）

```powershell
# 一键配环境（新机器/新拷贝先跑这个）
powershell -NoProfile -ExecutionPolicy Bypass -File tools\setup-dev.ps1

# 启动后端（默认 mock 短信；-Sms spug 走真实短信；-Reset 清库重灌种子）
powershell -NoProfile -ExecutionPolicy Bypass -File tools\start-backend.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File tools\start-backend.ps1 -Sms spug

# 回到干净演示数据（停服务 → 删 data/ → 重启 → 等健康检查）
powershell -NoProfile -ExecutionPolicy Bypass -File tools\reset-dev.ps1

# 验证（后端必须在 8088 跑着）
powershell -NoProfile -ExecutionPolicy Bypass -File tools\smoke.ps1        # 17 项主链路
powershell -NoProfile -ExecutionPolicy Bypass -File tools\e2e-trade.ps1    # 24 项纠纷/私信/商户链路（8088 若切了真实实名，商户补实名会失败，用 $env:BASE_URL=http://127.0.0.1:8090 打 mock 实例）

# 全模块业务流程验证（163 项断言，覆盖 17 段链路；需要 mock 后端，见 §11）
node tools\flows.mjs --base=http://127.0.0.1:8090

# 构建
.\mvnw.cmd -q -DskipTests package          # 产物 server/target/textbook-loop-server-0.1.0.jar
cd web;  pnpm install; pnpm build          # 注意：pwsh 下用 pnpm，不要用 npm（npm.ps1 被执行策略拦）
cd admin; pnpm install; pnpm build

# 一键同步到云服务器（作者 2026-12-13 定下的固定约定：每次功能/修复改动完成并本地验证通过后自动执行）
powershell -NoProfile -ExecutionPolicy Bypass -File tools\update-server.ps1
# 需 ECS 实例已启动（输出只有 true/false）；部署成功后自动跑 tools/verify-online.mjs 的线上只读抽查（9 项），失败则整体返回 false；改过 DDL 时远端会先跑 deploy/update-server.sh 的幂等迁移

# 打 Android APK（Capacitor 壳；`web/android/` 已入库，产物 gitignored）
cd web; $env:VITE_API_BASE='https://114-55-1-139.sslip.io/api'; pnpm build
& "$env:ProgramFiles\nodejs\npx.cmd" cap sync android      # 注意 npx.ps1 被执行策略拦，用 npx.cmd
cd android; $env:JAVA_HOME='C:\Users\86180\.jdks\openjdk-25'; .\gradlew.bat assembleDebug
# 产物：web/android/app/build/outputs/apk/debug/app-debug.apk（包名 com.textbook.loop，minSdk 23，v1.0）
# 网络抖动时 `gradlew` 下不动 Gradle 发行包，可直接用本机缓存：
#   C:\Users\86180\.gradle\wrapper\dists\gradle-8.14.3-bin\40dfek2kz346l18gf9ltjsnyd\gradle-8.14.3\bin\gradle.bat assembleDebug --no-daemon


# 重新生成 H2 DDL / 实体（改了 db/schema.sql 之后必须跑）
node tools/gen-entities.js ; node tools/gen-h2-schema.js

# 重新生成 Word（docs/*.md → docs/word/*.docx）
python tools/md2docx.py

# 重新生成演示实拍图（web/public/demo/：10 套教材 × 7 张 + 5 张认证材料，约 4 MB）
powershell -NoProfile -ExecutionPolicy Bypass -File tools\gen-demo-media.ps1
```

## 5. 环境事实（本机，换机器以 setup-dev.ps1 探测结果为准）

- JDK 17：`C:\Users\86180\.jdks\corretto-17.0.20.1`（**系统默认 java 是 1.8，必须用这个**）
- Maven：不用装，根目录 `mvnw.cmd` 会自动下载 3.9.9
- Node v24.20.0 / pnpm 11.8.0（`pnpm` 是 DSH 运行时包装器，IDEA 里解析不到 → `.run` 配置里显式用 npm）
- 端口：后端 **8088**、用户端 **5174**、后台 **5173**、MySQL 3306、web/admin 容器 80/8080
- H2 数据文件：**仓库根 `data/`**（不是 `server/data/`）——`application-dev.yml` 里是相对路径 `./data`，**相对进程工作目录**，所以后端必须从仓库根启动
- 演示账号：管理员 `13800000001 / admin123`；买家 `13800000002`、卖家 `13800000003`、其他 `13800000004/5`（密码 `123456`，短信登录为主，mock 下验证码随响应返回）；批量矩阵 `13500000001~5` 买卖家 / `13600000001~5` 商家（店铺已审核）/ `13700000001~5` 运营（`YUN101`~`YUN105`）/ `13400000001~5` 教务（本校），密码同为 `123456`，由 `DataInitializer.seedDemoAccountMatrix()` 幂等补种
- 短信：Spug 推送助手官方模板；模板编码只放 `server/src/main/resources/application-spug-local.yml`（**已 gitignore**）或环境变量 `APP_SPUG_TEMPLATE_CODE`。**线上**用仓库根 `.env`（`APP_SMS_PROVIDER=spug` + `APP_SPUG_TEMPLATE_CODE=...`，由 `tools/update-server.ps1` 把本机 `deploy/server.env` 传上去），Spug 控制台「IP 白名单」必须含服务器出口 IP（2026-11-29 已加 `114.55.1.139`）
- **线上地址（2026-11-30 起走 HTTPS）**：`https://114-55-1-139.sslip.io`（用户端）、`http://114.55.1.139:8080`（后台，admin 容器只有 80 端口、未配证书，走 HTTP）。`sslip.io` 是通配 DNS，`114-55-1-139` 自动解析到 `114.55.1.139`，所以**不用买域名**就能拿 Let's Encrypt 真证书。证书在服务器 `/opt/letsencrypt/live/114-55-1-139.sslip.io/`（到期 **2027-02-28**），`HTTPS_DOMAIN` 写在仓库根 `.env`，web 容器由 `web/docker-entrypoint.sh` 按「证书存在 → 用 https 模板，否则 http 模板」自动选配置。续期：服务器上 `bash /opt/renew-cert.sh`（certbot renew + `nginx -s reload`），建议 crontab `17 3 * * *`。**HTTPS 不只是好看了事**：`getUserMedia`（页内实时扫码）只在安全上下文（HTTPS 或 localhost）可用，HTTP 下浏览器直接禁用摄像头。

## 6. 接口约定

- 统一前缀 `/v1`，统一响应 `{ "code": 0, "message": "ok", "data": ... }`
- 错误码：`40000` 参数错 / `40100` 未登录 / `40300` 无权限 / `40400` 不存在 / `40900` 状态冲突
- 分页：`{ records, total, page, size }`
- 认证：`Authorization: Bearer <JWT>`；`AuthInterceptor` **只解析不拒绝**，需要登录的接口由 `UserContext.requireUserId()` 抛 401，游客可读的 GET 用 `currentUserIdOrNull()`
- 游客可浏览：商品列表/详情、推荐、课程、教材、ISBN、自提点；交易与私信需要**实名 + 学生双认证**
- 第三方能力都在接口层后面，改 `app.*-provider` / `app.identity-provider` 即可切换：
  - 短信：`app.sms-provider=mock|spug`（Spug 模板编码放 `application-market-local.yml` 或 `APP_SPUG_TEMPLATE_CODE`）
  - 实名：`app.identity-provider=mock|aliyun`（阿里云云市场身份证二要素，AppCode 同账号共用）
  - ISBN：`app.isbn-provider=mock|market`（云市场「ISBN 标准书号查询」）；`POST /v1/isbn/scan` 是本地 ZXing 解码书背 EAN-13，离线可用、不消耗额度
  - 微信支付：`app.pay-provider=mock|wechat`（收平台服务费与求购发布费，Native 扫码）。6 项凭证放 gitignored 的 `server/src/main/resources/application-wechat-local.yml`（商户号 / AppID / 证书序列号 / APIv3 密钥 / 私钥路径 / 回调地址），私钥默认 `classpath:cert/apiclient_key.pem`；回调地址必须是公网 HTTPS `https://域名/api/v1/pay/wechat/notify`。**凭证无效时下单会直接 `40900` 并把微信原始错误带出来**（2026-12-07 实测课程示例商户 `1558950191` 返回「商户证书已过期」），换自己的商户号只改这份 yml。该文件默认值是 `mock`（演示不被过期证书卡住），要真扫码就 `APP_PAY_PROVIDER=wechat` 或把默认值改成 `wechat`
  - 凭证统一放 gitignored 的 `server/src/main/resources/application-market-local.yml` 与 `application-wechat-local.yml`，**绝不进仓库**
  - **线上要真接**：仓库根 `.env` 里配 `APP_ISBN_PROVIDER=market`、`APP_IDENTITY_PROVIDER=aliyun`、`ALIYUN_MARKET_APPCODE=...`（`docker-compose.yml` 已透传），改完 `docker compose up -d --force-recreate server`。**不配就是 mock**：线上 `GET /v1/isbn/{isbn}` 命中本地教材库以外会返回 `{"source":"mock","message":"开发模式未接第三方图书库…"}`（2026-12-01 踩过：本地 `application-market-local.yml` 是 market，线上 `.env` 漏配，于是同一 ISBN 本地能查到、线上报开发模式）。
    **2026-12-01 起线上两者都已真接**：ISBN `market`、实名 `aliyun` 二要素（`verifytwo.market.alicloudapi.com`）。实名变真之后，编造的姓名/身份证号会返回 `40900 实名认证未通过：身份证号和姓名不一致`，所以**演示与答辩一律用已认证的种子账号**（`13800000002` 买家 / `13800000003` 卖家），新注册账号得填真实信息；`deploy/env.example` 与 `deploy/README.md` 3.5 都写了这条

## 7. 关键设计决策（改之前先看理由）

1. **订单主干**：`PENDING_PAY（待卖家确认）→ MEET_PENDING（地点时间待确认）→ WAIT_VERIFY（待核销）→ WAIT_CONFIRM（待双方确认）→ COMPLETED`，旁支 `REFUNDING / REFUND_AGREED / REFUNDED / ARBITRATING / CLOSED`。**v1.8 起核销不等于完成**：核销只到 `WAIT_CONFIRM`，买卖双方各点一次「确认完成」才 `COMPLETED`，24 小时未确认自动完成（见第 44 条）。
   理由：线下交易没有"物流在途"，状态越多非法迁移组合越多；资金与结算信息放 `biz_settlement`，不塞进订单状态。
2. **防超卖**：`UPDATE biz_listing SET status='LOCKED' WHERE id=? AND status='ON_SALE'`，用影响行数判断，不靠先查后改。
3. **幂等**：`sys_idempotent(request_id, scene)` 唯一键，重复请求返回同一订单（订单 id 存 `result` 字符串列）。
4. **核销码**：买家侧 6 位随机码 + `verify_expire_at`（默认 15 分钟），过期刷新换码；**由卖家核销**并要求上传签到照。
5. **第三方能力 provider 化**：`sms/SmsProvider`（mock / spug）、`realname/RealNameProvider`（mock / 阿里云云市场二要素）、`isbn/IsbnMetaProvider`（mock / 云市场图书库）；ISBN 条码解码用本地 ZXing（不依赖网络）→ 演示走 mock、上线只改配置。
6. **双 DDL 不手写第二份**：`schema-h2.sql` 由 `tools/gen-h2-schema.js` 从 `db/schema.sql` 机械生成，改表只改后者再重跑生成器。
7. **JWT 无状态、不用 Redis**：compose 里没有 redis 容器，别加回来（后端无 redis 依赖）。
8. **前后端分离**：后端不做服务端渲染；Vite 开发期 `/api` 代理到 8088，生产 nginx 去前缀反代。
9. **分页与跨域在框架层兜底**：`common/PageSizeFilter` 把任何 `size>50` 夹到 50（审计发现 31 个分页接口全无上限）；CORS 只认 `app.cors-allowed-origins` 白名单。两者都是"默认安全"，别在业务代码里再放开。
10. **退款幂等靠条件更新**：`UPDATE biz_orders SET status='REFUNDING' WHERE id=? AND status='COMPLETED'`，影响行数 0 即视为重复申请（`40900`）——只靠先查状态挡不住并发。
11. **列表接口不做 N+1、不做内存聚合**：列表里要显示的关联字段（书名、对方昵称、课程名）一律 `selectBatchIds` 一次取回再 Map 组装；店铺曝光/收藏/平均分这类汇总一律交 `selectObjs("COALESCE(SUM(...),0)")` / `AVG(...)` 在 SQL 里算。理由：分页 20 条时逐个 `selectById` 就是 40 次查询，本地 H2 挡得住、线上 MySQL 一看慢日志就露馅。新增列表接口按此写法。

12. **开发库 H2 也要有普通索引**：`db/schema.sql` 的表级 `KEY` 行会被 `tools/gen-h2-schema.js` 转成建表之后的 `CREATE INDEX IF NOT EXISTS <表名>_<索引名> ON ...`（H2 索引名是 schema 级唯一，必须带表名前缀）。早期生成器把这些行直接删掉，导致本地 H2 一条普通索引都没有，"本地不慢、线上一慢一天"；新增/调整索引后必须 `node tools/gen-h2-schema.js` 重生成 `schema-h2.sql`。商户端高频查询是 `merchant_id + status`，`biz_listing` / `biz_orders` 各有一条 `idx_merchant_status`。

13. **发布商品必须 7 张照片、视频可选**：`ListingService.REQUIRED_IMAGES = 7`（封面、封底、版权页 + 4 张内页），`ListingService.publish` 过滤空白 URL 后不足 7 张直接 `40000`，报错写成「请上传 7 张教材照片（…），当前 N 张」；封面取第一张。理由：校园二手书纠纷八成来自「品相描述不符」，照片是唯一的验货凭据，靠前端提示挡不住；内页正好覆盖书名页、目录、笔记、磨损四个争议点。视频是加分项不做硬性要求。前端 `web/src/views/PublishView.vue` 的 `PHOTO_SLOTS` 四个内页位都标 `required`，`submit()` 先判数量再提交；`smoke.ps1`/`e2e-trade.ps1`/`flows.mjs` 与两个单测都备了 `SEVEN_PHOTOS` 常量。

14. **教材详情页按淘宝「宝贝详情」的信息架构排**：`web/src/views/ListingDetailView.vue` 的顺序是「全宽图廊（1:1 + `1/7` 计数 + `showImagePreview` 大图）→ 价格/标题/服务承诺 → 品相与描述 → 交易信息 → 教材参数（默认 3 行可展开）→ 价格指数 → 卖家卡 → 同学评价 → 同款教材推荐 → 底部私信/收藏 + 我想要」。理由：二手书是"看品相才敢下单"的品类，淘宝那套顺序（图 → 价 → 承诺 → 参数 → 卖家 → 评价）已经被验证能降低决策成本，比自己拍脑袋的排布更稳；配色仍走本项目墨绿 token，不照搬淘宝橙。桌面端 ≥961px 用 `display:grid` 变「左图 sticky + 右信息流」双栏，手机仍是单列。**新增角标/浮层要显式给 `z-index`**：`.van-swipe` 自带 `z-index:1`，会盖住绝对定位的「1/7」计数与视频角标，必须给这两者 `z-index:2`。

15. **新发布商品默认「未上架」，卖家自己核对后再上架**：`ListingService.publish` 落库就写 `status='OFFLINE'`，`online()` 只接受 `OFFLINE → ON_SALE` 并刷新 `published_at`（否则「最新」排序会把它压到底部）；`PUT /v1/listings/{id}` 支持整表单编辑（教材 / 课程 / 售价 / 品相 / 描述 / 取书地点与时间 / 7 张照片整组替换 / 视频），`images != null` 才算整表单（`null` 走旧的只改标量路径，供「改价」用），照片不足 7 张同样 `40000`，`LOCKED`/`SOLD` 状态拒绝编辑（`40900 交易中或已售出的商品不可编辑`）。**发布/编辑表单不再要求填「交易地点」**（2026-12-04）：买家下单时从平台维护的自提点里选（`GET /v1/pickup-points`，只返回 `status='ENABLED'`），下单写 `order.pointId` + `order.meetPlace = point.address`；`biz_listing.dorm` 只留给历史数据，新发布写空串、编辑时原样带回，不再让卖家手填地址（个体端 `PublishView`、商户端批量上架 `MerchantApplyView` 与商户编辑 `MerchantListingEdit` 三处均已去掉，2026-12-04）。**v1.8 回调**：按需求 V1.2 恢复「取书地点 + 取书时间」必填（落在 `biz_listing.pickup_place / pickup_time`，见第 44 条），自提点仍保留给买家下单时选。理由：7 张照片和价格是最容易写错的两处，先落到「我的发布」给卖家一次自查，避免半成品直接进检索、也避免买家看到后又被改价；编辑入口在「我的发布」（每张卡的「编辑」）和详情页（自己的商品）都有，前端 `web/src/views/PublishView.vue` 用查询参数 `?id=` 复用同一套表单。

16. **平台服务费按成交价 5% 计提，核销时结算**：费率 `app.commission-rate`（`config/AppProps.java` 默认 `0.05`，`application.yml` 同名键可覆盖）。`OrderService.create` 下单时就算好并写 `biz_orders.commission`（`platformFee()` 四舍五入到分），核销完成时写 `biz_settlement`：`commission = 费率 × 金额`、`amount = 金额 − commission`、`status='DONE'`（`settlementFee()` 对历史订单按当前费率兜底）。退款走 `markRefunded()` 把该结算行置 `FAILED`（金额保留便于对账），后台看板按 `status='DONE'` 汇总，并新增 `platformFee / promoterCommission / netRevenue` 三个指标（净收入 = 服务费 − 推广提成）。理由：平台要能回答"怎么赚钱"，但费率必须可配、历史单据必须可追溯，所以金额一律落库而不是渲染时现算；运营 1% 推广提成是**支出**，不能和服务费混在同一个字段里。

17. **运营推广：绑定只做一次，每单按成交价 1% 计提，管理员统一结算**：判定只认「买家绑定过哪个运营的推广码」——`operator` 首次进阶时生成 6 位推广码（`UpgradeService.uniquePromoCode()`），任何人可在注册/登录时凭 `?promo=CODE` 绑定（`POST /v1/promotion/bind`，不能绑自己、已绑过 `40900`、码无效 `40400`，`biz_promotion` 对 invitee 唯一）。订单**核销完成**时 `OrderService.settlePromotion()` 按 `order.amount × app.promoter-rate`（默认 0.01）写一条 `biz_commission`（`PENDING`，按订单唯一），退款置 `CANCELLED`。结算动作在后台「运营人员」页：`POST /v1/admin/operators/{id}/settle` 把该运营所有 `PENDING` 一次性改 `SETTLED` 并记 `settle_at`，重复结算 `40900`；**打款仍线下完成**，系统只保证流水状态可对账。前端入口：运营端「复制推广链接」给的是 `#/login?promo=CODE`（注册页已下架：未注册手机号验证码登录会自动建号），短信登录成功后就地问一次是否绑定（`GET /v1/promotion/mine` 防重复），运营端提成明细可按「全部 / 待结算 / 已结算」筛选。理由：推广关系终身一次最简单也最难滥用，按单 1% 让「谁拉来的买家」和「哪笔成交该给钱」一一对应，结算只改状态不碰资金，避免在没有支付通道时伪造打款。**手动入口（2026-12-17）**：个体端「我的 → 绑定运营推广码」`/promo-bind`（`web/src/views/PromoBindView.vue`）：未绑定时输入推广码（自动去空格转大写）→「查询推广码」调 `GET /v1/promotion/{code}` 展示所属运营 →「确认绑定」二次确认后调 `POST /v1/promotion/bind`；已绑定则只展示推广员 / 推广码 / 绑定时间，不可更换或解绑；未登录由路由 `auth` 拦截跳登录，绑定成功后刷新 `GET /v1/promotion/mine`。


18. **商户批量上架：图片不限张数、可带视频，至少 1 张**：`MerchantService.batchPublish` 的 `Draft` 从「一个 `coverUrl` + 手填 `imageCount`」改为 `List<String> images` + `String videoUrl`：先 `cleanImages()` 过滤空白，为空时回退老写法 `coverUrl` 单张，仍为空抛 `40000 第 N 本至少上传 1 张实拍图：书名`；`coverUrl = images.get(0)`、`imageCount = images.size()`，并逐张写 `biz_listing_image`（`sortNo` 从 0 递增），`videoUrl` 原样落 `biz_listing.video_url`。前端 `web/src/views/MerchantApplyView.vue` 每本草稿是一组缩略图（第一张标「封面」、每张可删）+ 常驻「+ 上传图片」（`multiple` 可一次多选、可反复追加）+ 一个视频位，不再有「图片数量」输入框。理由：商户一次要上几十本，走单本发布页不现实；但批量也必须有验货凭据，所以不能退回「只填一个封面地址」——批量与单本在「至少一张图、封面取第一张、视频可选」上口径一致，只是批量不强制 7 张。

19. **商户已有商品可编辑，但只限「未上架」；「改价」保留独立入口**：`MerchantService.updateListing(userId, listingId, Draft)` 先 `requireApproved` → 校验 `sellerId` 归属（不是自己的按 `40400 商品不存在或不属于你`）→ 状态必须是 `OFFLINE`，否则 `40900 只有未上架的商品可以编辑，请先下架再改`；随后整表单更新书名 / 售价 / 原价 / 品相 / 描述 / 取书地点 / `textbookId` / `courseId` / 视频，图片整组替换（先删 `biz_listing_image` 再按顺序重插，封面取第一张、至少 1 张否则 `40000 请至少上传 1 张实拍图`），保存后仍是 `OFFLINE`。入口 `PUT /v1/merchant/listings/{id}`，前端 `web/src/views/merchant/MerchantListings.vue` 只给 `OFFLINE` 行显示「编辑」，跳 `web/src/views/merchant/MerchantListingEdit.vue`（路由 `/merchant/listings/:id/edit`），页内同样是「缩略图 + 常驻上传按钮 + 视频位」。**「改价」不动**：`POST /v1/merchant/listings/price` 与批量改价弹窗保持原样，编辑页只是也能填售价。理由：已上架商品被改价/换图会让买家看到的页面和下单时不一致，先在「未上架」状态改完再上架，和单本发布的「先存未上架再核对」口径一致；而批量改价是运营动作（一次调几十本），合并进编辑反而更慢，所以两条入口并存。

20. **人脸核身下架，认证只保留「实名 + 学生」**：删除 `IdentityService.verifyFace()`、`ExtController` 的 `POST /v1/verify/face`，`GET /v1/verify/status` 不再返回 `faceVerified`；前端删掉 `verifyApi.face`、`VerifyView.vue` 的人脸步骤与上传卡、`MineView.vue` 的「第 3 步」提示、`ProfileView.vue` / `UserProfileView.vue` 的人脸徽标。数据库 `sys_user.face_verified` 列与 `sys_verify_record.verify_type='FACE'` 保留，只作历史留痕、不再写入。`tools/flows.mjs` 第 2 段删掉人脸步骤，并断言 status **不含** `faceVerified`（防止有人把它加回来）。理由：人脸一直是 mock（直接通过），既不是真实闸门又让用户多走一步拍照，删掉后「实名（+ 学生，商户除外）」就是唯一门槛，和 `requireTradePermission` 的实现对齐。
21. **商户工作台先实名后进**：`MerchantService.requireApproved()` 在「已入驻 + 审核通过」之后再加一道 `sys_user.id_verified == 1` 的校验，没实名直接 `40900 进入商户工作台需要先完成实名认证`——工作台、商品管理、商户订单、结算、批量上架、编辑都走这个方法，一处闸门全覆盖。前端 `web/src/router/index.js` 给 `/merchant/workbench`、`/merchant/listings`、`/merchant/listings/:id/edit`、`/merchant/orders`、`/merchant/settlements` 标 `meta.merchantVerified`，`router.beforeEach` 先 `GET /v1/verify/status`，没实名就 Toast「进入商户工作台需要先完成实名认证」并跳 `/verify-center?redirect=…`（实名通过后 `VerifyView` 按 `redirect` 自动送回），`MerchantHome.vue` 另给未实名空态与「去实名认证」按钮兜底。理由：工作台能上架、看订单、看结算，本质是经营身份，没核验身份证就放进来，出纠纷时找不到真实责任人；而入驻申请页 `/merchant` 不拦，否则新商户连申请都提交不了。

22. **运营拉新奖励：0.1 元/人，绑定即计，与 1% 成交提成分表**：从运营专属链接（`#/login?promo=CODE`）进来完成登录/注册的人，绑定成功那一刻给该运营记一条拉新奖励：`POST /v1/promotion/bind` 成功后由 `OperatorService.rewardForSignup()` 写 `biz_promotion_reward`（`reward_type='SIGNUP'`、`amount = app.signup-reward`，默认 `0.10`，`status='PENDING'`）。表上 `UNIQUE KEY uk_invitee_type (invitee_id, reward_type)` 保证一个人只计一次（重复绑定/重放被唯一键和 `catch (DuplicateKeyException)` 兜住）。为什么要单独建表：`biz_commission` 的 `order_id NOT NULL + UNIQUE uk_order` 是「一单一提成」，装不下没有订单的人头奖励；两者在「运营收入」里合并展示但不合并存储。结算仍是一次性动作：`POST /v1/admin/operators/{id}/settle` 同时把该运营的 `biz_commission` 与 `biz_promotion_reward` 的 `PENDING` 置 `SETTLED`、写 `settle_at`，返回 `settled/amount/rewardSettled/rewardAmount/totalAmount`；两者都空才是 `40900 没有待结算的提成或奖励`。运营端 `overview` 增 `rewardTotal/rewardPending/rewardSettled/earningsTotal/earningsPending`（合计 = 提成 + 奖励），新增 `GET /v1/operator/rewards` 与「拉新奖励」页签；后台运营人员页加「拉新奖励」列，待结算与结算按钮都按「提成 + 奖励」合计。理由：拉新奖励与成交提成是两种钱（一个是获客，一个是成交），混在一个金额里既对不上账也没法单独调规则；用配置项控制单价，线上部署脚本 `deploy/update-server.sh` 带幂等建表 + 按历史 `biz_promotion` 回填一人一条。

23. **运营收入按周/月查看，分桶在 Java 里做**：`GET /v1/operator/earnings?granularity=week|month&count=N`（默认 `week`），返回 `{granularity,count,from,to,buckets:[{key,label,start,end,commission,reward,total,orders,invitees}],totals:{commission,reward,total,orders,invitees}}`。周桶以**本周一**为起点（`TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)`）、标签 `MM-dd ~ MM-dd`；月桶按 `YearMonth`、标签「YYYY年M月」。`count<=0` 时周默认 8、月默认 12，上限夹到 26。三类数据一次查回后按 `createdAt`（提成/奖励）与 `boundAt`（下线）落桶：提成跳过 `CANCELLED`、奖励跳过 `CANCELLED`、下线只数新增。前端 `web/src/views/OperatorView.vue` 的「收入趋势」卡片按周/按月切换，条形图 + 「提 X · 奖 Y · 增 Z」。理由：分桶若写在 SQL 里，H2 与 MySQL 的日期函数（`YEARWEEK` / `DATE_FORMAT`）方言不一致，本地过得去线上就崩；数据量是「一个运营半年」级别，取回内存分桶最简单也最准。运营端「下线成交 / 下线 GMV」仍是累计口径，趋势卡只看增量。
24. **套装书：`is_set` + `volume_count`，整套按一件商品交易**：多册成套（如故事书上中下、教材上下册）不拆卖时，卖家在发布/编辑时打开「成套出售」并填册数。数据落在 **`biz_listing`** 而不是 `sys_textbook`——同一本教材有人卖整套、有人卖单册，套装是「这件商品怎么卖」。字段 `is_set TINYINT NOT NULL DEFAULT 0`（0 单册 / 1 成套）+ `volume_count INT NOT NULL DEFAULT 1`（单册固定 1，套装 2-50），老数据零迁移。校验集中在 `ListingService.normalizeVolume(isSet, volumeCount)`：非套装一律归一为 1；套装要求 2-50，否则 `40000 成套书请填写册数（2-50 册）`（`publish` 与 `update`、`MerchantService.batchPublish` / `updateListing` 共用）。**订单/锁定/核销/结算/抽成完全不变**：整套仍是一条 listing，售价＝整套价，成交按一件商品算，这也是选「不拆卖」方案的最大理由（不需要拆单、不需要多卖家）。**缺册的套书允许正常上架**（作者口径），只在表单上提示「缺册的套书也可以正常上架，请在成色描述里写清『原本几册、缺哪一册』」，不加第三个字段。7 张照片硬要求不变，只把提示文案引导成「第 1 张拍 N 册书脊并排的整套合影」。展示：卡片封面右下角「套装 · N 册」角标 + 价格 `/套`；详情页品相行「套装 · 共 N 册（整套出售）」+ 价格 `/ 套`；「我的发布」与商户商品管理同样标「套装 N 册」。部署脚本 `deploy/update-server.sh` 按 `information_schema.COLUMNS` 判断后 `ALTER TABLE biz_listing ADD COLUMN`，幂等可重跑。理由：套装是二手书交易里真实存在的售卖形态，但它只影响「这一件怎么标价、买家该收到几本」，不影响交易模型；把字段放在商品上、把闸门放在一个归一函数里，是改动面最小且不破坏既有订单链路的方式。


25. **服务费由卖方在「确认订单」时按阶梯支付，平台不托管货款**：按 V1.2 需求文档，平台服务费不再从货款里扣，而是卖家确认订单时单独付给平台——`≤10 元 1 元 / 10–20 元 2 元 / 20–30 元 3 元 / 30 元以上 10%`（`OrderService.platformFee()`，落 `biz_orders.commission`）。订单状态改为 `PENDING_PAY（待卖家确认，10 分钟）→ MEET_PENDING（地点时间待确认）→ WAIT_VERIFY（待核销）→ WAIT_CONFIRM（待双方确认，v1.8）→ COMPLETED`：`POST /v1/orders/{orderNo}/confirm` 由**卖家**确认并支付服务费（`PaymentService.chargeOrderFee`），`POST /v1/orders/{orderNo}/meet/change` 卖家改地点时间（**只允许一次**，`meet_change_count`），`POST /v1/orders/{orderNo}/meet/confirm` 买家确认后进入待核销并生成核销码；下单 10 分钟内没人确认，`expire_at` 到期自动关闭；有 `MEET_PENDING` 且 `fee_status='UNPAID'` 的欠费单时不允许确认新订单（`40900 你有 N 笔订单的平台服务费尚未结清`）。取消时 `MEET_PENDING/WAIT_VERIFY` 会调 `PaymentService.refundOrderFee()` 把服务费原路退回（`biz_payment` 记一条 REFUND 流水，订单 `fee_status='REFUNDED'`）。**结算金额改为全额货款**：`biz_settlement.amount = order.amount`，佣金只记在 `commission` 字段做对账。支付渠道做了 provider 化（`app.pay-provider`）：`mock` 立即支付；`wechat` 走 APIv3 Native 扫码（2026-12-07 接入，见第 36 条）；`alipay` 仅占位。流水表 `biz_payment`（`pay_no` 唯一、`scene/status` 索引）同时承载服务费与退款。理由：文档明确「平台不托管资金、服务费卖方付」，货款线下当面结，平台只收服务费；把服务费拆成独立流水后，退款、对账、退服务费都能落到一行记录上，也不会再出现「从卖家货款里扣 5%」和文档打架的情况。

26. **多校：学校字典入库，商品冗余 `school_id`，检索按校过滤**：`sys_school` 扩为「城市/区县/经纬度/批次/层次/标签」，另建 `sys_school_college`（院校）与 `sys_school_major`（专业）两张表，`common/SchoolCatalog.java` 退化为桂林航院的种子与兜底；`biz_listing` 新增 `school_id` + `idx_school_status(school_id,status)`，发布/编辑时 `ListingService.resolveSchoolId(sellerId, courseId)` 按「课程 → 卖家学校 → 1」推导；`/v1/courses`、`/v1/textbooks`、`/v1/listings`、`/v1/recommend` 均可传 `schoolId`，教材经 `sys_course_textbook` 取本校课程 id 再过滤。理由：教材/课程本身是全局共享主数据（同一本高数多校都用），但「这件商品属于哪个学校」决定检索边界，放在 `biz_listing` 上是一次查询就能走索引的写法；若每次 join `sys_course` 判学校，分页列表会退化成慢查询。
27. **距离在 Java 内存算，不在 SQL 里算**：`SchoolService.list(lat, lng)` 一次取全校（目前 3 所，设计上几十所）再用 Haversine（`EARTH_RADIUS_KM=6371.0088`）算 `distanceKm` 并排序，保留 1 位小数，无坐标的排最后；前端默认定位深圳宝安（`22.555,113.883`），可关闭定位。理由：H2 与 MySQL 都没有统一的大地距离函数，SQL 里写 `ACOS/SIN` 公式两边方言不一致，而学校数量是「几十」级别，内存算最简单也最准；真要上千所再改成「先按城市粗筛」。
28. **教务端按学校数据域授权，审核逻辑复用平台那套**：`AcademicService` 不另写状态机，`reviewVerify` 先校验目标用户 `school_id` 属于本校，再委托 `AdminService.verifyStudent`，同时把最新 `sys_verify_record` 置 `PASS/REJECT`（否则列表按状态筛选永远显示 PENDING）。平台管理员保留原 `/v1/admin/users/{id}/verify` 兜底。理由：认证审核只有一套规则，教务只是「谁有权审哪些人」的差异；权限收在 `schoolIdOf` 一处，避免每个接口各写一遍越权判断。
29. **教材批量导入用 CSV/TSV，按 ISBN 与课程号幂等**：`POST /v1/academic/textbooks/import` 收 `{csv}` 文本，列 `isbn,title,author,publisher,edition,price,courseCode`，逗号或制表符分隔、首行表头可省；ISBN 先做 EAN-13 校验位，已存在则跳过创建、只做课程绑定，课程号必须是本校课程（否则记入 `failed` 并继续后面的行），返回 `{created,bound,skipped,failed,total}`。理由：Excel 解析要引入 POI 或让前端读二进制，而 CSV 在浏览器里 `readAsText` 就能拿到；按 ISBN 幂等保证同一个文件重复导入不会造重复教材，失败行带原始文本方便教务改一行重传。
30. **商户会员卖的是「免服务费额度」，不是折扣价**：`MembershipService.buy` 走 `PaymentService.chargeMembership`（`biz_payment.scene='MEMBERSHIP'`）落一条支付流水；生效后 `applyFreeFee(order)` 在**卖家确认订单**时命中：`order.commission=0`、`fee_status='FREE'`、会员 `used_quota+1`，额度用完或过期则回落到阶梯服务费。包月 12 元 12 本、包年 98 元 100 本（`app.membership-*` 可配）。为什么不直接给商品打折：平台收的是服务费，货款归卖家，会员权益只能作用在「平台少收多少」上；把额度记在订单上（`FREE`）而不是渲染时判断，退款与对账才有据可查。
31. **分销只结算直接下线（v1.8 按需求 V1.2 收口），按订单唯一、双方确认才结算**：买家绑定过邀请码（`biz_referral`，`uk_invitee` 一人一次）后，订单 `finishOrder` 时 `ReferralService.settle` 只按 `order.amount × 1%` 给**直接邀请人**，写 `biz_distribution_commission`（`uk_order` 一单一条、`status=SETTLED`）并 `walletService.credit` 入钱包；二级 0.5% 取消，`biz_distribution_commission` 不再写 `level=2` 行（历史行保留）。退款 `cancel` 把该行置 `CANCELLED` 并 `debit` 冲正。分销与运营 1% 提成是两笔钱（`biz_commission` 归运营、`biz_distribution_commission` 归邀请人），不合并。理由：需求明确「A 只享 B 的提成，A 不享 C 的」，多级分润在校园场景里既算不清也没必要；按订单唯一 + 双方确认才结算，避免下单就发钱、退款追不回。
32. **钱包只记「平台欠用户的钱」，提现线下打款、状态机兜底**：`biz_wallet`（`uk_user`）存 `balance/frozen`，所有加减都写 `biz_wallet_flow`（`balance_after` 落库便于对账）；提现申请 `WithdrawService.create` 先 `freeze`（余额 → 冻结），管理员 `pay` 只减冻结（钱已线下打出）、`reject` 解冻回余额。不接代付通道，是因为没有商户号与打款资质，系统能保证「申请-审核-打款」三段可追溯即可。理由：余额是负债，必须与流水一一对应；冻结与打款分开，才不会出现「点了打款但钱没出去、余额却已扣」的假账。
33. **收书用「需求 + 报名单」两张表，不碰现有订单链路**：`biz_recycle_demand`（商户发「收什么书、多少钱、几本」，按 `school_id` 展示）与 `biz_recycle_order`（学生报名，`uk_demand_seller` 防重复，状态 `PENDING→ACCEPTED→COMPLETED`/`CANCELLED`）；`taken` 只统计 `ACCEPTED/COMPLETED`，满额自动 `CLOSED`。收书是「商户向学生收货」，资金与验货在线下完成，和「学生买书」的订单（锁定库存/核销/服务费）语义不同，硬塞进 `biz_orders` 会让状态机同时承担两种交易；拆表后两边互不影响。理由：P2 要的是运营闭环，不是再造一套支付。
34. **推广手记先审后发，运营写、平台审、游客看**：`biz_promo_note` 由运营创建（`PENDING`），管理员 `review` 置 `APPROVED/REJECTED`（可带驳回理由），用户端只查 `APPROVED`；`APPROVED` 后运营不可再改（要改重新提交）。理由：手记带运营身份对外展示，等同平台口径，必须先审；状态机放在一张表上，比「草稿箱 + 发布表」少一次同步。

35. **求购先建待支付草稿、付完发布费才公开（2 元/本）**：`WantService.publish` 先校验交易权限（实名 + 学生）、册数 1–50，落一条 `status='PENDING_PAY'` 的 `biz_want_demand` + `biz_want_image`，再调 `PaymentService.chargeWant` 生成 `biz_payment(scene='WANT', order_id=demand_id)`；mock 通道当场置 `PAID` 并转 `OPEN`，微信通道返回 `code_url`（前端 `/v1/wants/{id}/pay/qr` 出二维码），由回调或 `/v1/wants/{id}/pay/status` 查单经 `PaymentService.markPaid` 条件更新 `PENDING_PAY → OPEN`；**发布费没到账，需求不进广场**（`list` 只查 `OPEN`），15 分钟未付由 `PaymentSyncTask` 关闭并关掉预支付单。图片是选填项（**v1.7 起不限张数**，`biz_want_image` 单独存便于复用上传接口），理由：求购的门槛在「有没有人应征」，逼用户先拍图会劝退；而发布费是撮合资源的对价，必须「钱到才算发布」，否则会出现刷屏的零成本求购。不做退款的口径与加急一致（P3 明确不含退费，后续候选见 docs/09 §11.3）。

36. **加急置顶只影响「综合/最新/最热」，价格排序必须严格**：`biz_listing.boost_until` + `biz_listing_boost`（5 元/3 天，`app.boost-price`/`app.boost-days`，按 `ceil(days/boostDays)` 计费），`ListingService.applySort` 里 `orderByDesc(BizListing::getBoostUntil)` 只加在默认、`newest`、`hot` 三个分支，`price_asc/price_desc` 不加。理由：用户点「价格从低到高」时看到更贵的加急商品排前面会直接判定排序坏了；置顶是曝光权益，不能破坏显式排序。检索列表卡片给「加急」角标，详情页 owner 可购买/续期（`max(now, 原到期) + days`）。

37. **内容审查「先判后落、落库再记审计」，中风险进人工复核**：`AiContentService` 规则版分 HIGH（代考/赌博/色情/诈骗/违禁品等 → 直接 `40000` 拒绝发布）、MID（「加微信付款」「脱离平台」等 → 放行但写 `sys_content_audit.status='REVIEW'` 并给商品打待复核标记）、LOW（PASS）。发布链路必须是 `assertAllowed(text)` 预检 → `insert` → `audit("LISTING", l.getId(), ...)`：早期写成插入前 `checkOrReject(...,0L,...)`，导致审计表 `biz_id` 恒为 0、后台驳回点不到具体商品（flows 实测踩到）。后台 `POST /admin/audits/{id}/review` 驳回且 `bizType=LISTING` 时把商品置 `REJECTED` 并写下架理由。理由：高危内容不能进库（否则下架前已可被检索），中危内容既不能一律拦死（误伤正常描述）又要留痕可追；审计记录必须绑定真实 bizId 才能形成「发布 → 复核 → 驳回下架」闭环。

38. **封禁用独立表 + `sys_user.status='FROZEN'`，日志表统一记账**：`sys_user_ban`（`days=0` 表示永久、`status ACTIVE|RELEASED`）与 `AdminService.ban/unban` 同时改 `sys_user.status`；已 FROZEN 再封 `40900`，解封置 `NORMAL` 并把生效中封禁改 `RELEASED`。所有管理动作写 `sys_admin_log`（`USER_VERIFY_APPROVE`、`AUDIT_APPROVE`/`AUDIT_REJECT`、`BAN_USER`/`UNBAN_USER`、`SETTLE_OPERATOR` 等），后台「操作日志」页可查。理由：`FROZEN` 是登录闸门（`AuthService` 直接拒），封禁表是「为什么封、封多久、谁解的」的凭据；两处必须同一动作写入，不能只改一处。到期自动解封**尚未做**（需定时任务，见 docs/09 §11.3）。

39. **OSS 与 AI 都先留 provider 位，不把凭证写进代码**：`FileStorageService` 按 `app.upload-provider=LOCAL|OSS` 分流，LOCAL 落 `app.upload-dir` 返回 `/api/v1/files/{month}/{name}`；OSS 缺 `endpoint/bucket/AccessKey` 直接 `40000` 说明缺哪项，配置齐但 SDK 未接也明确报「通道已预留」。`AiContentService`/`DiscoveryService` 同理（`app.ai-provider=RULE`，规则版；真实模型待接）。理由：毕业设计没有 OSS 账号与模型额度，但架构必须允许「改配置就切换」，否则演示与上线两套代码；错误信息要能指导运维补配置，而不是 500。

40. **微信支付只收平台服务费：先落流水再推进订单，回调 + 查单双保险**：`wechat` 通道下 `PaymentService.chargeOrderFee` 调 `WechatPayGateway.prepay`（APIv3 Native，`wechatpay-java 0.2.17`），`code_url` 存 `biz_payment.pay_url`，订单 `fee_status='PAYING'` 且**停在 `PENDING_PAY`**；只有 `markPaid` 用 `UPDATE ... WHERE status='CREATED'` 条件更新成功，才把订单推进到 `MEET_PENDING` 并通知买家（并发只落一次账）。回调 `POST /v1/pay/wechat/notify` 走 `NotificationParser` 验签 + 解密，校验 appid/mchid 与金额；回调丢失由 `PaymentSyncTask`（2 分钟扫一次）和前端轮询 `GET /v1/orders/{orderNo}/pay/status`（3 秒节流）调 `queryAndSync` 兜底；`closeOrder` 会顺带关掉预支付单，避免用户对着已取消订单付款。退款真调 `RefundService`，失败不阻断取消，但记 error 并通知卖家「退款处理中」。凭证 6 项放 gitignored 的 `application-wechat-local.yml`，私钥走 `classpath:cert/apiclient_key.pem`（`*.pem` 已忽略）。理由：拿不到「支付成功」回执就不能把订单推进到待见面，否则等于没付钱也发货；回调会丢，必须有查单兜底；凭证必须可切换，换商户号只改配置不改代码。
    **2026-12-07 真实商户号进度**：作者提供 `1558950191` / `wx74862e0dfcf69954`，手写签名预下单实测 **200 + code_url**（商户号可用），但 `/v3/certificates` 返回 401「商户证书已过期」，判断是**微信支付公钥模式**；`WechatPayGateway` 已支持 `app.wechat-public-key-id` + `wechat-public-key-path`（有则用 `RSAPublicKeyConfig`，否则平台证书模式），并新增 `available()` 与 `GET /v1/pay/methods`，前端微信不可用时把渠道按钮置灰只留沙箱支付。当前 `pay-provider` 仍 `mock`（作者选择稍后再接），公钥到位后改 yml 两项 + 切 `wechat` 即真扫码，无需改代码。

41. **求购升级：ISBN 优先匹配、图片不限张数、到期提醒与自动关闭、重新发布复用原表单**：`biz_want_demand` 新增 `isbn`、`condition_level`、`video_url`、`expire_at`、`remind_at`、`reminded` 六列（只补列不增表，仍 57 张），发布页与「发布书籍」对齐：ISBN（可调 `/v1/isbn/{isbn}` 回填书名）、成色 picker、截止时间（默认 7 天、1 小时~60 天）、图片不限张数、视频选填。应征不再无条件可点：`GET /v1/wants/{id}/matches` 从**卖家自己的在售商品**里匹配——求购填了 ISBN 就按 `sys_textbook.isbn13` 精确比，没填才按书名包含（`listing.title` 或教材名）；列表卡片的 `myMatchCount` 一次批量算好，`0` 时前端只显示「暂无匹配的在售书」，`reply` 也再校验一次（无匹配 `40900`、选错商品 `40000`），**手动报价保留**（默认取所选商品价，可改）。到期由 `WantExpireTask`（每分钟）+ `list`/`mine` 入口的 `sweepExpired()` 处理：`remind_at` 到点推一次「即将到期」站内信（`reminded=1` 防重复），过期置 `CLOSED` 并通知买家；`CLOSED` 项在「我的求购」显示「重新发布」，前端把 ISBN/成色/价格/册数/备注/图片/视频整份预填，**重新走一次发布与付费**（不复活旧单）。编辑商品视频丢失的修法：后端 `ListingService.update` 本来就是 `videoUrl != null` 才覆盖（实测保持不变），前端 `PublishView.vue` 另加 `originalVideo` 兜底，提交 `videoUrl.value || originalVideo.value`，并提示「原视频已保留」。理由：求购的核心是「有没有人能立刻卖给他」，拿卖家的在售库存做匹配比让所有人盲报价有效；到期不清理会积累死单，而「重新发布」比恢复旧单更简单也更符合收费口径；图片不限张数是作者明确要求（求购是选填项，不该被数量卡住）。

42. **求购发布费必须先选支付渠道、验证到账才发布**：`web/src/views/WantsView.vue` 的「确认发布」不再直接提交——先校验表单，再弹「选择支付渠道」，选定后才 `POST /v1/wants {channel}`。**渠道只有微信支付一种**（2026-12-09 按作者要求删掉「沙箱支付（演示）」）：未开通时按钮置灰并写明「暂时不能发布求购」，`payWithChannel` 只接受 `WECHAT`，不可用时直接 Toast 且**不发下单请求**；「我的求购 → 去支付」「重新获取二维码」同样先判可用性。微信返回 `needPay` + 二维码，轮询 `GET /v1/wants/{id}/pay/status` 直到 `demandStatus='OPEN'` 才算成功，中途退出/未支付/二维码过期都保持「未发布」；下单失败、状态异常一律提示「支付失败，求购未发布」，表单保留可重试。后端 `publish` 的 `@Transactional` 会把需求与支付流水一起回滚，不留下半成品；用户中途关掉二维码则需求保留 `PENDING_PAY`，可在「我的求购 → 继续支付」完成。理由：发布费是撮合资源的对价，必须「钱到账才算发布」；沙箱通道会让没付钱也显示成功，演示与真实口径不一致，所以宁可暂时不能发布也不给假成功。

43. **浏览学校跟着账号走，不跟着设备定位走**：推荐与找书都按「当前浏览学校」过滤（`request.js` 给 `/v1/listings`、`/v1/courses`、`/v1/textbooks`、`/v1/recommend` 自动带 `schoolId`），而这个学校原来只存 `localStorage` 并由定位默认推出来。换设备/清缓存后定位不同，同一账号就会落到不同学校，PC 与手机看到的书完全不一样（线上桂航 14 本、深大 2 本）。修法：`web/src/store/school.js` 新增 `adoptUserSchool(user)`，在登录、`fetchMe`、改资料、认证与 App 启动时把浏览学校对齐**账号资料里的 `schoolId`**；用户在首页/资料页手动切换学校时记 `tl_school_manual`，此后本设备不再被覆盖。理由：账号学校是跨设备唯一稳定的锚点，定位只适合未登录游客；手动切换要保留，否则用户想看别的学校就永远切不回去。

44. **交易闭环按需求 V1.2 补齐：核销不等于完成**：卖家核销只把订单推进到 `WAIT_CONFIRM`，买家与卖家各自 `POST /v1/orders/{orderNo}/confirm-complete` 一次才 `COMPLETED` 并结算；`auto_complete_at = sign_at + 24h`，`closeExpiredOrders` 每分钟兜底自动完成。买家必须到场签到：`POST /v1/orders/{orderNo}/buyer-sign` 带现场照与经纬度，`distanceMeters()` 按「自提点 → 商品学校」参考点用 Haversine 算，>2000 米拒绝，距离落 `sign_distance_m` 作凭据。取书地点与时间回到商品上（`biz_listing.pickup_place / pickup_time`，发布与编辑都必填，时间不得早于当前），不再只靠下单时选自提点。取消扣分按「约定前 5 分钟至后 30 分钟」这一窄窗口记 `CANCEL_NEAR_MEET` 扣 1 分，其他时段仍按责任扣 3 分。检索新增 `scope=school|city|province|nation`，按学校 `city/province` 展开可见学校集合。分销只结算直接下线 1%，二级 0.5% 取消（`biz_distribution_commission` 不再写二级行）。理由：需求明确「双方点完成」「不到场不算成交」「同一个学校才叫校内」，把完成与结算绑定到双方动作、把到场校验做成服务端距离判定，比前端提示更能兜住纠纷；扣分只惩罚「约好了临时放鸽子」这一种行为，避免正常取消也被重罚。

45. **底部导航按「谁需要我处理」排序：找书下架、订单居中前移、消息统一收件箱**：个体端 `web/src/App.vue` 的 `TABS` 改为 `首页 / 订单 / 发布 / 消息 / 我的`（`/search` 页面保留，入口在首页与空态「去找书」）；商品详情等原来的「找书」Tab 位置让给订单。`消息` 由新建的 `web/src/views/MessagesView.vue` 承担：私信会话与站内通知合并成一条按时间倒序的时间线，chips 可切「全部 / 私信 / 消息通知」，`?tab=chat|notice` 深链可选（「我的」页的「私信」「私信会话」仍指 `/messages?tab=chat`，通知仍是 `/notices`）；原 `ConversationsView` 迁到 `/conversations` 保留可用。角标口径：`消息` = `msgUnread + unread`（`GET /v1/conversations/unread-count` 新接口 + `noticeApi.unreadCount`），`订单` = `GET /v1/orders/action-count` 的 `total`（`OrderService.ACTIVE_STATUS`：PENDING_PAY/MEET_PENDING/WAIT_VERIFY/WAIT_CONFIRM/REFUNDING/REFUND_AGREED/ARBITRATING，已完成/已关闭/已退款不计），商户端 `MerchantTabbar` 同样去掉「店铺」（工作台页已有「查看店铺主页」），换成 `工作台 / 商品 / 订单 / 消息 / 结算`，订单角标走 `GET /v1/merchant/orders/action-count` 并同样叠加消息未读。角标刷新集中在 `web/src/store/user.js` 的 `refreshBadges()`（`Promise.allSettled`，单项失败不打断），`App.vue` 登录后 60 秒轮询、`visibilitychange` 与进入 `/orders`、`/messages` 时各补一次；`logout()` 清零四个计数。理由：用户的原话是「有新的消息和需要我处理的订单动作时在右上角出红圆」——所以订单角标只数进行中，消息角标把「私信」和「通知」两个未读数相加，避免同一件事在底部出现两个红点，也让商户端与个体端口径一致。

46. **移动端跳转支付、PC 只出二维码**：作者要求「移动网页端和移动 App 端能跳转，PC 网页仅展示付款二维码通道」。做法：订单 `POST /v1/orders/{orderNo}/confirm`、求购 `POST /v1/wants` 与 `POST /v1/wants/{id}/pay` 都新增可选 `client`（`PC|MOBILE|APP`，默认 PC；前端由 `web/src/utils/client.js` 的 `clientTag()` 统一带上，`request.js` 另加 `X-Cloud-Client` 头）。渠道规则：PC + `ALIPAY` 直接 `40900 PC 网页端仅支持微信扫码支付…`；MOBILE/APP + `ALIPAY` 走 `alipay.trade.wap.pay`（`AlipayGateway.wapPay()`，`pay_url` 为收银台跳转链接，回跳只落 `biz_payment.return_url`，App 内不跟随）；MOBILE + `WECHAT` 在 `app.wechat-pay-mode=h5` 且商户已开通 H5 时走 `WechatPayGateway.prepayH5()` 返回 `h5_url`，未开通 H5 则回落 Native 二维码（避免手机端只看到「请用微信扫码」）。统一响应形态：`payMode=native|h5|alipay_wap` + `qrImage`（native）或 `redirectUrl`（跳转）。前端 `OrderDetailView.vue` / `WantsView.vue` 顶部先拉 `GET /v1/pay/methods`（新增 `alipay/alipayWap/alipayHint` 与 `wechatPayMode`）：移动端多渠道弹选择、单渠道直接下单，命中 `redirectUrl` 写 `sessionStorage.tl_pending_pay` 后 `location.href` 跳收银台，返回时 `resumePendingPay()` 查单提示，微信内置浏览器里只提示「点右上角在浏览器打开」；PC 仍只出二维码。落库：`biz_payment.pay_url` 由 512 放宽到 1200（支付宝 WAP 链接约 1KB），`DataInitializer.migratePaymentPayUrl()` 与 `deploy/update-server.sh` 都做幂等扩容；`PaymentService.queryAndSync()` 对 `ALIPAY` 走 `alipay.trade.query` 查单、`refundOrderFee()` 走 `alipay.trade.refund`、`PaymentSyncTask` 同扫微信与支付宝；回调 `POST /v1/pay/alipay/notify` 用 RSA2 验签后 `markPaid`（验签失败返回纯文本 `failure`），配置键 `APP_ALIPAY_APP_ID/PRIVATE_KEY_PATH/PUBLIC_KEY_PATH/NOTIFY_URL/RETURN_URL` 已进 `docker-compose.yml` 与 `deploy/env.example`。未配置时 `/v1/pay/methods` 返回 `alipay=false`，前端自动隐藏支付宝按钮。理由：二维码在 PC 上合适，手机端让用户「用手机扫自己屏幕上的码」是死路，所以必须按客户端分渠道；但微信 H5 与支付宝 WAP 都要求已备案 HTTPS 域名并开通对应产品权限，因此保留 `payMode` 回落，配置不齐时宁可只出二维码也不报错。**2026-12-13 实测**：`alipay_wap` 下单返回 `feeStatus=PAYING` 且 `/pay/qr` 带 `redirectUrl`、无 `qrImage`；PC+ALIPAY 被 40900 拒绝；回调篡改签名返回 `failure`；`mvnw test` 82/82、`smoke.ps1` 17/17。



47. **绑定交易账户只是收款信息与默认渠道提示，平台仍不代收货款**：作者要求「在『我的』里新增绑定交易账户，可选微信或支付宝；后续需要支付时系统自动按卖家已绑定的账户选，二者都有优先微信；选择不代表锁定，买家支付时能自由更改渠道」。口径（作者确认）：只记录卖家偏好渠道与收款信息，服务费仍由卖家付、买家只负责付货款。实现：`sys_user.pay_wechat_account / pay_alipay_account`（VARCHAR(64) 默认空串，`db/schema.sql` + `tools/gen-h2-schema.js` 生成；线上 `deploy/update-server.sh` 与 `DataInitializer.migrateUserPayAccounts()` 幂等补列）。接口 `GET/PUT /v1/auth/pay-accounts`（`AuthService.payAccounts / updatePayAccounts / payAccountsView / preferredChannel`，trim + ≤64 字符 + 禁空白；返回 `{wechat,alipay,preferred}`，都有则 `WECHAT`）。订单详情 `OrderService.detail` 额外返回卖家 `sellerPayWechat/sellerPayAlipay/sellerPayPreferred`（`BizOrders` 的 `@TableField(exist=false)` 字段），买家在 `OrderDetailView.vue` 的「卖家收款方式」卡里看到两种账号、优先渠道标「建议优先」，文案写清「货款线下支付给卖家本人，平台不代收，付款时自行选择」。前端入口：`web/src/views/PayAccountsView.vue`（路由 `/pay-accounts`，`MineView` 菜单「绑定交易账户」），支持保存与清空。理由：平台没有代收货款资质、也不托管资金，绑定只能作为线下收款的沟通信息；若做成「按账户锁定渠道」就等于替用户承诺收款方式，买家想换反而被系统拦住——所以只给建议、不锁渠道。

48. **书籍补充信息（副标题/版次/出版日期/ISBN-10/分类/内容简介）落在商品上、全部选填**：作者要求「把这些都加入表单，不过这些目前设为选填」（这里的「这些」指 ISBN 识别能拿到、但发布表单原来没用到的字段）。实现：`biz_listing` 新增 `book_subtitle/book_edition/book_pub_date/book_isbn10/book_category/book_gist`（`db/schema.sql` + `tools/gen-h2-schema.js` 生成；线上 `deploy/update-server.sh` 与 `DataInitializer.migrateListingBookMeta()` 幂等补列，老数据零迁移）；`ListingService.publish/update` 增加带这 6 个参数的完整签名（旧签名委托传 null，`update` 只在非 null 时覆盖，快捷改价不会清空），`ListingController` 的 `PublishReq/UpdateReq` 同步加字段；`PublishView.vue` 在书名/作者/出版社下方新增 6 个选填输入，「查询」ISBN 时按 `subtitle/edition/pubDate/isbn10/category/gist` 回填（本地库只有 edition/category，第三方库更全），编辑页整表单带回；`ListingDetailView.vue` 的「教材参数」加副标题/出版日期/ISBN-10/分类（版次优先用商品上的），内容简介单独成卡（`white-space: pre-wrap`）。**不加「封面图」输入**：发布硬性要求 7 张实拍图、封面固定取第一张，再加一个第三方封面字段会与验货凭据打架（答复作者时已说明）。理由：这些是「这本书到底是什么版本」的补充识别信息，放在商品上（同一本教材不同卖家可能版本不同）比改教材主数据安全；选填是因为二手书卖家往往只认书背上的书名/定价，强制填会劝退发布。

49. **自提点用户自建、发布取书地点改下拉、照片底线 1 张**：作者要求（2026-12-13）：「我的 → 自提点」里用户能自行新增地址；发布新书的「取书地点」由手填改为下拉，选项是自己的自提点；详情页展示取书地点与取书时间；教材照片不再强制 7 张，底线 1 张，原 7 张改为提示建议。实现：`biz_pickup_point` 加 `owner_id`（0=平台公共自提点，用户自建为 `sys_user.id`，`idx_owner`），`PickupService.list()` 只返回公共点，新增 `myPoints/addMyPoint/deleteMyPoint`（名字默认「我的取书点」、≤64 字符，地址必填 ≤128，学校默认 1，营业时间/经纬度可空、`capacity_limit=0`、`managerId=0`，删除只许本人，否则 `40400 取书点不存在`）；`MyPickupController` 提供 `GET/POST /v1/my-pickup-points`、`DELETE /v1/my-pickup-points/{id}`；`DataInitializer.migratePickupPointOwner()` 与 `deploy/update-server.sh` 幂等补列。前端：`PickupPointsView.vue` 上半区「我的取书点」可新增/删除（`pickupApi.mine/addMine/removeMine`），下半区平台自提点仍只读；`PublishView.vue` 的「取书地点」从输入框改为只读 `van-field` + `van-picker`，点开加载本人自提点并自动选中；没有自提点或想加新的时，**在发布页内直接弹「新增取书地点」**（名称/地址 + 保存并使用，`pickupApi.addMyPoint` 后回填 `form.pickupPlace`），不再跳 `/pickup`——跳转会把已填的书名/价格/照片整表单清空（作者 2026-12-13 报的 bug）；`ListingDetailView.vue` 的「交易信息」新增「取书地点」「取书时间」（`pickupPlace/pickupTime`，时间格式化为 `YYYY-MM-DD HH:mm`）。照片：`ListingService.REQUIRED_IMAGES = 1`、`SUGGESTED_IMAGES = 7`，校验文案改为「请至少上传 1 张教材照片（建议 7 张：封面、封底、版权页 + 4 张内页），当前 N 张」；`PublishView` 照片区与商户批量上架口径一致（作者 2026-12-13 补充）：不再摆 7 个固定槽位，改为缩略图网格 + 一个常驻「+ 上传图片」框（`multiple` 多选、可反复追加、每张可删、第一张标「封面」、超过 10MB 跳过），底线 1 张，`photoCount` 即已传张数，提交直接 `images: photos`（不再调 `savePhotos` 补类型）。理由：取书地点绑到卖家自己维护的自提点，比每次手打地址更一致、也不会写错；详情展示取书时间让买家下单前能核对；照片从硬性 7 张放宽到 1 张是作者明确要求，但仍用建议文案保留「拍全验货凭据」的引导。

50. **待核销货款收款：卖家发起、双方各自确认后才允许核销（平台不代收、不绑定金额）**：作者 2026-12-13 定口径「目前没有支付资质，先不绑定金额，拉起支付仅跳转至微信/支付宝打开收款码」。实现：`sys_user` 加 `pay_wechat_qr/pay_alipay_qr`（卖家在「绑定交易账户」页上传收款码截图，`fileApi.upload` 后只存地址），`biz_orders` 加 `collect_started_at/collect_channel/collect_buyer_at/collect_seller_at`；`OrderService.collect(卖家, orderNo, channel)`（仅 `WAIT_VERIFY`、渠道只接受 WECHAT/ALIPAY、缺省取卖家绑定偏好，通知买家）与 `confirmCollect(...)`（买家写 `collect_buyer_at`、卖家写 `collect_seller_at`，两栏都齐后双向通知「货款已确认」），`verify()` 在状态校验后加闸门「买卖双方确认货款已结清后才能核销」，`detail()` 额外返回 `sellerPayWechatQr/sellerPayAlipayQr`；接口 `POST /v1/orders/{orderNo}/collect`、`POST /v1/orders/{orderNo}/collect/confirm`。前端 `OrderDetailView.vue` 在 `WAIT_VERIFY` 增加「货款收款」卡：应付金额=订单成交价、卖家「发起收款」、收款码图片（点击预览）、账号、渠道切换（**双账户默认微信、单账户默认该账户**；发起后卖家可在「微信 / 支付宝」间切换，切换即 `collect(channel)` 重新发起；买家已确认付款后前后端都禁止再换）；「我已付款」/「我已收到款」与双方确认状态；核销按钮在双方确认前 `disabled`；卖家按钮文案「拉起支付（微信/支付宝收款码）」，点击后卡片内直接展示平台保存的收款码图片；移动端**只有买家**看到「去支付（打开微信扫一扫）」按钮（`weixin://scanqrcode`、`alipays://platformapi/startapp?appId=20000056`；Android 优先 `intent://……#Intent;package=com.tencent.mm` / `com.eg.android.AlipayGphone`，iOS 走自定义 scheme；跳转按顺序多试（微信 `intent://` → `weixin://scanqrcode` → `weixin://dl/scan`，支付宝 `intent://` → `alipays://` → `alipay://`，每 700ms 试下一个，页面失焦/隐藏即视为成功；2.4 秒仍在本页则弹出底部引导「没能直接打开微信/支付宝」）；微信内置浏览器里同样直接弹出引导（说明长按识别，或点右上角在浏览器打开）），卖家不显示跳转按钮，桌面端两者都不显示；**跳转成功与否只取决于浏览器/系统是否放行 scheme，与支付资质无关**（这里没有调用任何支付下单接口）；这两个 scheme 只能打开 App 的「扫一扫」，**打不开卖家那张静态收款码、也带不了金额**，所以卡片上另写了「长按识别 / 保存图片后用扫一扫 → 相册」的替代路径，并给移动端买家加了「保存收款码到相册」按钮（`fetch` blob 下载，失败退回大图预览）与底部引导弹层（四步说明：保存 → 打开 App 扫一扫 → 相册选图 → 核对金额付款）；无金额绑定、无资金流、平台不代收；后续接入商户号/服务商后再升级为真收款。测试同步：`OrderFlowTest` 新增 1 条闸门用例（83 条）、`tools/flows.mjs` 新增「卖家发起收款 → 双方确认货款」等 2 步（165 条），`smoke.ps1`/`e2e-trade.ps1` 在核销前补 collect + 两次 confirm。理由：个人收款码是静态码、带不了金额，平台又没有支付资质，所以只能「展示卖家收款码 + 双方各自确认」；把「确认已结清」做成核销前置闸门，既保留线下当面结清的口径，也避免一方没付款就被核销。

51. **发起对话先发商品/订单信息卡（去重）、下单不再选自提点**：作者 2026-12-13 两条要求：①从商品详情或订单向卖家（对方）发起对话时，先查这条会话里有没有发过该商品/订单信息，发过就静默进入，没发过就弹窗询问「发送商品信息 / 直接聊天」；②买家点「我想要」不再弹自提点单选，改为「立即下单 → 确认下单」，取书地点/时间以卖家发布时填写的为准。实现：消息类型白名单 `ExtraTradeService.MESSAGE_TYPES` 增加 `LISTING_CARD/ORDER_CARD`（`biz_message.msg_type` 注释同步，`ChatView.vue` 的 `isCard/cardTitle/cardIcon` 加卡片样式，商品/订单卡不显示「关联单号」）；新增 `GET /v1/conversations/{id}/card-sent?type=LISTING_CARD|ORDER_CARD&refId=`（`ExtraTradeService.cardSent`：只允许这两种类型，refId 缺失/≤0 先 `@RequestParam(required=false)` 再 `40000 缺少关联信息`，非参与人 `40300`；商品卡 `refId=listingId`、订单卡 `refId=orderId`，与 `send` 写入的 `ref_id` 一致）；前端 `conversationApi.cardSent`，`ListingDetailView.openChat()` 与 `OrderDetailView.openChat()` 在 `router.push` 前调它，`showConfirmDialog` 确认后 `conversationApi.send({type:'LISTING_CARD'|'ORDER_CARD', content, extra:String(refId)})`，发送失败不挡进入对话。下单：`ListingDetailView` 删除自提点单选（`points/selectedPointId/loadPoints/pickupApi`），弹层改「确认订单」卡（教材/价格/取书地点=卖家填写的 `pickupPlace`、取书时间=`pickupTimeText`、卖家），`orderApi.create({listingId, requestId})` 不再传 `pointId`；后端 `OrderService.create` 在 `pointId` 为空/0 时回退 `listing.pickupPlace/pickupTime` 写 `order.meetPlace/meetTime`（卖家时间缺失则留空，约见可再改）。验证：`mvnw test` 83/83、`tools/flows.mjs` 165/165、临时脚本 `tools/_chatcard_test.mjs` 19 项全 PASS（下单地点时间、卡片发送前后、非法类型与缺参 40000、参与人校验）。理由：卖家每天接多个买家，不先发商品/订单根本不知道在聊哪一本/哪一单；去重查询放在发消息前而不是进入会话后，才能做到「已发过则无事发生」。下单去掉选自提点是因为卖家已经把自己维护的取书点写进商品，再让买家选一次既重复又能选出不一致的地点。

52. **商户核销打通 + 售后仅退款带金额与拒绝原因 + 平台后台手机适配**：2026-12-17 作者四条反馈（商户不能核销、平台端手机糊、售后改为仅退款可填金额且不超过商品价并填理由、卖家拒绝退款必须填原因）。实现：①**商户核销**——`ListingService.publish` 落库写 `merchant_id`（seller 的商户归属），`OrderService.create` 兜底 seller 的 `merchantId`；`MerchantService` 的 listing/order 过滤改为 `merchant_id = 当前商户 or seller_id = 当前用户`（历史数据也查得到），`deploy/update-server.sh` + `DataInitializer` 幂等回填 `biz_listing.merchant_id`；`flows.mjs` 第 10 段新增「商户上架商品被下单后出现在商户订单且商户可用核销码核销」。②**平台后台手机适配**——`admin/src/layout/index.vue` 加移动端抽屉导航、`@media (max-width: 768px)` 响应式（100dvh 纵向布局、表格横向滚动、统计/图表单列、字号与 `text-size-adjust` 修正），`admin/src/styles/index.css` 加媒体查询与 `mobile-nav-drawer` 样式；原因是平台端只有桌面布局，手机浏览器强制缩放/挤压导致内容糊。③**售后只退款**——`OrderService.applyRefund` 强制 `amount` 必填、`>0`、`≤order.amount`（超额 `40000 退款金额不能超过订单金额 ¥xx`）、`reason` 必填、`refundType` 归一 `REFUND_ONLY`，`agreeRefund` 直接置 `REFUNDED` 并 `markRefunded`；`BizRefund` 增 `reject_reason` 列（`db/schema.sql`、`schema-h2.sql`、`deploy/update-server.sh` 幂等加列 + `DataInitializer.migrateRefundRejectReason`）；`OrderController.RefundReq` 增加 `amount`。④**拒绝原因**——`OrderService.rejectRefund` 必填 `reason`（≤200）落 `reject_reason` 并通知买家带原因；买家端 `OrderDetailView.vue` 申请退款弹窗改金额 + 理由输入、卖家端拒绝弹窗必填原因，`OrdersView.vue`/`ListingDetailView.vue` 同步去掉退货类型文案。验证（2026-12-17）：`mvnw -B test` **84/84**、`smoke.ps1` **18/18**、`e2e-trade.ps1`（mock 8090）**23/23**、`flows.mjs`（mock 8090）**169/169**、`web` 与 `admin` `pnpm build` 通过。理由：商户订单看不到是因为商品/订单没有 `merchant_id` 归属，前端核销入口本身没问题；个人商户的历史商品必须靠兜底查询而不是一次性迁移；退款金额与拒绝原因是买卖双方协商凭据，必须落库并在列表/详情返回。

53. **平台后台手机端表格统一转卡片（2026-12-17 二次修复）**：截图显示「运营人员」等宽表在 390px 下被 Element Plus `fixed="right"` 操作列 sticky 覆盖、右侧多列看不到。修法不做每页适配：`admin/src/utils/mobile-table.js` 安装 `MutationObserver`，把表头列名写入每个 `td` 的 `data-mobile-label` 并在 `.el-table` 根节点打 `data-mobile-cards` 属性（不能用 class，Vue 更新根节点 class 会覆盖外部添加的 class）；`admin/src/styles/index.css` 在 `@media (max-width:768px)` 下按 `.el-table[data-mobile-cards]` 隐藏表头、行转 block 卡片、单元格改为「标签 + 值」两列、固定列改为 `position: static`。桌面端媒体查询不生效，1440px 下表格列宽不变。原因：宽表靠横向滚动加 sticky 操作列在手机上看起来像错位；卡片化让每列标签与值完整可读，20 个含表格的后台页面自动生效。验证：390×844 检查 12 个页面无横向溢出、卡片列完整，1440×900 列宽不变，`pnpm --dir admin build` 通过。

## 8. 踩坑清单（都是实际踩过的，别再踩）

| 现象 | 原因 / 修法 |
| --- | --- |
| 所有接口 50000 `BadSqlGrammarException` | H2 库文件在仓库根 `data/`，删错目录；或改表后没重跑 `gen-h2-schema.js` |
| `mvn package` 报 `Unable to rename ... .jar.original` | 旧服务还占着 jar，先停 8088 上的 java |
| 中文乱码 / 中文比较永远不等 | PS 5.1 把**无 BOM 的 UTF-8 .ps1** 按 GBK 读；脚本必须 UTF-8 **with BOM**，并设 `[Console]::OutputEncoding` |
| `java -version` / Maven 输出让脚本直接中断 | `$ErrorActionPreference="Stop"` + 原生程序写 stderr → `NativeCommandError`；改 `Continue` 并显式查 `$LASTEXITCODE` |
| 脚本赋值 `$home` / `$args` 报只读 | PowerShell 自动变量，改名（`$sdkPath` / `$javaArgs`） |
| IDEA 里"无法解析 pnpm 软件包管理器" | 本机 pnpm 非标准安装；`.run` 配置里 `<package-manager value="npm" />` 或改 Settings → Node.js → Package manager |
| 前端白屏、`main.js` 首行是 `import ... from 'vue'` | Vite 没转换源码；**停服 → 删 `{web,admin}/node_modules/.vite` → 重启**（运行中删缓存会把旧进程搞坏） |
| `git commit -m` 含 `{}`/引号报 `Invalid path` | 用 `-F 消息文件`；且消息文件用 `[IO.File]::WriteAllText(..., UTF8Encoding($false))` 避免 BOM 前导零宽字符 |
| `python tools/md2docx.py` 生成的 Word 表格错位 | 只支持本项目约定的 markdown 子集，改 md 后重跑即可 |
| 手机上点「扫码 / 上传照片 / 换头像」毫无反应 | 隐藏的文件输入用 `display:none` 时，iOS Safari 与部分安卓 WebView 会静默吞掉 `.click()`。用 `.sr-file`（`position:absolute; 1px; clip; opacity:0`），或直接把 `<input>` 放进 `<label>` 里 |
| PC 能点、手机点不到 | 装饰层（`.card::after` 圆环、`.van-pull-refresh__head`）绝对定位压住按钮且没设 `pointer-events:none` |
| 无头 Edge 打开 HTTP 地址全是 `chrome-error://chromewebdata` | 新版 Edge 默认 HTTPS 升级；启动参数加 `--disable-features=HttpsUpgrades,HttpsFirstModeV2,HttpsFirstBalancedModeAutoEnable` |
| 阿里云控制台里点任何按钮都没反应 | 上面压着一层看不见的 `.ercNetworkV2-modal-wrap`（内容常是「未查询到当前安全组信息，将返回安全组列表」）。先 `elementFromPoint` 看命中的是谁，再点弹层里的「关闭/确定」；也别用直接 goto 详情页 URL 的方式进来，要先从列表页点「管理规则」。另外：`<a>` 要用 `evaluate(() => a.click())`，`<button><a>…</a></button>` 要点里面的 `a`，坐标点击经常无效 |
| 安全组规则填不进「访问来源」 | 它是 rc-select 组合控件：必须先**用鼠标点输入框**（`input.ercNetworkV2-select-selection-search-input`，宽 2px）再 `keyboard.type('0.0.0.0/0')`，出现建议「0.0.0.0/0（任何位置）」后按 `Enter`；`fill()` / JS 设值 / `Escape`（会关整个抽屉）都不行。端口可以在「快捷配置 → Web HTTPS 流量访问」里一键填成 `HTTPS(443)` |
| 浏览器里接口 403 `Invalid CORS request`，手机端提示「网络异常，请稍后重试」 | 浏览器对**同源**的 POST/PUT/DELETE 也会带 `Origin`，而 Spring MVC 的 `addCorsMappings` 是静态映射：只要注册过（默认列表含 localhost），任何带 Origin 的请求都会比对白名单，不在列表里直接 403 → 同源部署也会被拦，curl 却正常。修法是动态判同源：`common/SameOriginCorsFilter` 按 `Origin` 的 host 与请求 Host 比对，同源放行、跨域才查 `app.cors-allowed-origins`（2026-11-30 线上 HTTPS 域名上线后踩到） |
| 打开选择器立刻报 `TypeError: Cannot use 'in' operator to search for 'children' in 文本` | Vant 4 的 `van-picker` 只接受 `{ text, value }` 对象数组（内部 `getColumnsType` 做 `'children' in firstColumn`，字符串会抛错）。别传 `['管理学院', ...]`，统一 `list.map((x) => ({ text: x, value: x }))`，`@confirm` 取 `selectedValues[0]` |
| 接口报 `50000 服务器内部错误：NullPointerException`，栈里是 `ImmutableCollections$ListN.indexOf` | `List.of(...).contains(null)` 会抛 NPE（不可变集合拒绝 null 查询）。凡是 `CONDITIONS.contains(condition)` 这类校验，必须先 `condition == null` 判断再 contains（`ListingService.publish` 曾因此把「缺品相」变成 50000，2026-12-01 修） |
| ISBN 查询「两个不同的号识别出同一本书」 | 云市场「ISBN 标准书号查询」对不存在的号**不报错**，而是模糊匹配回落成同一本（实测 `1234567890` / `1234567899` 都返回 `9781234567897`《Share That Knowledge!》）。`service/IsbnService.java` 现在先自己校验（13 位算 EAN-13 校验位；10 位校验 ISBN-10 并换算成 13 位，末位可 X），再查本地教材库 → 第三方；上游返回的 ISBN 与请求不一致时按「未收录」返回并提示手填，绝不把别的书塞进发布表单（2026-12-01 修，`IsbnServiceTest` 12 条钉住）；识别到库外新书时 `POST /v1/textbooks/from-isbn` 按 ISBN 幂等落成教材库条目再发布 |
| MySQL 里中文 DEFAULT 变乱码（`å…¬å…±è¯¾`） | `db/schema.sql` 的 `DEFAULT '公共课'` 在容器初始化时按非 utf8mb4 客户端导入，默认值本身存成了乱码，新建行不写该列就带上乱码。修法：代码里显式写值（`IsbnService` 入库固定 `category='通识'`），部署脚本用 `mysql --default-character-set=utf8mb4` 重设默认值并修历史行（2026-12-01 踩到） |
| 线上商品图一片空白、"7 张实拍图"点开也没图、视频弹「视频播放失败」 | 三件事叠在一起：①演示数据 `listing()` 写成 `cover_url=""` + 3 条空图，仓库里也没有对应图片文件；②`FileController.upload` 用 `ServletUriComponentsBuilder` 拼绝对地址，线上得到 `http://域名/v1/files/...` 而 Nginx 只反代 `/api/`，上传的图/视频必然 404；③`usableCover()` 只放行 `http(s)://` 与 `/` 开头，把 `demo/books/1/cover.jpg` 判成无图。修法：`tools/gen-demo-media.ps1` 生成 82 张演示图到 `web/public/demo/`、上传接口返回 `/api/v1/files/<月>/<名>`、新增 `format.js` 的 `mediaUrl()` 统一清洗地址（2026-12-01 修） |
| 图片接口返回 200，但浏览器显示破图 / 详情页永远「暂无实拍图」 | 先看 `Content-Type`：如果是 `application/json` 而内容 `{"code":40400,"message":"文件不存在"}`，说明**文件已经不在磁盘上**——上传默认落容器内 `./uploads`，`docker compose up --build` 重建容器就整目录删除（数据库里还留着 7 条指向空气的记录，前端每张都 onerror 被剔除）。修法：compose 里 `APP_UPLOAD_DIR=/data/uploads` + `volumes: /opt/uploads:/data/uploads`，部署脚本 `mkdir -p /opt/uploads`；`DataInitializer.migrateListingMedia()` 按「磁盘上真的还在」（`mediaExists()`）计数，不足 7 张自动换成演示图（2026-12-01 修） |
| 卖家在「我卖出的」订单详情点「联系对方」，弹「不能与自己聊天，可先去商品详情页预览」，进不了和买家的对话 | 订单详情原来复用商品详情的开会话入口 `POST /v1/conversations {listingId}`，而 `ExtraTradeService.openConversation` 是拿 `listingId` 推「买家=当前用户、卖家=listing 的卖家」，卖家自己点就成了"自己是买家"，直接撞 `40000`。修法：新增 `POST /v1/conversations/by-order {orderNo}`（`ExtraTradeService.openConversationByOrder`，按订单的 `buyer_id/seller_id/listing_id` 找或建会话，非当事人 `40300 无权查看该订单`、订单不存在 `40400`），`web/src/views/OrderDetailView.vue` 的 `openChat()` 改用它——买卖双方进的是同一条会话；商品详情页的「私信」仍走 listing 入口，自己的商品才有「不能与自己聊天」这条限制（2026-12-03 修） |
| 手机端选完视频、点「批量上架」弹「网络异常，请稍后重试」，视频根本没传上去 | 视频在 `POST /api/v1/files/upload` 被 nginx 拦了：`location /api/` 里 `client_max_body_size` 只有 12m（当初只为 ISBN 扫码图设的），手机随手拍的视频动辄 20–80MB → 网关直接回 `413 Request Entity Too Large` 的 HTML，前端 `request.js` 拿不到 `message`，只能显示通用「网络异常」。修法：`web/nginx.conf` / `web/nginx-https.conf` 放宽到 **120m**，`server/src/main/resources/application.yml` 的 `max-file-size: 100MB`、`max-request-size: 120MB`，真正的业务上限写在 `FileController`（视频 100MB / 图片 10MB，`40000 视频不能超过 100MB…`），`GlobalExceptionHandler` 把 `MaxUploadSizeExceededException` 翻译成人话，`fileApi.upload` 单独给 5 分钟超时，两个上传页在选文件时先按大小拦一次并在上传中禁用「批量上架/保存」（2026-12-03 修） |
| 卖家看自己的商品详情，底部操作栏「这是我发布的教材」被挤成**一个字一行**的竖排，编辑/加急按钮也被压扁 | flex 行内文本项没设 `min-width:0` + `white-space:nowrap`：`flex:1` 的 `.owner-tip` 会被压到近 0 宽，中文就逐字换行。修法：`.owner-tip` 加 `min-width:0; white-space:nowrap; overflow:hidden; text-overflow:ellipsis`，并加 `@media (max-width:560px)` —— 隐藏说明文字、按钮 `white-space:nowrap; padding:0` 且收窄到 60/60/76px，保证 375px 下 私信/收藏/编辑/加急/下架 单行放下（2026-12-07 修，375px 实机截图复验） |
| 点「查询」ISBN 后弹出「选择教材」，第三方图书库到底有没有这本书看不出来；扫出来的书名/定价不对也改不了 | 发布页原来在 `!found` 时直接 `openBookPopup()`，且书名/作者/原价都是只读展示。修法（2026-12-08）：`GET /v1/isbn/{isbn}?remote=true` 先问第三方再回落本地（扫码仍走本地优先）；未收录时**不再弹教材框**，改为清空教材关联、让用户在「书名 / 作者 / 出版社 / 教材原价」四个可编辑字段里按书背手填；发布/编辑提交带 `title` / `originalPrice` 覆盖（`ListingService.publish/update` 末两个参数），没有 `textbookId` 时先 `POST /v1/textbooks/manual`（按 ISBN 幂等，无 ISBN 用 `M` 开头的占位号）落库再发布。识别结果一律灌进可编辑字段，第三方库的书名/定价不准时用户能直接改 |
| PC 与手机首页「为你推荐」「更多教材」内容不一致，PC 有的书手机没有 | 推荐与找书按「当前浏览学校」过滤，学校默认取设备定位（深圳宝安 → 深圳大学），换设备定位不同就落到不同学校（线上桂航 14 本 / 深大 2 本）。修法：`web/src/store/school.js` 新增 `adoptUserSchool(user)`，登录 / 刷新资料 / App 启动时对齐账号 `schoolId`，手动切过（`tl_school_manual`）才不覆盖；`load()` 补到学校名时回写 localStorage（2026-12-09 修） |

## 9. 当前状态（详见 docs/09）

- **当前版本：v1.9 交易体验增强（2026-12-13：底部导航消息化、订单角标、绑定交易账户、书籍补充信息选填、移动端跳转支付/PC 仅二维码、自提点用户自建与发布取书地点下拉、详情展示取书时间、照片底线 1 张、待核销货款收款确认与收款码上传、发布页内新增取书点、发起对话自动带商品/订单信息卡、下单改确认页）**（v1.8 交易闭环与检索范围于 2026-12-09 冻结，v1.7 求购升级与体验修复于 2026-12-07 冻结，v1.6 支付与求购收费、v1.5 运营增强于 2026-12-06/07 冻结；v1.4 同日更早、v1.3 冻结于 2026-12-05，版本标记见 `VERSION.md`）：11 个功能模块全部落地，主链路、纠纷链路、多校教务、增长变现、求购/加急/榜单/内容审查/封禁自动化断言全绿（单测 83/83、flows 165/165、smoke 17/17、e2e 24/24），订单服务费已接微信支付 APIv3 Native 扫码，线上 `https://114-55-1-139.sslip.io` 已用真实账号跑通买卖、商户、运营、教务、后台五条链路。商业化路线：**P0（服务费与支付流水）、P1（多校与教务端）、P2（商户会员 / 两级分销 / 提现 / 收书 / 推广手记）、P3（求购 / 加急置顶 / 排行榜与 AI 规则推荐 / 内容审查 / 操作日志与封禁 / OSS 与 AI provider 位）已完成**，后续候选见 docs/09 §11.3（OSS 实接、外部 AI、真实支付与提现、求购/加急退费、封禁到期自动解封）。阶段台账、明细、已知偏差与待决策项**只维护在 `docs/09-项目状态与交接.md` 第 11 节**。问卷回收不纳入本版（作者 2026-12-04 确认）。
- **已交付**：后端 57 表 / 216 个 Java 文件 / **232** 个路由映射、web 44 个视图、admin 24 个视图、`docs/01–13`、Word 版、部署脚本与 ECS 手册、Spug 真实短信、阿里云二要素实名、ISBN 双通道、微信支付 Native 扫码、一键环境配置与 IDEA `.run` 配置。
- **学校字典**：v1.3 起以数据库为准（`sys_school` + `sys_school_college` + `sys_school_major`），种子 3 所（桂林航天工业学院 11 学院、桂林电子科技大学、深圳大学）；`server/src/main/java/com/textbook/loop/service/SchoolService.java` 提供按距离排序（Haversine 在 Java 内存算）、详情、院校专业、年级选项；`common/SchoolCatalog.java` 退化为桂林航院的种子与兜底。学校归属：商品 `biz_listing.school_id` 由课程或卖家推导，课程/教材/商品检索均可按 `schoolId` 过滤；资料页可选学校，学院/专业必须命中本校字典。
- **教务端**：`ACADEMIC` 是 `sys_user_role` 附加身份（主身份可仍是 `ACADEMIC`），绑定 `sys_user.school_id` 后只能看本校数据；`server/src/main/java/com/textbook/loop/controller/AcademicController.java` 提供概览、学生认证审核（复用 `AdminService.verifyStudent`，按本校过滤）、院系专业维护、教材 CSV 导入、本校成交明细；管理后台 `admin/src/views/academic/` 5 页按角色显示菜单。种子教务 `13800000007 / 123456`（桂林航天工业学院）。
- **P2 增长与变现**：商户会员（包月 12 元 12 本 / 包年 98 元 100 本额度，`MembershipService.applyFreeFee` 命中时 `order.commission=0`、`fee_status='FREE'`）；分销（v1.8 起只结算直接下线 1%，二级 0.5% 取消；`ReferralService.settle` 在双方确认完成时写 `biz_distribution_commission` 并入钱包，退款 `cancel` 冲正）；钱包与提现（`WalletService` 余额/冻结/流水，`WithdrawService` 申请冻结 → 管理员 `pay` 线下打款 / `reject` 退回）；校园收书（`RecycleService` 商户发需求、学生报名、接单、完成）；推广手记（`PromoNoteService` 运营提交、平台审核、公开列表）。前端 web 新增钱包/分销/收书/手记/商户会员 5 页，admin 新增提现审核/分销明细/商户会员/手记审核 4 页。
- **P3 运营增强**：求购（`WantService`，2 元/本，`biz_want_demand` + `biz_want_reply` + `biz_want_image`，**v1.7 起图片不限张数，付完发布费才转 `OPEN`**，`biz_payment.scene='WANT'`，买家选中应征后 `MATCHED`）；加急置顶（`BoostService`，5 元/3 天，`biz_listing.boost_until`，只影响综合/最新/最热排序）；排行榜与 AI 规则推荐（`DiscoveryService`，按教材成交额 / 卖家 GMV / 学校在售聚合，推荐按同校 + 加急 + 热度打分并给 `reason`）；内容审查（`AiContentService` 规则版，高危拒发、中危进 `sys_content_audit` 人工复核，驳回下架商品）；操作日志与封禁（`sys_admin_log` / `sys_user_ban`，封禁置 `FROZEN`，后台可解封）；`FileStorageService` 与 AI 都保留 provider 位。前端 web 新增求购广场 / 校园榜单 2 页（详情页加急购买、首页入口），admin 新增内容审核 / 封禁管理 / 操作日志 3 页。
- **验证基线**：`tools/smoke.ps1` 17/17、`tools/e2e-trade.ps1` 24/24（mock 实例，8088 切真实实名后商户补实名会失败）、`tools/flows.mjs` **165/165**（2026-12-13 复跑；17 段全链路，第 14 段多校与教务端、第 15 段增长与变现、第 16 段求购/加急/榜单/内容审查/封禁、第 17 段求购升级与视频保留；订单段已按「核销 → 买家签到 → 双方确认完成」改写）、`.\mvnw.cmd -B test` **83/83**（OrderFlowTest 16（含货款确认闸门） + ListingFlowTest 12 + SchoolCatalogTest 6 + VerifyFlowTest 7 + IsbnServiceTest 12 + WantFlowTest 7 + OperatorFlowTest 6 + MerchantBatchTest 8 + MerchantGateTest 2 + WechatPayGatewayTest 5 + QrCodeUtilTest 2，沙箱内需加 `"-DargLine=-Djdk.attach.allowAttachSelf=true"`）；`check-clicks` 77 个 `.vue` / **348** 元素 / 0 问题；`--live` web 35 / admin 25 条 0 异常；`--clicks` 全量结果见 `docs/09` §5；后端编译与两端 `pnpm build` 均通过。
- **未做（本版不纳入）**：问卷回收与统计（作者 2026-12-04 决定先不管，论文写"后续工作"）、图片上 OSS、小程序口径收口、真实提现打款通道（P2 只做钱包冻结与线下打款状态对账，不接代付）；**微信支付已于 2026-12-07 接入 Native 扫码（见第 36 条），需要用自己商户号的 6 项凭证**。**线上已可访问**：`https://114-55-1-139.sslip.io`（HTTP 301 到 HTTPS，证书到期 2027-02-28，续期 `bash /opt/renew-cert.sh`）、后台 `http://114.55.1.139:8080`；安全组已放行 22/80/443/8080/8088；ECS 弹性公网 IP `114.55.1.139` 固定，`tools/update-server.ps1` 默认先试这个地址。系统测试章节（`docs/12`）、并发压测（`tools/perf`，实测 TPS 1057–1159、20 并发抢单成功 1 单）、四张论文图（`docs/13` + `docs/img`）、图片落盘（`FileController`）、admin 关 mock 均已完成（2026-11-28）。

## 10. 角色与身份口径（2026-11-28 作者确认，改之前先看）

- **只有一个"用户"实体**（`sys_user`），身份分两层：**主身份** `sys_user.role`（`STUDENT / LEADER / MERCHANT / OPERATOR / ADMIN / ACADEMIC`）+ **附加身份** `sys_user_role`（多对一，一用户可叠加多个）。JWT 里 `role` 是主身份、`roles` 是完整身份串（如 `MERCHANT,OPERATOR`）。
  - **学生 / 商户**：**两类账号，登录页切换**（「学生登录」/「商户登录」），登录方式相同（手机号验证码或账号密码）；**注册统一走「验证码登录自动建号」**，独立注册页与密码注册已下架（2026-12-03）。商户**不再由进阶码产生**——在商户入口首次短信登录自动建号（`role=MERCHANT`），填店铺资料 → 运营审核通过（`biz_merchant.status=APPROVED`）后开店。学生账号提交入驻会被 `40300` 拒绝；商户账号从学生入口登录会被 `40900` 拒绝，反之亦然。
  - **运营**：**唯一靠进阶码**的身份。学生账号或商户账号都能在「我的 → 进阶运营」兑换运营码（`OPER2026` / `OPER8888` 或管理员生成的码），成功后写入 `sys_user_role`，**主身份不变**——商户进阶后店铺与商户工作台全部保留，只多一个运营身份与运营入口。
  - **团长**：普通用户可添加的身份，由**运营或平台按需赋予**。当前实现里团长=发起接龙的人（`biz_group_buy.leader_id`），`sys_user.role='LEADER'` 只是标识，还没有"运营赋权"接口（要做属于新功能，先问）。
  - **教务（ACADEMIC）**：v1.3 新增，作为 `sys_user_role` 附加身份（种子教务主身份也是 `ACADEMIC`），靠 `sys_user.school_id` 绑定学校；`UserContext.requireAcademic()` 放行 `ACADEMIC` 与 `ADMIN`（管理员可跨校排查），教务只能看/审本校数据（`AcademicService.schoolIdOf` 校验，跨校 `40300 只能审核本校学生的认证`）。教务审核仍调用 `AdminService.verifyStudent`，平台保留兜底入口。
- **商户没有学生身份**：商户账号（主身份 `MERCHANT` 或已挂店铺 `merchant_id > 0`）不参与学生认证——`IdentityService` 对商户只要求实名：`verifyStudent` 直接 `40900 商户账号不需要学生认证`，`requireTradePermission` 跳过 `student_verified` 校验，实名通过即把 `verify_state` 置 `VERIFIED`，`status()` 增 `merchant` 标记且 `canTrade = idVerified`。前端 `store.isMerchant`、我的页菜单（商户显示「实名认证」）、`/verify-center`（隐藏学生认证卡片与步骤）、`/verify`（商户进入自动回实名页）同步（2026-12-04 改）。
- **权限按能力判定，不按角色硬切**：交易看实名 + 学生认证（`sys_verify_record`）与信用分；商户模块看 `merchantId`（入驻审核通过才有）；运营端看 `UserContext.requireOperator()`（等价于 `hasRole("OPERATOR")`，读 `sys_user_role`）。**不要写"必须是 STUDENT 才能买/卖"这类判断**，也不要为一个用户建多套账号。
- `sys_user.role` 只是"最主要那重身份"的标签，不代表能力全集；判断"能不能"一律用 `LoginUser.hasRole(...)` / `UserRoleService.has(...)`。

### 范围冻结（等作者指令再动）

- `miniapp/`：**保留、不开发、不删除**；论文口径写"旧流程参考实现、非主交付"。
- **接龙拼单**：保留，**暂不优化**（不做新功能、不改交互），等指令。
- **进阶码**：保留，但**只用于运营身份**（`OPERATOR` 单线，运营端/管理员批量生成；商户码已停用）。

## 11. 协作规则（给 AI）

- **先推送，再写代码**（硬规则，2026-11-28 起）：每次动手前先 `git status` 与 `git log --oneline origin/main..HEAD`；有未提交改动先提交，有未推送提交先 `git push`，**本地干净了才开始写**。收尾必须"提交 + 推送"成对完成，不留本地领先远端的提交。
- **严格以任务书为边界**：开发范围以 `docs/11-任务书与选题表对照验证.md` 里那份任务书为准——**11 个功能模块 / 5 类角色（学生·团长·商户·运营·管理员）/ 任务书 37 张表（实现含 `sys_user_role`、`biz_promotion_reward`、`biz_payment`、`sys_school_college`、`sys_school_major` 及各增长/运营增强表共 56 张）**。任务书之外的新模块（支付渠道、社交动态、优惠券、竞价推广位、积分商城之类）**先问再决定**，不许"顺手加功能"。
- **先读后写**：动任何接口前先看对应 `controller` + `service`，别按记忆猜字段名（实体是生成物，以 `db/schema.sql` 为准）。
- **改表流程**：`db/schema.sql` → `node tools/gen-entities.js` → `node tools/gen-h2-schema.js` → 删本地 `data/` → 重启。
- **验证要求**：改后端必须 `.\mvnw.cmd -q -DskipTests compile` 通过；改接口必须跑 `smoke.ps1` / `e2e-trade.ps1`；改前端必须 `pnpm build` 通过；**动了 Service 层交易/商品/认证/ISBN/运营状态机，再加跑 `.\mvnw.cmd -B test`（当前 80 条：`OrderFlowTest` 13 + `ListingFlowTest` 12 + `SchoolCatalogTest` 6 + `VerifyFlowTest` 7 + `IsbnServiceTest` 12 + `WantFlowTest` 7 + `OperatorFlowTest` 6 + `MerchantBatchTest` 8 + `MerchantGateTest` 2 + `WechatPayGatewayTest` 5 + `QrCodeUtilTest` 2，H2 内存库不碰 `data/`，约 40 秒）**。**不许说"应该能跑"**。
  - **全链路回归**：改动横跨多个模块（订单 + 认证 + 商户 + 后台）时，起一个 mock 实例再跑 `node tools\flows.mjs --base=http://127.0.0.1:8090`（163 条断言）。不能直接打 8088：本机 gitignored 的 `application-market-local.yml` 会把实名切成阿里云、ISBN 切成云市场，新账号实名必失败。启动命令（独立库 `data_flow/`、独立端口 8090、三个 provider 全 mock）写在 `docs/09` §5，跑完删 `data_flow/`。**8090 必须用 JDK17 全路径启动**（`C:\Users\86180\.jdks\corretto-17.0.20.1\bin\java.exe`），PATH 上的 `java` 是 1.8，会报 `UnsupportedClassVersionError ... class file version 61.0`。
- **前端每个可点元素都必须有响应**（硬规则，2026-11-28 起）：开发过程中，页面上**每一个按钮、超链接、可点卡片/图标/单元格**都必须绑定点击行为并真的产生结果（跳页、弹层/抽屉、发起请求、Toast/确认框），**禁止留"占位按钮"或点了没反应的死链接**。
  - 新增交互三选一：①跳路由（`router.push`，目标路径必须在 `web/src/router/index.js` / `admin/src/router/index.js` 里存在）②弹层（`showDialog` / `van-popup` / `el-dialog`，必须能关闭）③调接口（成功与失败都要有反馈：Toast / `ElMessage` / 空态）。
  - 只做展示的元素**不要**写成按钮外观（用 `<span>`/`<div class="tag">`），避免用户误以为可点。
  - 提交前端改动前必须跑 `node tools/check-clicks.mjs`，**必须以"0 个问题"通过**；它静态扫描 `web/src`、`admin/src` 下所有 `.vue`，报告三类问题：A 按钮/链接没有任何点击绑定、B `@click` 调用了未定义的函数、C `router.push` 指向不存在的路由（当前基线：77 个 `.vue` / 343 个可点元素 / 0 问题）。
  - 改了页面结构或路由后，还要跑一次实机检查（后端 8088 + 前端 dev server 在跑）：`node tools/check-clicks.mjs --live`（默认查 web 5174）与 `node tools/check-clicks.mjs --live --app=admin --url=http://localhost:5173`。它会用无头 Edge 逐条打开路由表里的路径，报告**白屏 / 控制台异常 / 已登录却被踢回登录页**；当前基线：web 35 条、admin 25 条全部正常；权限页（如用学生账号打开 `/operator`）会被识别为"无权限（当前账号跳过）"，不算异常；`/register` 是历史兼容重定向，按 skipped 处理。
  - 关键流程（登录、下单、支付、核销、退款、商户上下架、运营兑换）的按钮，除静态检查外还要用无头 Edge 真的点一遍并读 DOM 结果：点完必须读一个可核对的结果（`.van-toast` 文案 / `location.hash` / 列表条数 / 状态标签），不能只看"页面能打开"。登录和页面地址可用 `--account` / `--password` / `--url` 指定。2026-11-28 实测通过：订单页「售后」筛选（5→4 张卡）、我的发布「下架」确认弹窗 + Toast「已下架」、商户工作台指标格跳 `/merchant/orders`、查看店铺主页跳 `/shop/1`、商户底部导航 5 个 tab 跳结算页，全程 0 控制台异常。
  - 大改版或多页同时改动时，用 `node tools/check-clicks.mjs --clicks` 逐按钮真点（`Input.dispatchMouseEvent` 走真实坐标，能抓到「被装饰层/固定栏压住」这类只有手机上暴露的问题）：`--url= --api= --account= --password= --logintype= --limit= --routes=`，破坏性文案自动跳过，文件选择器算响应，loading 蒙层会等消失，被守卫踢回登录页的路由标记跳过。**2026-11-30 基线**：线上 web 118 次点击 / 0 个没反应、商户账号 69 / 0、后台 27 / 0；本地演示数据 139 / 0。`--clicks` 不通过时必须逐条复验再判定，误报常见于「只改 active class」「打开系统文件选择器」这两类。
- **提交**：一个主题一次提交，中文说明写清"做了什么/为什么"；`git add` 具体路径，别 `git add -A` 扫进 `.vite`、`dist`、`data`。
- **凭证**：Spug 模板编码、JWT 密钥、数据库密码一律不进仓库（`**/application-*-local.yml` 已忽略）。
- **不确定就问**：涉及产品口径（要不要小程序、要不要接支付）先问，不擅自扩展范围。
- **网络事实**：本机 GitHub **HTTPS 出网被拦**（`Failed to connect to github.com:443`），remote 已改为 SSH `git@github.com:gxhyj666-png/second-hand_bookstore.git`（复用 `~/.ssh/id_ed25519`，`ssh -T git@github.com` 返回 "Hi gxhyj666-png!" 即通）。push 走 SSH，别改回 HTTPS。
