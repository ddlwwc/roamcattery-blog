#!/usr/bin/env bash
set -euo pipefail

DEPLOY_DIR=/opt/roamcattery-blog
WORK_DIR="$DEPLOY_DIR/.incoming"
ARCHIVE="${ARCHIVE:-$WORK_DIR/jib-image.tar.gz}"
CONTAINER=roamcattery-blog
DB_CONTAINER=blog-mysql
APP_PORT="${APP_PORT:-8091}"

log() { printf '[deploy] %s\n' "$*"; }
fail() { printf '[deploy][ERROR] %s\n' "$*" >&2; exit 1; }

log "build=${BUILD_TAG:-unknown} host=$(hostname)"
command -v docker >/dev/null 2>&1 || fail "docker not found"
docker info >/dev/null 2>&1 || fail "docker daemon is unavailable"
[ "$(docker inspect -f '{{.State.Running}}' "$DB_CONTAINER" 2>/dev/null || true)" = "true" ] || fail "existing MySQL container $DB_CONTAINER is not running"
[ -f "$ARCHIVE" ] || fail "deploy archive missing: $ARCHIVE"

mkdir -p "$DEPLOY_DIR/data/uploads"

if [ ! -f "$DEPLOY_DIR/.env" ]; then
  umask 077
  rand_hex() {
    if command -v openssl >/dev/null 2>&1; then
      openssl rand -hex "$1"
    else
      head -c "$1" /dev/urandom | od -An -tx1 | tr -d ' \n'
    fi
  }
  DB_PASSWORD="$(rand_hex 24)"
  BLOG_ADMIN_PASSWORD="$(rand_hex 12)"
  BLOG_JWT_SECRET="$(rand_hex 32)"
  cat > "$DEPLOY_DIR/.env" <<EOF
APP_IMAGE=roamcattery-blog:latest
APP_PORT=8091
DB_HOST=blog-mysql
DB_PORT=3306
DB_NAME=roamcattery_blog
DB_USERNAME=roamcattery
DB_PASSWORD=$DB_PASSWORD
BLOG_ADMIN_PASSWORD=$BLOG_ADMIN_PASSWORD
BLOG_JWT_SECRET=$BLOG_JWT_SECRET
BLOG_SEED_DEMO=true
PUBLIC_HOST=new.roamcattery.com
BLOG_SITE_URL=https://new.roamcattery.com
EOF
  umask 022
  log "initialized $DEPLOY_DIR/.env (secrets are not printed)"
fi
chmod 600 "$DEPLOY_DIR/.env"
set -a
. "$DEPLOY_DIR/.env"
set +a

: "${DB_NAME:?DB_NAME missing in .env}"
: "${DB_USERNAME:?DB_USERNAME missing in .env}"
: "${DB_PASSWORD:?DB_PASSWORD missing in .env}"
: "${BLOG_ADMIN_PASSWORD:?BLOG_ADMIN_PASSWORD missing in .env}"
: "${BLOG_JWT_SECRET:?BLOG_JWT_SECRET missing in .env}"
PUBLIC_HOST="${PUBLIC_HOST:-new.roamcattery.com}"
BLOG_SITE_URL="${BLOG_SITE_URL:-https://${PUBLIC_HOST}}"
export BLOG_SITE_URL

ROOT_PW="$(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$DB_CONTAINER" | sed -n 's/^MYSQL_ROOT_PASSWORD=//p' | head -n1)"
[ -n "$ROOT_PW" ] || fail "cannot read MySQL root credentials from $DB_CONTAINER"

