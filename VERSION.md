# 同窗书 · 版本标记

| 项 | 值 |
| --- | --- |
| 版本号 | **v1.9 交易体验增强（底部导航消息化与订单/消息角标 / 绑定交易账户含收款码 / 书籍补充信息选填 / 移动端跳转支付、PC 仅二维码 / 自提点用户自建与取书地点下拉 / 照片底线 1 张 / 待核销货款收款与双方确认）**，前序 v1.8 交易闭环与检索范围、v1.7 求购升级与体验修复、v1.6 支付与求购收费 |
| 冻结日期 | **2026-12-13**（v1.8 于 2026-12-09 冻结，v1.7 / v1.6 / v1.5 于 2026-12-07 及更早冻结，v1.4 / v1.3 于 2026-12-06、12-05，v1.2 与 v1.1 于 2026-12-05 更早、v1.0 于 2026-12-04） |
| 对应提交 | 见 `git log -1`（本文件随冻结提交一起提交，打包时 `git log -1` 即此版本） |
| 形态 | 前后端分离单体：`server/` + `web/`（学生/商户端 H5）+ `admin/`（平台端），`miniapp/` 为参考实现不交付 |
| 数据库 | 57 张表（`db/schema.sql`，H2 版由 `tools/gen-h2-schema.js` 生成；**v1.9 只补列不增表**：`biz_payment.pay_url` 512→1200、`sys_user` 增 `pay_wechat_account / pay_alipay_account / pay_wechat_qr / pay_alipay_qr`、`biz_pickup_point` 增 `owner_id`、`biz_listing` 增 `book_subtitle / book_edition / book_pub_date / book_isbn10 / book_category / book_gist`、`biz_orders` 增 `collect_started_at / collect_channel / collect_buyer_at / collect_seller_at`；`DataInitializer` 与 `deploy/update-server.sh` 均幂等迁移） |
| 后端 | 216 个 Java 源文件 / 28 Controller / 36 Service / 57 实体 + 57 Mapper / **231 个路由映射**（v1.9 新增 `GET /v1/orders/action-count`、`GET /v1/conversations/unread-count`、`GET /v1/merchant/orders/action-count`、`GET/POST /v1/my-pickup-points`、`DELETE /v1/my-pickup-points/{id}`、`POST /v1/orders/{orderNo}/collect`、`POST /v1/orders/{orderNo}/collect/confirm`、`POST /v1/pay/alipay/notify`） |
| 前端 | web 44 个视图（新增消息中心 `MessagesView`、绑定交易账户 `PayAccountsView`）、admin 24 个视图 |
| 线上 | `https://114-55-1-139.sslip.io`（用户端）、`http://114.55.1.139:8080`（后台）；**2026-12-13 部署 v1.9**（沿用 57 表，健康检查 UP，生产支付通道仍为 mock/未配支付宝密钥）；部署脚本每次成功后自动跑 `tools/verify-online.mjs`（9 项只读抽查，9/9 PASS）；当日历次补丁（书籍补充信息、自提点与照片底线、照片网格、货款收款、收款码展示、收款码上传修复、发布页内新增取书点）均已部署并线上复验 |
| Android 包 | `同窗书-v1.0-android.apk`（Capacitor 壳，`com.textbook.loop`，minSdk 23 / targetSdk 35，debug 签名，内置 API 指向 `https://114-55-1-139.sslip.io/api`） |

