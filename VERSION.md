# 同窗书 · 版本标记

| 项 | 值 |
| --- | --- |
| 版本号 | **v1.6 支付与求购收费（微信支付 APIv3 Native 扫码收平台服务费 / 求购发布费 + 求购多图付费发布）**，前序 v1.5 运营增强 |
| 冻结日期 | **2026-12-07**（v1.5 / v1.4 冻结于 2026-12-06、v1.3 于 2026-12-05，v1.2 与 v1.1 于 2026-12-05 更早、v1.0 于 2026-12-04） |
| 对应提交 | 见 `git log -1`（本文件随冻结提交一起提交，打包时 `git log -1` 即此版本） |
| 形态 | 前后端分离单体：`server/` + `web/`（学生/商户端 H5）+ `admin/`（平台端），`miniapp/` 为参考实现不交付 |
| 数据库 | 57 张表（`db/schema.sql`，H2 版由 `tools/gen-h2-schema.js` 生成；v1.5 新增 `biz_want_demand`、`biz_want_reply`、`biz_listing_boost`、`sys_content_audit`、`sys_user_ban`，`biz_listing` 增 `boost_until`；v1.6 新增 `biz_want_image` 支持求购多图，表数 56 → 57） |
| 后端 | 213 个 Java 源文件 / 27 Controller / 35 Service / 57 实体 + 57 Mapper / 215 个路由映射（2026-12-07 接入微信支付 Native + 求购付费发布） |
| 前端 | web 42 个视图、admin 24 个视图（v1.5 新增 web 求购广场 / 校园榜单，admin 内容审核 / 封禁管理 / 操作日志） |
| 线上 | `https://114-55-1-139.sslip.io`（用户端）、`http://114.55.1.139:8080`（后台）；**2026-12-07 11:12 已部署 `a451990`**（57 表，健康检查 UP，生产支付通道为 mock） |
| Android 包 | `同窗书-v1.0-android.apk`（Capacitor 壳，`com.textbook.loop`，minSdk 23 / targetSdk 35，debug 签名，内置 API 指向 `https://114-55-1-139.sslip.io/api`） |

## 本版验证基线（2026-12-07 全绿）

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B test "-DargLine=-Djdk.attach.allowAttachSelf=true"` | 78 / 78 通过（新增 `WechatPayGatewayTest` 5 + `QrCodeUtilTest` 2 + `WantFlowTest` 5） |
| `tools\smoke.ps1` | 17 / 17 通过 |
| `tools\e2e-trade.ps1`（mock 实例） | 24 / 24 通过 |
| `node tools\flows.mjs --base=http://127.0.0.1:8090` | 155 / 155 通过（16 段全链路，第 16 段为求购/加急/榜单/内容审核/封禁） |
| `node tools\check-clicks.mjs` | 77 个 `.vue` / 334 个可点元素 / 0 问题（2026-12-07 复跑） |
| `node tools\check-clicks.mjs --live` | web 35 条 / admin 25 条，0 异常 |
| `node tools\check-clicks.mjs --clicks` | 135 次点击 / 0 个没反应 |
| `pnpm --dir web build`、`pnpm --dir admin build` | 通过 |

## 本版范围

- **包含**：11 个任务书功能模块 / 6 类身份（学生、团长、商户、运营、教务、管理员）；v1.1 套装书；v1.2 服务费卖方阶梯付 + 支付流水 + 订单确认/地点时间确认流；v1.3 多校与教务端；v1.4 商户会员、两级分销、钱包提现、校园收书、推广手记；v1.5 求购需求（2 元/本）、加急置顶（5 元/3 天）、排行榜与 AI 规则推荐、内容审查（规则版，高危拒绝 / 中危人工复核）、操作日志与封禁、OSS 与 AI 的 provider 接口位；**v1.6 微信支付 Native 扫码（预下单 / 回调验签 / 主动查单 / 关单 / 退款联动）与求购多图（≤6 张，选填）+ 付费才发布**；实名（阿里云二要素）与学生认证；商户独立账号与工作台；运营推广（1% 成交提成 + 0.1 元/人拉新 + 按周/月收入趋势 + 结算入钱包）；平台服务费与看板营收；管理后台；部署脚本与 ECS 手册；`docs/01–13` 与 Word 版。
- **不包含（明确不做）**：问卷回收与统计（作者 2026-12-04 决定先不管，论文写"后续工作"）、微信支付真实收款（代码已接 APIv3 Native，缺作者商户号与证书，线上 `app.pay-provider` 仍为 mock）、支付宝通道（未接）、OSS 真实上传（`FileStorageService` 已按 provider 分流，缺 endpoint/bucket/AccessKey 与 SDK）、外部 AI 模型（当前规则版）、真实提现打款通道（只做钱包冻结与线下打款状态对账）、小程序主线演进（参考实现）。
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

演示数据：卖家 3 号钱包余额 45 元（含 20 元冻结的待打款提现 `WD-DEMO-001`）、分销码 `LIXUE01`（买家已绑定）、店员码 `CLERK01`（卖家绑定，构成两级链路）；商户 1 号店会员 ACTIVE（额度 100 本、已用 6 本）；运营已有一条已审手记与一条待审手记；买家有一条求购（数据结构与算法分析）与卖家的一条应征；卖家一件商品已加急 3 天；后台内容审核有一条中风险待复核、一条低风险通过；封禁演示账号 `13800000008`（7 天）。
