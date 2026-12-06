# 同窗书 · 版本标记

| 项 | 值 |
| --- | --- |
| 版本号 | **v1.4 增长与变现（P2：商户会员 + 两级分销 + 提现 + 收书 + 推广手记）** |
| 冻结日期 | **2026-12-06**（v1.3 冻结于 2026-12-05，v1.2 同日早先、v1.1 同日更早、v1.0 冻结于 2026-12-04） |
| 对应提交 | 见 `git log -1`（本文件随冻结提交一起提交，打包时 `git log -1` 即此版本） |
| 形态 | 前后端分离单体：`server/` + `web/`（学生/商户端 H5）+ `admin/`（平台端），`miniapp/` 为参考实现不交付 |
| 数据库 | 51 张表（`db/schema.sql`，H2 版由 `tools/gen-h2-schema.js` 生成；v1.4 新增 `biz_merchant_membership`、`biz_referral`、`biz_distribution_commission`、`biz_wallet`、`biz_wallet_flow`、`biz_withdraw`、`biz_recycle_demand`、`biz_recycle_order`、`biz_promo_note`，`sys_user` 增 `referral_code`） |
| 后端 | 189 个 Java 源文件 / 23 Controller / 30 Service / 51 实体 + 51 Mapper / 190 个路由映射 |
| 前端 | web 40 个视图、admin 21 个视图（v1.4 新增 web 5 页、admin 4 页） |
| 线上 | `https://114-55-1-139.sslip.io`（用户端）、`http://114.55.1.139:8080`（后台） |
| Android 包 | `同窗书-v1.0-android.apk`（Capacitor 壳，`com.textbook.loop`，minSdk 23 / targetSdk 35，debug 签名，内置 API 指向 `https://114-55-1-139.sslip.io/api`） |

## 本版验证基线（2026-12-06 全绿）

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B test "-DargLine=-Djdk.attach.allowAttachSelf=true"` | 66 / 66 通过（沙箱内 Mockito 需显式允许 self-attach） |
| `tools\smoke.ps1` | 17 / 17 通过 |
| `tools\e2e-trade.ps1`（mock 实例） | 24 / 24 通过 |
| `node tools\flows.mjs --base=http://127.0.0.1:8090` | 147 / 147 通过（15 段全链路，第 15 段为增长与变现） |
| `node tools\check-clicks.mjs` | 72 个 `.vue` / 300 个可点元素 / 0 问题 |
| `node tools\check-clicks.mjs --live` | web 33 条 / admin 22 条，0 异常 |
| `node tools\check-clicks.mjs --clicks` | 128 次点击 / 0 个没反应 |
| `pnpm --dir web build`、`pnpm --dir admin build` | 通过 |

## 本版范围

- **包含**：11 个任务书功能模块 / 6 类身份（学生、团长、商户、运营、教务、管理员）；v1.1 套装书；v1.2 服务费卖方阶梯付 + 支付流水 + 订单确认/地点时间确认流；v1.3 多校与教务端；**v1.4 商户会员（包月 12 元 / 包年 98 元，额度内免平台服务费）、两级分销（一级 1% + 二级 0.5%）、钱包与提现（申请冻结、线下打款、驳回退回）、校园收书（商户发需求、学生报名、接单完成）、运营推广手记（提交-审核-公开）**；实名（阿里云二要素）与学生认证；商户独立账号与工作台；运营推广（1% 成交提成 + 0.1 元/人拉新 + 按周/月收入趋势 + 结算入钱包）；平台服务费与看板营收；管理后台；部署脚本与 ECS 手册；`docs/01–13` 与 Word 版。
- **不包含（明确不做）**：问卷回收与统计（作者 2026-12-04 决定先不管，论文写"后续工作"）、微信/支付宝真实支付通道（`PaymentService` 已做通道抽象与配置位，缺商户号与证书，当前 `app.pay-provider=mock`）、图片上 OSS、真实提现打款通道（只做钱包冻结与线下打款状态对账）、小程序主线演进（参考实现）。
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

演示数据：卖家 3 号钱包余额 45 元（含 20 元冻结的待打款提现 `WD-DEMO-001`）、分销码 `LIXUE01`（买家已绑定）、店员码 `CLERK01`（卖家绑定，构成两级链路）；商户 1 号店会员 ACTIVE（额度 100 本、已用 6 本）；运营已有一条已审手记与一条待审手记。
