# 部署（阿里云 ECS · Docker Compose）

面向：2 vCPU 4 GB 的入门 ECS（Alibaba Cloud Linux 3 / Ubuntu 22.04），用 Docker Compose 一把起。
本地开发不需要看这个文件。

## 0. 前置

- 已购买 ECS 并拿到公网 IP，安全组放行 **22**、**80**（测试期可加 **8088**）；
- 系统盘 ≥ 40 GB；
- 已 `ssh root@<IP>` 登录。

## 1. 一键准备

```bash
bash deploy/ecs-setup.sh
```

脚本做了这些事：装基础工具 → 用阿里云镜像装 Docker → 写 `/etc/docker/daemon.json`（镜像加速 + 日志限额）→
内存 < 6 GB 时自动加 2 GB swap → 设时区 → 调文件句柄 → 放行 firewalld 的 80/22。

## 2. 上传代码

在**本机**执行（Windows 用 Git Bash 或 PowerShell 均可）：

```bash
scp -r ./* root@<IP>:/opt/second-hand_bookstore/
```

或用 git（服务器能连 GitHub 时）：

```bash
ssh root@<IP>
git clone <仓库地址> /opt/second-hand_bookstore
```

## 3. 启动

```bash
cd /opt/second-hand_bookstore
docker compose up -d --build        # 首次约 5–10 分钟
docker compose ps
curl http://127.0.0.1:8088/v1/health
```

访问：

| 入口 | 地址 | 账号 |
| --- | --- | --- |
| 用户端 | `https://<IP 连字符>.sslip.io/`（本机现为 `https://114-55-1-139.sslip.io/`） | 自己注册，admin/admin123 也可直接登 |
| 管理后台 | `https://<IP 连字符>.sslip.io:8080/` | admin / admin123 |
| 接口 | `https://<IP 连字符>.sslip.io/v1/health` | — |

> HTTP（`http://<IP>/`）现在会 301 跳到 HTTPS；需要临时访问明文时用 `http://<IP>:8088` 直连后端接口。

## 3.5 运行期开关：`.env`

`docker compose` 会自动读仓库根目录的 `.env`（**不进仓库**）。模板见 `deploy/env.example`：

```bash
APP_SMS_PROVIDER=spug                       # 默认 mock；spug = 真实发短信
APP_SPUG_TEMPLATE_CODE=L_TLxxxxxxxxxxxx     # Spug 控制台「短信验证码 → 模板详情」里的调用 URL 末尾
APP_ISBN_PROVIDER=market                    # 默认 mock；market = 阿里云云市场 ISBN 图书库
APP_IDENTITY_PROVIDER=aliyun                # 默认 mock；aliyun = 阿里云云市场身份证二要素
ALIYUN_MARKET_APPCODE=xxxxxxxxxxxxxxxxxxxx  # 云市场控制台「已购买的服务 → 详情」里的 AppCode（ISBN 与实名共用）
```

> **不配 `APP_ISBN_PROVIDER=market` 时**，`GET /v1/isbn/{isbn}` 命中本地教材库以外的编号会返回
> `{"found":false,"source":"mock","message":"开发模式未接第三方图书库…"}`，发布页扫码后也只会提示这句话。
> 配好重建后同一接口应返回 `"source":"aliyun-market"`。
>
> **不配 `APP_IDENTITY_PROVIDER=aliyun` 时**，实名认证是 mock（只做本地校验位检查，任何姓名都能过）。
> 配成 `aliyun` 后走「身份证实名认证-二要素」真实通道：姓名与身份证号必须真实一致，
> 编造的号会返回 `40900 实名认证未通过：身份证号和姓名不一致`。所以**演示与答辩用已经认证过的账号**
> （`13800000002` 买家 / `13800000003` 卖家），新注册账号要么填真实信息、要么由管理员在后台处理。
> 验证：`docker exec tl-server printenv APP_IDENTITY_PROVIDER APP_ISBN_PROVIDER` 应输出 `aliyun` 与 `market`。

改完只需重建 server 容器（不用重新 build 前端）：

```bash
docker compose up -d --force-recreate server
curl -s http://127.0.0.1:8088/v1/health
```

> **Spug 侧还有一步**：控制台「开发者设置 → IP 白名单」要包含服务器出口 IP，否则 `/sms` 返回 `IP 不在白名单`。
> 本机（Windows）可用 `tools/update-server.ps1` 一键更新：它会把 `deploy/server.env` 上传到 `/opt/second-hand_bookstore/.env` 再重建。
> 线上地址 `114.55.1.139` 已绑定弹性公网 IP（EIP），停止/启动后**不再变化**，白名单加一次即可长期有效。
>
> 验证真实短信已生效：`POST /v1/auth/sms-code` 返回 `{"provider":"spug","devCode":null,"sent":true}`，
> 后台日志出现 `Spug 短信已提交：to=138****0002 request_id=...`。