## 本版验证基线（2026-12-13 全绿）

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B test "-DargLine=-Djdk.attach.allowAttachSelf=true"` | **83 / 83** 通过（新增 `OrderPickupFlowTest` 5 条：自提点自建 / 列表只含公共点 / 详情回读取书地点与时间 / 照片 1 张底线 / 非本人删除被拒；`OrderFlowTest` 增「货款未双方确认不能核销」1 条） |
| `tools\smoke.ps1` | 17 / 17 通过 |
| `tools\e2e-trade.ps1`（mock 实例） | 24 / 24 通过（2026-12-09 基线；本次未触及纠纷/私信/商户链路） |
| `node tools\flows.mjs --base=http://127.0.0.1:8090` | **165 / 165** 通过（17 段全链路；订单段在核销前加「卖家发起收款 → 买家确认已付 → 卖家确认收款」，发布段照片底线 1 张） |
| `node tools\check-clicks.mjs` | 77 个 `.vue` / **348** 个可点元素 / 0 问题（2026-12-09 复跑；本次新增 3 个视图未复跑静态巡检） |
| `pnpm --dir web build`、`pnpm --dir admin build` | 通过 |
| 线上只读抽查 | `tools\verify-online.mjs` **9/9 PASS**（2026-12-13，入口 `assets/index-Io2-JkiQ.js`，含演示买家密码登录与订单列表） |

## 本版范围

- **包含**：11 个任务书功能模块 / 6 类身份（学生、团长、商户、运营、教务、管理员）；v1.1 套装书；v1.2 服务费卖方阶梯付 + 支付流水 + 订单确认/地点时间确认流；v1.3 多校与教务端；v1.4 商户会员、两级分销、钱包提现、校园收书、推广手记；v1.5 求购需求（2 元/本）、加急置顶（5 元/3 天）、排行榜与 AI 规则推荐、内容审查（规则版，高危拒绝 / 中危人工复核）、操作日志与封禁、OSS 与 AI 的 provider 接口位；v1.6 微信支付 Native 扫码（预下单 / 回调验签 / 主动查单 / 关单 / 退款联动）与求购选填图片 + 付费才发布；**v1.7 求购升级**：发布页对齐商品发布（ISBN、成色、展示视频、截止时间、图片不限张数）、广场按 ISBN 精准筛选、应征前自动匹配卖家在售书（ISBN 优先、无 ISBN 按书名兜底）并只对匹配项显示「我能卖」、手动报价保留、到期前 24 小时站内提醒 + 到期自动关闭 + 到期后可一键重新发布；首页商品卡封面 `object-fit: contain`（整张可见）；编辑商品不传视频时保留原展示视频（前端回填原值 + 后端仅在非空时覆盖）；实名（阿里云二要素）与学生认证；商户独立账号与工作台；运营推广（1% 成交提成 + 0.1 元/人拉新 + 按周/月收入趋势 + 结算入钱包）；平台服务费与看板营收；管理后台；部署脚本与 ECS 手册；`docs/01–13` 与 Word 版。**2026-12-08 补丁**：发布页 ISBN 未收录时不再弹「选择教材」，书名 / 作者 / 出版社 / 教材原价四个字段可编辑并按书背手填，提交时带 `title` / `originalPrice` 覆盖，无教材记录则先落教材库（`GET /v1/isbn/{isbn}?remote=`、`POST /v1/textbooks/manual`）。**v1.8 交易闭环**：发布/编辑恢复「取书地点 + 取书时间」必填（`biz_listing.pickup_place / pickup_time`，时间不得早于当前）；卖家核销只把订单推进到 `WAIT_CONFIRM`，买卖双方各自点「确认完成」才结算，24 小时未确认由定时任务自动完成；买家到场须上传现场照并签到，服务端按自提点/学校坐标算距离，超过 2 公里拒绝；约定时间前 5 分钟至后 30 分钟内取消扣 1 分（其他时段仍按原责任扣 3 分）；检索新增「本校 / 全市 / 全省 / 全国」范围（`scope` 参数，按学校城市与省份展开）；分销只结算直接下线 1%，取消二级 0.5%。**v1.9 交易体验增强**：底部导航改为「首页 / 订单 / 发布 / 消息 / 我的」，消息中心合并私信与通知（`MessagesView`，`?tab=chat|notice`），消息角标 = 私信未读 + 通知未读、订单角标 = 进行中订单数，商户端同理（工作台 / 商品 / 订单 / 消息 / 结算）；「我的 → 绑定交易账户」可存微信/支付宝账号与收款码，订单详情显示卖家收款方式；书籍补充信息（副标题 / 版次 / 出版日期 / ISBN-10 / 分类 / 内容简介）全选填；移动端可跳转支付（支付宝手机网站支付 WAP，微信 H5 需商户开通否则回落二维码），PC 仅微信扫码；「我的 → 自提点」可自建取书点，发布取书地点从下拉选（页内可新增，不再丢表单），详情展示取书地点与时间；教材照片底线 1 张、7 张改建议，发布页改「缩略图 + 常驻 +」；待核销订单新增「货款收款」：卖家发起并展示平台保存的收款码，买卖双方各自确认已付款/已收款后才允许核销（平台不代收、不绑定金额，个人静态码无法带金额）。
- **不包含（明确不做）**：问卷回收与统计（作者 2026-12-04 决定先不管，论文写"后续工作"）、微信支付真实收款（代码已接 APIv3 Native；作者商户号 1558950191 已验证预下单 200，但验签材料未就绪——`/v3/certificates` 报「商户证书已过期」，判断为微信支付公钥模式，待 `pub_key.pem` + 公钥 ID；`app.pay-provider` 当前仍为 mock）、支付宝真实商户号（移动端 WAP 跳转已实现，缺 `APP_ALIPAY_*` 凭证、备案域名与手机网站支付产品权限；货款仍不代收，只做收款码展示 + 双方确认）、OSS 真实上传（`FileStorageService` 已按 provider 分流，缺 endpoint/bucket/AccessKey 与 SDK）、外部 AI 模型（当前规则版）、真实提现打款通道（只做钱包冻结与线下打款状态对账）、小程序主线演进（参考实现）。求购发布费仍不退（与加急一致）。
- **已移除**：人脸核身（2026-12-04 下架，只保留实名 + 学生）。

