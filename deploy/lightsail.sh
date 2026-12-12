#!/usr/bin/env bash
# Deploy Listily to an AWS Lightsail instance. Safe to re-run: the first run creates the server,
# later runs just upload the code and rebuild.
#
#   ADMIN_EMAIL=you@example.com ./deploy/lightsail.sh
#
# After the first deploy, plain ./deploy/lightsail.sh reuses the same domain, region and email.
#
# Optional settings (environment variables):
#   DOMAIN        Your own domain, already pointing at the static IP. Default: <ip>.sslip.io
#   AWS_REGION    Default: your AWS CLI region, else us-east-1   AWS_PROFILE  Any profile from ~/.aws/config
#   NAME          Instance name, default listily
#   RAM_GB        Instance size in GB: 1 (~$7/mo) or 2 (~$12/mo, default)
#   SMTP_HOST SMTP_PORT SMTP_USERNAME SMTP_PASSWORD MAIL_FROM   Real email (e.g. Amazon SES SMTP).
#                 Saved on the server; later deploys keep it unless SMTP_HOST is given again.
set -euo pipefail

# Settings from the last successful deploy are reused unless set again on the command line.
STATE="$(cd "$(dirname "$0")" && pwd)/.lightsail-${NAME:-listily}.env"
if [ -f "$STATE" ]; then
  while IFS="=" read -r k v; do if [ -n "$k" ] && [ -z "${!k:-}" ]; then export "$k=$v"; fi; done < "$STATE"
fi

: "${ADMIN_EMAIL:?Set ADMIN_EMAIL to the address that gets the first account invite}"
case "$ADMIN_EMAIL" in
  *@example.com|*@example.org) echo "ADMIN_EMAIL is a placeholder; use your real address (it's used for the HTTPS certificate too)"; exit 1 ;;
  ?*@?*.?*) ;;
  *) echo "ADMIN_EMAIL doesn't look like an email address: $ADMIN_EMAIL"; exit 1 ;;
esac
NAME=${NAME:-listily}
REGION=${AWS_REGION:-$(aws configure get region 2>/dev/null || true)}
REGION=${REGION:-us-east-1}
RAM_GB=${RAM_GB:-2}
KEY_NAME=${NAME}-key
KEY_FILE=$HOME/.ssh/${NAME}_lightsail
IP_NAME=${NAME}-ip
ROOT=$(cd "$(dirname "$0")/.." && pwd)
lsail() { aws lightsail --region "$REGION" "$@"; }
step() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }

command -v aws >/dev/null || { echo "Install the AWS CLI first: brew install awscli"; exit 1; }
aws sts get-caller-identity >/dev/null || { echo "Not signed in to AWS. Run: aws login   (or aws configure / aws sso login)"; exit 1; }

step "SSH key"
[ -f "$KEY_FILE" ] || ssh-keygen -q -t rsa -b 4096 -N '' -C "$NAME-lightsail" -f "$KEY_FILE"
if ! lsail get-key-pair --key-pair-name "$KEY_NAME" >/dev/null 2>&1; then
  lsail import-key-pair --key-pair-name "$KEY_NAME" --public-key-base64 "file://$KEY_FILE.pub" >/dev/null
fi

if ! lsail get-instance --instance-name "$NAME" >/dev/null 2>&1; then
  step "Creating instance $NAME ($RAM_GB GB) in $REGION"
  BUNDLE=$(lsail get-bundles --query "bundles[?isActive && ramSizeInGb==\`${RAM_GB}.0\` && contains(supportedPlatforms,'LINUX_UNIX') && !contains(bundleId,'ipv6')].bundleId | [0]" --output text)
  BLUEPRINT=$(lsail get-blueprints --query "blueprints[?isActive && starts_with(blueprintId,'ubuntu_24_04')].blueprintId | [0]" --output text)
  [ "$BUNDLE" != None ] && [ "$BLUEPRINT" != None ] || { echo "No $RAM_GB GB Linux plan or Ubuntu 24.04 image in $REGION"; exit 1; }
  lsail create-instances --instance-names "$NAME" --availability-zone "${REGION}a" \
    --blueprint-id "$BLUEPRINT" --bundle-id "$BUNDLE" --key-pair-name "$KEY_NAME" \
    --user-data '#!/bin/bash
set -e
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
echo "/swapfile none swap sw 0 0" >> /etc/fstab
apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y docker.io docker-compose-v2 rsync
systemctl enable --now docker
usermod -aG docker ubuntu' >/dev/null
  until [ "$(lsail get-instance-state --instance-name "$NAME" --query state.name --output text)" = running ]; do sleep 5; done
  # Daily snapshots (~$1/mo) so the database can be restored.
  lsail enable-add-on --resource-name "$NAME" \
    --add-on-request 'addOnType=AutoSnapshot,autoSnapshotAddOnRequest={snapshotTimeOfDay=07:00}' >/dev/null || true
fi

