#!/usr/bin/env bash
# 给用户端 Web 配 HTTPS（Let's Encrypt，HTTP-01 webroot 校验）
#
# 用法（在服务器上跑，仓库需已在 /opt/second-hand_bookstore）：
#   HTTPS_DOMAIN=114-55-1-139.sslip.io bash /opt/enable-https.sh
#   # 或者已经有自己的域名：
#   HTTPS_DOMAIN=book.example.com bash /opt/enable-https.sh
#
# 前置条件：
#   1. 域名 / sslip.io 这类通配解析必须已经指向这台服务器的公网 IP
#   2. 80 端口能从公网访问（阿里云安全组放行，Let's Encrypt 要用）
#   3. 仓库是这个版本（web 镜像里有 http/https 两套 nginx 模板 + entrypoint）
#
# 做完的事：
#   1. 先把 web 容器用「HTTP 模板 + acme 校验目录」重建起来
#   2. 用 certbot 容器签发证书到宿主机 /opt/letsencrypt
#   3. 重启 web，entrypoint 发现证书后自动切到 HTTPS 模板（80 跳 443）
set -uo pipefail

DOMAIN="${HTTPS_DOMAIN:-}"
REPO_DIR="${REPO_DIR:-/opt/second-hand_bookstore}"
CERT_DIR="${CERT_DIR:-/opt/letsencrypt}"
ACME_DIR="${ACME_DIR:-/opt/acme}"
EMAIL="${CERT_EMAIL:-}"

fail() { echo "RESULT=false CODE=$1 MSG=$2"; exit 1; }

[ -n "$DOMAIN" ] || fail E_DOMAIN "请用 HTTPS_DOMAIN=你的域名 运行"
[ -d "$REPO_DIR/.git" ] || fail E_REPO "仓库不存在：$REPO_DIR"
command -v docker >/dev/null 2>&1 || fail E_DOCKER "docker 不可用"
docker compose version >/dev/null 2>&1 || fail E_COMPOSE "docker compose 插件不可用"

cd "$REPO_DIR" || fail E_CD "进不去 $REPO_DIR"

# 域名必须已经解析到本机公网 IP，否则 HTTP-01 校验一定失败
PUBIP="$(curl -fsS --max-time 8 https://ifconfig.me 2>/dev/null || true)"
RESOLVED="$(getent hosts "$DOMAIN" | awk '{print $1}' | head -n1)"
echo "== 域名解析：$DOMAIN -> ${RESOLVED:-<空>}，本机出口 IP：${PUBIP:-<未知>}"
[ -n "$RESOLVED" ] || fail E_DNS "$DOMAIN 没有解析记录（sslip.io 需要形如 114-55-1-139.sslip.io）"
[ -z "$PUBIP" ] || [ "$RESOLVED" = "$PUBIP" ] || echo "!! 解析 IP 与本机出口 IP 不一致，校验可能失败（继续尝试）"

# .env 里也写上域名，compose 传给 web 容器
touch .env
if grep -q '^HTTPS_DOMAIN=' .env; then
  sed -i "s|^HTTPS_DOMAIN=.*|HTTPS_DOMAIN=$DOMAIN|" .env
else
  printf '\nHTTPS_DOMAIN=%s\n' "$DOMAIN" >> .env
fi

mkdir -p "$ACME_DIR" "$CERT_DIR"

echo "== [1/3] 用 HTTP 模板重建 web（含 acme 校验目录）"
docker compose up -d --build web >/dev/null 2>&1 || fail E_BUILD "web 重建失败（看 docker compose logs web）"
sleep 5
curl -fsS --max-time 8 -o /dev/null "http://127.0.0.1/.well-known/acme-challenge/health-probe" \
  && echo "   acme 目录可访问" || echo "   !! acme 探测返回非 200（404 也算正常，说明目录已挂上）"

echo "== [2/3] 用 certbot 签发证书：$DOMAIN"
if [ -f "$CERT_DIR/live/$DOMAIN/fullchain.pem" ]; then
  echo "   已有证书，改为续期"
  docker run --rm -v "$CERT_DIR:/etc/letsencrypt" -v "$ACME_DIR:/var/www/acme" certbot/certbot \
    renew --webroot -w /var/www/acme --quiet || fail E_CERT "证书续期失败"
else
  CERTBOT_ARGS=(certonly --webroot -w /var/www/acme -d "$DOMAIN" --agree-tos --non-interactive)
  if [ -n "$EMAIL" ]; then
    CERTBOT_ARGS+=(--email "$EMAIL")
  else
    CERTBOT_ARGS+=(--register-unsafely-without-email)
  fi
  docker run --rm -v "$CERT_DIR:/etc/letsencrypt" -v "$ACME_DIR:/var/www/acme" certbot/certbot \
    "${CERTBOT_ARGS[@]}" || fail E_CERT "证书签发失败（检查 80 端口安全组与域名解析）"
fi

echo "== [3/3] 重启 web，切到 HTTPS"
docker compose up -d --force-recreate web >/dev/null 2>&1 || fail E_RESTART "web 重启失败"
sleep 5
CODE="$(curl -fsS --max-time 10 -o /dev/null -w '%{http_code}' "https://$DOMAIN/" 2>/dev/null || true)"
[ "$CODE" = "200" ] || fail E_HTTPS "https://$DOMAIN/ 没返回 200（实际：${CODE:-连接失败}）"

echo "RESULT=true CODE=OK MSG=https://$DOMAIN/ 已启用"
