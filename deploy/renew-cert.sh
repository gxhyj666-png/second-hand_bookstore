#!/usr/bin/env bash
# 续期 Let's Encrypt 证书并让 nginx 生效。建议加进 root 的 crontab：
#   17 3 * * * bash /opt/renew-cert.sh >> /var/log/tl-cert.log 2>&1
set -uo pipefail
REPO_DIR="${REPO_DIR:-/opt/second-hand_bookstore}"
CERT_DIR="${CERT_DIR:-/opt/letsencrypt}"
ACME_DIR="${ACME_DIR:-/opt/acme}"

echo "== $(date '+%F %T') 证书续期"
docker run --rm -v "$CERT_DIR:/etc/letsencrypt" -v "$ACME_DIR:/var/www/acme" certbot/certbot \
  renew --webroot -w /var/www/acme --quiet || { echo "续期失败"; exit 1; }

# 只有真的续了才 reload（renew 返回 0 不代表有更新，reload 无害，直接做）
cd "$REPO_DIR" || exit 1
docker compose exec -T web nginx -s reload && echo "nginx 已 reload" || echo "reload 失败（web 未运行？）"