step "Static IP and firewall"
lsail get-static-ip --static-ip-name "$IP_NAME" >/dev/null 2>&1 || lsail allocate-static-ip --static-ip-name "$IP_NAME" >/dev/null
[ "$(lsail get-static-ip --static-ip-name "$IP_NAME" --query staticIp.isAttached --output text)" = True ] \
  || lsail attach-static-ip --static-ip-name "$IP_NAME" --instance-name "$NAME" >/dev/null
IP=$(lsail get-static-ip --static-ip-name "$IP_NAME" --query staticIp.ipAddress --output text)
lsail put-instance-public-ports --instance-name "$NAME" --port-infos \
  fromPort=22,toPort=22,protocol=tcp fromPort=80,toPort=80,protocol=tcp fromPort=443,toPort=443,protocol=tcp >/dev/null
DOMAIN=${DOMAIN:-${IP//./-}.sslip.io}
echo "IP $IP, site https://$DOMAIN"

SSH=(ssh -i "$KEY_FILE" -o StrictHostKeyChecking=accept-new -o ConnectTimeout=5 "ubuntu@$IP")
step "Waiting for the server to finish setting up (first run takes a few minutes)"
until "${SSH[@]}" true 2>/dev/null; do sleep 5; done
"${SSH[@]}" 'cloud-init status --wait >/dev/null; command -v docker >/dev/null' || { echo "Server setup failed; see: ssh -i $KEY_FILE ubuntu@$IP sudo cat /var/log/cloud-init-output.log"; exit 1; }

step "Uploading code"
rsync -az --delete -e "ssh -i $KEY_FILE" \
  --exclude node_modules --exclude target --exclude frontend/dist --exclude .claude --exclude .git \
  --exclude deploy/secrets.env --exclude deploy/app.env --exclude deploy/mail.env \
  "$ROOT/" "ubuntu@$IP:listily/"

step "Writing settings"
# Secrets are generated on the server once and never leave it.
"${SSH[@]}" 'cd listily/deploy && [ -f secrets.env ] || { umask 077; P=$(openssl rand -hex 24);
  printf "POSTGRES_PASSWORD=%s\nDB_PASSWORD=%s\nJWT_SECRET=%s\n" "$P" "$P" "$(openssl rand -hex 32)" > secrets.env; }'
printf 'DOMAIN=%s\nAPP_BASE_URL=https://%s\nADMIN_EMAIL=%s\n' "$DOMAIN" "$DOMAIN" "$ADMIN_EMAIL" \
  | "${SSH[@]}" 'umask 077; cat > listily/deploy/app.env'
# Email settings are kept on the server between deploys; they're only replaced when SMTP_HOST is given.
if [ -n "${SMTP_HOST:-}" ]; then
  {
    echo "MAIL_FROM=${MAIL_FROM:-Listily <no-reply@$DOMAIN>}"
    echo "SPRING_MAIL_HOST=$SMTP_HOST"
    echo "SPRING_MAIL_PORT=${SMTP_PORT:-587}"
    echo "SPRING_MAIL_USERNAME=${SMTP_USERNAME:-}"
    echo "SPRING_MAIL_PASSWORD=${SMTP_PASSWORD:-}"
    echo "SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true"
    echo "SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true"
    echo "SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED=true"
  } | "${SSH[@]}" 'umask 077; cat > listily/deploy/mail.env'
fi
"${SSH[@]}" 'umask 077; touch listily/deploy/mail.env'

step "Building and starting (first build takes 5-10 minutes)"
"${SSH[@]}" 'cd listily/deploy && sudo docker compose -f docker-compose.prod.yml up -d --build --remove-orphans && sudo docker image prune -f >/dev/null'

step "Waiting for the site"
for _ in $(seq 1 60); do
  code=$(curl -s -o /dev/null -w '%{http_code}' "https://$DOMAIN/api/me" || true)
  [ "$code" = 401 ] && break; sleep 5
done
[ "$code" = 401 ] && echo "Up: https://$DOMAIN" || echo "Not answering yet (last status $code). Logs: ssh -i $KEY_FILE ubuntu@$IP 'cd listily/deploy && sudo docker compose -f docker-compose.prod.yml logs --tail 100'"

INVITE=$("${SSH[@]}" 'cd listily/deploy && sudo docker compose -f docker-compose.prod.yml logs app 2>/dev/null | grep -o "First-account invite.*" | tail -1' || true)
[ -n "$INVITE" ] && printf '\n%s\nOpen that link to create your account.\n' "$INVITE"
echo
echo "SSH in:   ssh -i $KEY_FILE ubuntu@$IP"
printf 'AWS_REGION=%s\nDOMAIN=%s\nADMIN_EMAIL=%s\n' "$REGION" "$DOMAIN" "$ADMIN_EMAIL" > "$STATE"
echo "Redeploy: ./deploy/lightsail.sh   (reuses $DOMAIN, $REGION and $ADMIN_EMAIL)"
