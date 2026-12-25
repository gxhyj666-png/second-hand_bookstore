#!/usr/bin/env bash
# 续期 Let's Encrypt 证书并让 nginx 生效。建议加进 root 的 crontab：
#   17 3 * * * bash /opt/renew-cert.sh >> /var/log/tl-cert.log 2>&1
#   （deploy/update-server.sh 会自动幂等写入这条 crontab）
#
# 两类证书都会尝试续期，任何一个失败都不阻止 nginx reload（旧证书继续生效）：
#   - ip-<IP>  IP 证书（Let's Encrypt shortlived 作用域，约 6 天有效，必须每天检查续期）
#   - 域名证书（如果存在）
# --no-random-sleep-on-renew：certbot 5.x 非交互 renew 默认随机延迟最多几分钟，cron 里不需要等。
set -uo pipefail
REPO_DIR="${REPO_DIR:-/opt/second-hand_bookstore}"
CERT_DIR="${CERT_DIR:-/opt/letsencrypt}"
ACME_DIR="${ACME_DIR:-/opt/acme}"

echo "== $(date '+%F %T') 证书续期"
CERT_NAMES=$(docker run --rm -v "$CERT_DIR:/etc/letsencrypt" certbot/certbot certificates 2>/dev/null \
  | sed -n 's/^  Certificate Name: //p' | tr -d '\r')
if [ -z "$CERT_NAMES" ]; then
  echo "没有找到证书，跳过续期"
else
  for name in $CERT_NAMES; do
    echo "-- 续期 $name"
    docker run --rm -v "$CERT_DIR:/etc/letsencrypt" -v "$ACME_DIR:/var/www/acme" certbot/certbot \
      renew --cert-name "$name" --webroot -w /var/www/acme --quiet --no-random-sleep-on-renew \
      || echo "续期 $name 失败（旧证书仍有效）"
  done
fi

cd "$REPO_DIR" || exit 1
docker compose exec -T web nginx -s reload && echo "nginx 已 reload" || echo "reload 失败（web 未运行？）"
