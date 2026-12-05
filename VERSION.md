# 同窗书 · 版本标记

| 项 | 值 |
| --- | --- |
| 版本号 | **v1.3 多校与教务端（P1：学校字典 + 定位距离 + 教务端 + 学生认证下放 + 教材批量导入）** |
| 冻结日期 | **2026-12-05**（v1.2 同日早先冻结、v1.1 同日更早、v1.0 冻结于 2026-12-04） |
| 对应提交 | 见 `git log -1`（本文件随冻结提交一起提交，打包时 `git log -1` 即此版本） |
| 形态 | 前后端分离单体：`server/` + `web/`（学生/商户端 H5）+ `admin/`（平台端），`miniapp/` 为参考实现不交付 |
| 数据库 | 42 张表（`db/schema.sql`，H2 版由 `tools/gen-h2-schema.js` 生成；v1.3 新增 `sys_school_college`、`sys_school_major`，`sys_school` 增城市/区县/经纬度/批次/层次/标签，`biz_listing` 增 `school_id`） |
| 后端 | 161 个 Java 源文件 / 20 Controller / 24 Service / 42 实体 + 42 Mapper / 157 个路由映射 |
| 前端 | web 35 个视图、admin 17 个视图（新增教务端 5 页） |
| 线上 | `https://114-55-1-139.sslip.io`（用户端）、`http://114.55.1.139:8080`（后台） |
| Android 包 | `同窗书-v1.0-android.apk`（Capacitor 壳，`com.textbook.loop`，minSdk 23 / targetSdk 35，debug 签名，内置 API 指向 `https://114-55-1-139.sslip.io/api`） |

## 本版验证基线（2026-12-05 全绿）

| 项 | 结果 |
| --- | --- |
| `.\mvnw.cmd -B test "-DargLine=-Djdk.attach.allowAttachSelf=true"` | 66 / 66 通过（沙箱内 Mockito 需显式允许 self-attach） |
| `tools\smoke.ps1` | 17 / 17 通过 |
| `tools\e2e-trade.ps1`（mock 实例） | 24 / 24 通过 |
| `node tools\flows.mjs --base=http://127.0.0.1:8090` | 138 / 138 通过（14 段全链路，第 14 段为多校与教务端） |
| `node tools\check-clicks.mjs` | 63 个 `.vue` / 274 个可点元素 / 0 问题 |
| `node tools\check-clicks.mjs --live` | web 28 条 / admin 18 条，0 异常 |
| `node tools\check-clicks.mjs --clicks` | 124 次点击 / 0 个没反应 |
| `pnpm --dir web build`、`pnpm --dir admin build` | 通过 |

## 本版范围

- **包含**：11 个任务书功能模块 / 5 类角色；v1.1 套装书；v1.2 服务费卖方阶梯付 + 支付流水 + 订单确认/地点时间确认流；**v1.3 多校（学校字典 42 表、按距离排序、切换学校过滤课程/教材/商品）与教务端（`ACADEMIC` 附加身份、本校学生认证审核、院系专业维护、教材 CSV 批量导入、本校成交明细）**；实名（阿里云二要素）与学生认证；商户独立账号与工作台；运营推广（1% 成交提成 + 0.1 元/人拉新 + 按周/月收入趋势）；平台服务费（卖方阶梯支付，1/2/3 元或 10%）与看板营收；管理后台；部署脚本与 ECS 手册；`docs/01–13` 与 Word 版。
- **不包含（明确不做）**：问卷回收与统计（作者 2026-12-04 决定先不管，论文写"后续工作"）、微信/支付宝真实支付通道（`PaymentService` 已做通道抽象与配置位，缺商户号与证书，当前 `app.pay-provider=mock`）、图片上 OSS、运营提现打款（只做流水状态对账）、小程序主线演进（参考实现）。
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

演示账号：管理员 `13800000001 / admin123`；买家 `13800000002`、卖家 `13800000003`、运营 `13800000006`（`123456`）；**教务 `13800000007 / 123456`（桂林航天工业学院）**；商户 `13900008888 / 123456`（商户登录）。
