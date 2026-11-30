#!/bin/sh
# 容器启动时决定用 HTTP 还是 HTTPS 配置：
#   - 证书目录里有对应域名的 fullchain.pem → 用 https 模板（80 跳 443 + 443 反代）
#   - 没有证书 → 用 http 模板（80 直接托管，含 acme 校验目录，便于首次签发）
# 这样同一份镜像既能先跑 HTTP 签发证书，签发完 restart 一次就切到 HTTPS。
set -e

CONF=/etc/nginx/conf.d/default.conf
DOMAIN="${HTTPS_DOMAIN:-}"

if [ -n "$DOMAIN" ] && [ -f "/etc/letsencrypt/live/$DOMAIN/fullchain.pem" ]; then
  sed "s/__DOMAIN__/$DOMAIN/g" /etc/nginx/templates/https.conf > "$CONF"
  echo "[web] HTTPS 模式：$DOMAIN"
else
  cp /etc/nginx/templates/http.conf "$CONF"
  echo "[web] HTTP 模式（未找到证书${DOMAIN:+：$DOMAIN}）"
fi

exec nginx -g 'daemon off;'