log "ensuring database ${DB_NAME} and user ${DB_USERNAME} in ${DB_CONTAINER}"
docker exec -i -e MYSQL_PWD="$ROOT_PW" "$DB_CONTAINER" mysql -uroot --default-character-set=utf8mb4 <<SQL
CREATE DATABASE IF NOT EXISTS \`${DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS '${DB_USERNAME}'@'%' IDENTIFIED BY '${DB_PASSWORD}';
ALTER USER '${DB_USERNAME}'@'%' IDENTIFIED BY '${DB_PASSWORD}';
GRANT ALL PRIVILEGES ON \`${DB_NAME}\`.* TO '${DB_USERNAME}'@'%';
FLUSH PRIVILEGES;
SQL

DB_NETWORK="$(docker inspect -f '{{range $k, $v := .NetworkSettings.Networks}}{{println $k}}{{end}}' "$DB_CONTAINER" | head -n1 | tr -d '\r')"
[ -n "$DB_NETWORK" ] || DB_NETWORK=blog_default
export DB_NETWORK
log "using docker network ${DB_NETWORK}"

EXTRACT_DIR="$WORK_DIR/extract"
rm -rf "$EXTRACT_DIR"
mkdir -p "$EXTRACT_DIR"
log "decompressing $ARCHIVE"
gzip -dc "$ARCHIVE" > "$EXTRACT_DIR/jib-image.tar"
[ -s "$EXTRACT_DIR/jib-image.tar" ] || fail "decompressed image tar is empty"

log "loading Docker image from $ARCHIVE"
docker load -i "$EXTRACT_DIR/jib-image.tar"
rm -rf "$EXTRACT_DIR" "$ARCHIVE"
docker tag roamcattery-blog:ci roamcattery-blog:latest
BUILD_TAG="$(printf '%s' "${BUILD_TAG:-$(date +%Y%m%d%H%M%S)}" | tr -cd 'A-Za-z0-9_.-')"
[ -n "$BUILD_TAG" ] || BUILD_TAG="$(date +%Y%m%d%H%M%S)"
docker tag roamcattery-blog:ci "roamcattery-blog:b${BUILD_TAG}"
log "image tagged roamcattery-blog:b${BUILD_TAG}"

cat > "$DEPLOY_DIR/docker-compose.yml" <<'YAML'
name: roamcattery-blog
services:
  app:
    image: ${APP_IMAGE:-roamcattery-blog:latest}
    container_name: roamcattery-blog
    restart: unless-stopped
    pull_policy: never
    ports:
      - "127.0.0.1:${APP_PORT:-8091}:8080"
    environment:
      TZ: Asia/Shanghai
      SPRING_DATASOURCE_URL: "jdbc:mysql://${DB_HOST:-blog-mysql}:${DB_PORT:-3306}/${DB_NAME}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"
      DB_USERNAME: ${DB_USERNAME}
      DB_PASSWORD: ${DB_PASSWORD}
      BLOG_ADMIN_PASSWORD: ${BLOG_ADMIN_PASSWORD}
      BLOG_JWT_SECRET: ${BLOG_JWT_SECRET}
      BLOG_UPLOAD_DIR: /app/data/uploads
      BLOG_SITE_URL: ${BLOG_SITE_URL:-https://new.roamcattery.com}
      BLOG_SEED_DEMO: ${BLOG_SEED_DEMO:-true}
    volumes:
      - ./data/uploads:/app/data/uploads
    networks:
      - blog_net
    logging:
      driver: json-file
      options:
        max-size: "10m"
        max-file: "3"
    healthcheck:
      test: ["CMD-SHELL", "bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080'"]
      interval: 10s
      timeout: 5s
      retries: 6
      start_period: 60s
networks:
  blog_net:
    external: true
    name: ${DB_NETWORK:-blog_default}
YAML

cd "$DEPLOY_DIR"
docker compose config -q
docker compose up -d --force-recreate --remove-orphans

APP_PORT="${APP_PORT:-8091}"
ready=0
code=000
state=unknown
for i in $(seq 1 45); do
  code="$(curl -s -o /dev/null -m 3 -w '%{http_code}' "http://127.0.0.1:${APP_PORT}/" || true)"
  state="$(docker inspect -f '{{.State.Status}}' "$CONTAINER" 2>/dev/null || true)"
  if [ "$code" = "200" ] && [ "$state" = "running" ]; then
    ready=1
    break
  fi
  sleep 2
done

if [ "$ready" != "1" ]; then
  log "health check failed (last http=${code} state=${state})"
  docker logs --tail 80 "$CONTAINER" 2>&1 || true
  fail "roamcattery-blog did not become ready"
fi

RUNNING_IMAGE="$(docker inspect -f '{{.Image}}' "$CONTAINER" 2>/dev/null || true)"
LATEST_IMAGE="$(docker image inspect -f '{{.Id}}' roamcattery-blog:latest)"
[ "$RUNNING_IMAGE" = "$LATEST_IMAGE" ] || fail "container is not running the newly loaded image"
log "deployment succeeded: http://127.0.0.1:${APP_PORT}/ -> HTTP 200 (image ${LATEST_IMAGE:7:12})"

if command -v nginx >/dev/null 2>&1 && [ -d /etc/nginx/conf.d ]; then
  NGINX_CONF=/etc/nginx/conf.d/roamcattery-blog.conf
  cat > "$NGINX_CONF" <<NGINX
upstream roamcattery_blog_server {
    server 127.0.0.1:${APP_PORT};
}
server {
    listen 80;
    server_name ${PUBLIC_HOST};
    client_max_body_size 200m;
    location / {
        proxy_pass http://roamcattery_blog_server;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_read_timeout 300s;
    }
}
NGINX
  if ! nginx -t >/dev/null 2>&1; then
    rm -f "$NGINX_CONF"
    fail "nginx configuration test failed; removed $NGINX_CONF"
  fi
  nginx -s reload
  proxy_code=000
  for i in $(seq 1 10); do
    proxy_code="$(curl -s -o /dev/null -m 5 -w '%{http_code}' -H "Host: ${PUBLIC_HOST}" http://127.0.0.1/ || true)"
    [ "$proxy_code" = "200" ] && break
    sleep 2
  done
  [ "$proxy_code" = "200" ] || fail "nginx public entry check failed: HTTP ${proxy_code}"
  log "public entry ready: http://${PUBLIC_HOST}/ -> nginx -> 127.0.0.1:${APP_PORT} (HTTP 200)"
else
  log "nginx not found on host; skipped public reverse proxy"
fi

docker ps --filter "name=^/${CONTAINER}$" --format 'table {{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}'
echo "[deploy] admin credentials are stored only in $DEPLOY_DIR/.env"