## 3.6 HTTPS（不用买域名）

用户端要支持「页内实时扫码」就必须是安全上下文——`getUserMedia` 在 `http://` 下被浏览器直接禁用。做法是拿一个**免费的通配 DNS** 去申请 Let's Encrypt 证书：

```bash
# IP 里的点换成连字符即可，sslip.io 会把它解析回 IP
# 114.55.1.139  ->  114-55-1-139.sslip.io
dig +short 114-55-1-139.sslip.io          # 应返回 114.55.1.139
```

一次性操作（已在本机完成）：

1. `.env` 加 `HTTPS_DOMAIN=114-55-1-139.sslip.io`（`tools/update-server.ps1` 会把本机 `deploy/server.env` 传上去）。
2. 阿里云安全组入方向放行 **TCP 443**（`0.0.0.0/0`），否则浏览器拿不到任何响应。
3. 服务器上执行 `bash /opt/enable-https.sh`：先 `docker compose up -d --build web`（HTTP 模板留出 acme 目录）→ `certbot certonly --webroot` 签发 → 重建 web 容器（此时证书已存在，`web/docker-entrypoint.sh` 自动换成 `nginx-https.conf`）。
4. 验证：`curl -I https://114-55-1-139.sslip.io/` 返回 200，`curl -I http://114.55.1.139/` 返回 301。

证书有效期 90 天，续期：

```bash
bash /opt/renew-cert.sh        # certbot renew + nginx -s reload
# crontab 建议：
17 3 * * * bash /opt/renew-cert.sh >> /var/log/tl-renew.log 2>&1
```

实现细节：`web/nginx-https.conf` 是模板（`__DOMAIN__` 由容器启动脚本用 `sed` 替换），`web/Dockerfile` 同时打包 `http.conf` 与 `https.conf` 两份模板，`/opt/letsencrypt` 与 `/opt/acme` 以只读/绑定卷挂进容器。

## 4. 小内存机器（2C4G）已做的调优

已写进 `docker-compose.yml`，不需要额外操作：

| 服务 | 限制 | 原因 |
| --- | --- | --- |
| mysql | `--innodb-buffer-pool-size=128M --performance-schema=OFF`，`mem_limit 512m` | 默认缓冲池 128 MB 起、performance_schema 另占百兆 |
| server | `JAVA_TOOL_OPTIONS=-Xmx512m -Xss256k`，`mem_limit 768m` | 给 JVM 明确上限，避免和 MySQL 抢 |
| web / admin | `mem_limit 64m` | 纯静态 |

> 后端当前没有引入 Redis 依赖，因此 compose 里不再启动 redis 容器（省约 200 MB 内存）。
>
> 阿里云 / 华为云环境请看更具体的 `deploy/cloud-ecs.md`（含无 compose 插件时的 `run-with-docker.sh` 用法与 2 GB 内存方案）。

另外 3306 / 6379 只绑 `127.0.0.1`，公网访问不到。

## 5. 常见问题

**`docker compose up` 卡在拉镜像**
`docker compose config` 看镜像名是否被加速器劫持；必要时 `docker pull mysql:8.0` 单独试。

**接口 502 / 页面白屏**
`docker compose logs -f server` 看是否连不上 MySQL（等待 healthcheck 通过通常要 20–40 秒）；`docker compose ps` 看 mysql 是否 healthy。

**磁盘满**
`docker system prune -af --volumes`（会删掉未使用的卷，注意备份）＋ 不要反复 `--build`；建议本地构建后用 `docker save` 传镜像。

**SSL / 域名**
本机没有域名也可以：用 `sslip.io` 的通配解析（`114-55-1-139.sslip.io` → `114.55.1.139`）申请 Let's Encrypt 证书，见 3.6 节。真要用自己的域名：先备案或解析到香港/海外节点，再改 `HTTPS_DOMAIN` 重跑 `bash /opt/enable-https.sh`。

**关机省钱**
控制台「停止」实例即可（不释放），下次「启动」后 `docker compose start` 恢复；磁盘与数据保留，按小时计费停摆。

## 6. 演示结束后

```bash
mysqldump -uroot -proot textbook_loop > /opt/backup-$(date +%F).sql
```

把备份拉回本机留档，再在控制台停止实例。