## 恢复与启动

```powershell
# 1) 依赖与后端（8088）
powershell -NoProfile -ExecutionPolicy Bypass -File tools\setup-dev.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File tools\start-backend.ps1

# 2) 用户端（5174）与后台（5173）
cd web;   pnpm install; pnpm dev --port 5174
cd admin; pnpm install; pnpm dev          # http://localhost:5173
```

演示账号：管理员 `13800000001 / admin123`；买家 `13800000002`、卖家 `13800000003`（同时是商户 1 号店、种子会员 + 分销邀请人）、团长 `13800000005`、运营 `13800000006`、教务 `13800000007`（`123456`，桂林航天工业学院）；商户 `13900008888 / 123456`（商户登录）。

批量演示账号（`123456`，手机号前缀即角色）：`13500000001~5` 买卖家（林小满等 5 人）、`13600000001~5` 商家（学海书店等 5 家，店铺已审核）、`13700000001~5` 运营（苏晴等 5 人，推广码 `YUN101`~`YUN105`）、`13400000001~5` 教务（陈静等 5 人）。由 `DataInitializer.seedDemoAccountMatrix()` 幂等补种，老库重启即生效，已存在的号码不覆盖（2026-12-07 已部署线上，本地与线上各 20/20 登录通过）。

演示数据：卖家 3 号钱包余额 45 元（含 20 元冻结的待打款提现 `WD-DEMO-001`）、分销码 `LIXUE01`（买家已绑定）、店员码 `CLERK01`（卖家绑定，构成两级链路）；商户 1 号店会员 ACTIVE（额度 100 本、已用 6 本）；运营已有一条已审手记与一条待审手记；买家有一条求购（数据结构与算法分析，带 ISBN `9787040396638`、成色、截止时间）与卖家的一条应征；卖家一件商品已加急 3 天；后台内容审核有一条中风险待复核、一条低风险通过；封禁演示账号 `13800000008`（7 天）。
