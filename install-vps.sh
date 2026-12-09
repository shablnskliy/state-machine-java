#!/usr/bin/env bash
# Ubuntu 24.04. Run as root beside state-machine.jar.
set -Eeuo pipefail
umask 077

APP_PORT=3100
WEB_PORT=8088
PUBLIC_IP="${1:?Укажите IP сервера: bash install-vps.sh 141.133.189.62}"
PUBLIC_ORIGIN="http://${PUBLIC_IP}:${WEB_PORT}"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR=/opt/state-machine
NGINX_CONF=/etc/nginx/conf.d/state-machine.conf
SERVICE_FILE=/etc/systemd/system/state-machine.service
ENV_FILE=/etc/state-machine.env

fail() { echo "$*" >&2; exit 1; }
[[ "$PUBLIC_IP" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || fail "Укажите IPv4-адрес сервера."
[[ $EUID -eq 0 ]] || fail "Запустите установщик от root."
[[ -s "$SCRIPT_DIR/state-machine.jar" ]] || fail "Положите state-machine.jar рядом с install-vps.sh."
command -v systemctl >/dev/null || fail "Нужен сервер с systemd."
command -v ss >/dev/null || fail "Не найдена команда ss."

# Dedicated ports avoid sharing listeners with the existing ISPmanager sites.
for port in "$APP_PORT" "$WEB_PORT"; do
    if ss -H -ltn "sport = :$port" | grep -q .; then
        fail "Порт $port уже занят. Установка остановлена до изменения конфигурации."
    fi
done
[[ ! -e "$SERVICE_FILE" && ! -e "$NGINX_CONF" && ! -e "$ENV_FILE" && ! -e "$APP_DIR" ]] ||
    fail "Установка state-machine уже существует. Нужна проверка перед обновлением."

export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y openjdk-21-jre-headless curl unzip openssl
if ! command -v nginx >/dev/null; then
    apt-get install -y nginx
fi
nginx -t
nginx -T 2>&1 | grep -F 'include /etc/nginx/conf.d/*.conf;' >/dev/null ||
    fail "Nginx не подключает /etc/nginx/conf.d/*.conf. Нужна адаптация под его конфигурацию."
unzip -t "$SCRIPT_DIR/state-machine.jar" >/dev/null
JAVA_BIN=/usr/lib/jvm/java-21-openjdk-amd64/bin/java
[[ -x "$JAVA_BIN" ]] || fail "Не найден Java 21 для amd64."

if ! id state-machine >/dev/null 2>&1; then
    useradd --system --user-group --home-dir "$APP_DIR" --shell /usr/sbin/nologin state-machine
fi
install -d -o root -g state-machine -m 0750 "$APP_DIR"
install -o root -g state-machine -m 0640 "$SCRIPT_DIR/state-machine.jar" "$APP_DIR/state-machine.jar"

ADMIN_SECRET="$(openssl rand -hex 18)"
cat > "$ENV_FILE" <<EOF
HOST=127.0.0.1
PORT=$APP_PORT
SERVER_FORWARD_HEADERS_STRATEGY=native
ALLOWED_ORIGINS=$PUBLIC_ORIGIN
ADMIN_PASSWORD=$ADMIN_SECRET
MIGRATED_EVENTS=submit,approve
EOF
chmod 600 "$ENV_FILE"

cat > "$SERVICE_FILE" <<EOF
[Unit]
Description=State Machine with Prototype and Strangler Fig
After=network.target

[Service]
Type=simple
User=state-machine
Group=state-machine
WorkingDirectory=$APP_DIR
EnvironmentFile=$ENV_FILE
ExecStart=$JAVA_BIN -Xms32m -Xmx256m -jar $APP_DIR/state-machine.jar
Restart=on-failure
RestartSec=5
SuccessExitStatus=143
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
UMask=0077
MemoryMax=512M
CPUQuota=100%

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable --now state-machine
ready=false
for attempt in {1..60}; do
    if curl --fail --silent --max-time 2 "http://127.0.0.1:$APP_PORT/api/v1/schemas/active" >/dev/null; then
        ready=true
        break
    fi
    sleep 1
done
if [[ "$ready" != true ]]; then
    journalctl -u state-machine -n 50 --no-pager
    fail "Java-приложение не запустилось. Настройка Nginx ещё не добавлена."
fi

cat > "$NGINX_CONF" <<EOF
server {
    listen $WEB_PORT;
    server_name $PUBLIC_IP;
    client_max_body_size 2m;

    location / {
        proxy_pass http://127.0.0.1:$APP_PORT;
        proxy_http_version 1.1;
        proxy_set_header Host \$http_host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_set_header X-Forwarded-Port \$server_port;
        proxy_read_timeout 60s;
    }
}
EOF
if ! nginx -t; then
    mv "$NGINX_CONF" "$NGINX_CONF.disabled"
    fail "Новая конфигурация Nginx отключена после ошибки проверки."
fi
systemctl enable nginx
if systemctl is-active --quiet nginx; then
    systemctl reload nginx
else
    systemctl start nginx
fi
curl --fail --silent --show-error --max-time 15 \
    -H "Host: $PUBLIC_IP:$WEB_PORT" "http://127.0.0.1:$WEB_PORT/config.json"
printf '\n'
curl --fail --silent --show-error --max-time 15 \
    -H "Host: $PUBLIC_IP:$WEB_PORT" -H "Origin: $PUBLIC_ORIGIN" \
    -H 'Content-Type: application/json' -d '{}' \
    "http://127.0.0.1:$WEB_PORT/api/v1/sessions" >/dev/null
echo "Приложение запущено: $PUBLIC_ORIGIN"
echo "Логин администратора: admin"
echo "Пароль администратора: $ADMIN_SECRET"
echo "Пароль также хранится в /etc/state-machine.env, доступном root."
echo "Публикации и клиентские сессии хранятся в памяти до перезапуска."
