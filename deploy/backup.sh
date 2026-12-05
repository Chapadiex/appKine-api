#!/usr/bin/env bash
# Respaldo del despliegue de deploy/compose.yaml: base + adjuntos, con ops/backup.sh.
#
#   deploy/backup.sh                         # deja el respaldo en /srv/backups/akine
#   AKINE_BACKUP_DIR=/otro/lugar deploy/backup.sh
#
# Lee las credenciales de deploy/.env y conecta el cliente de pg_dump a la red interna del compose
# (akine-prod): la base no necesita publicar ningun puerto. Programarlo con cron, por ejemplo todos
# los dias a las 03:30:
#
#   30 3 * * * /srv/akine/appKine-api/deploy/backup.sh >> /var/log/akine-backup.log 2>&1
#
# Retencion, verificacion y restore: docs/operaciones/backup-y-restore.md. Copiar los respaldos
# FUERA del servidor: un respaldo en el mismo disco no sobrevive al disco.
set -euo pipefail

aqui="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ ! -f "$aqui/.env" ]]; then
	echo "falta $aqui/.env" >&2
	exit 1
fi
set -a
# shellcheck disable=SC1091
source "$aqui/.env"
set +a

export AKINE_BACKUP_DIR="${AKINE_BACKUP_DIR:-/srv/backups/akine}"
export AKINE_DB_HOST=postgres
export AKINE_DB_PORT=5432
export AKINE_DB_NAME="${AKINE_DB_NAME:-akine}"
export AKINE_DB_USER="${AKINE_DB_USER:-akine}"
export AKINE_DB_PASSWORD
export AKINE_DB_CLIENT=docker
export AKINE_DB_DOCKER_NETWORK=akine-prod
export AKINE_ADJUNTOS_VOLUME=akine-prod-var

mkdir -p "$AKINE_BACKUP_DIR"
exec "$aqui/../ops/backup.sh"
