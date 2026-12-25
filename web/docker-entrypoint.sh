#!/bin/sh
# 容器启动时决定用哪份 nginx 配置（优先级从高到低）：
#   1. IP 证书存在（/etc/letsencrypt/live/ip-<IP>/fullchain.pem）→ IP 证书模板（80 跳 443，443 用 IP 证书）
#   2. 域名证书存在（/etc/letsencrypt/live/<HTTPS_DOMAIN>/fullchain.pem）→ 域名 HTTPS 模板
#   3. 都没有 → HTTP 模板（80 直接托管，含 acme 校验目录，便于首次签发）
# IP 可用 HTTPS_IP 环境变量指定；未指定时自动探测 live/ip-* 目录。
set -e

CONF=/etc/nginx/conf.d/default.conf
DOMAIN="${HTTPS_DOMAIN:-}"
IP="${HTTPS_IP:-}"

if [ -z "$IP" ]; then
  for d in /etc/letsencrypt/live/ip-*; do
    if [ -f "$d/fullchain.pem" ]; then
      IP="${d##*/ip-}"
      break
    fi
  done
fi

if [ -n "$IP" ] && [ -f "/etc/letsencrypt/live/ip-$IP/fullchain.pem" ]; then
  sed "s/__IP__/$IP/g" /etc/nginx/templates/https-ip.conf > "$CONF"
  echo "[web] HTTPS 模式（IP 证书）：https://$IP"
elif [ -n "$DOMAIN" ] && [ -f "/etc/letsencrypt/live/$DOMAIN/fullchain.pem" ]; then
  sed "s/__DOMAIN__/$DOMAIN/g" /etc/nginx/templates/https.conf > "$CONF"
  echo "[web] HTTPS 模式：$DOMAIN"
else
  cp /etc/nginx/templates/http.conf "$CONF"
  echo "[web] HTTP 模式（未找到证书${DOMAIN:+：$DOMAIN}）"
fi

exec nginx -g 'daemon off;'
