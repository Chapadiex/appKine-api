# AKINE en un servidor

Todo el sistema en un host con Docker Compose: PostgreSQL, backend, frontend y Caddy con HTTPS
automático. Opcionalmente, Whisper para el dictado por voz.

```
internet ──443/80──> caddy ──> akine-web (nginx: app + proxy /api) ──> akine-api ──> postgres
                                                                       └──> whisper (perfil ia)
```

Sólo Caddy publica puertos. La base, el backend y el actuator quedan dentro de la red de Docker.

El `compose.yaml` de la raíz del repo es de **desarrollo** (credenciales fijas, Mailpit): no se usa
en un servidor.

## Requisitos

- Linux con Docker Engine 24+ y el plugin `docker compose`.
- 4 GB de RAM como mínimo (8 GB con el perfil `ia`) y 2 CPU.
- Un dominio con un registro A (o AAAA) que apunte al servidor.
- Puertos 80 y 443 abiertos. El 80 hace falta para que Let's Encrypt emita el certificado.
- Un relay SMTP de verdad (Brevo, SES, Mailgun, el del proveedor de correo). Sin correo no se
  activan cuentas ni se recuperan contraseñas.

## Primera instalación

1. **Clonar los dos repos, uno al lado del otro:**

   ```bash
   sudo mkdir -p /srv/akine && cd /srv/akine
   git clone https://github.com/Chapadiex/appKine-api.git
   git clone https://github.com/Chapadiex/appKine-web.git
   cd appKine-api/deploy
   ```

2. **Completar la configuración:**

   ```bash
   cp .env.example .env
   cp .env.api.example .env.api
   chmod 600 .env .env.api
   ```

   - `.env`: dominio, correo para Let's Encrypt y contraseñas de la base. Lo lee Compose.
   - `.env.api`: secreto del JWT, SMTP y el primer administrador. Lo lee el backend.

   Contraseñas y secretos con `openssl rand -base64 32` (`48` para `AKINE_JWT_SECRET`).

3. **Construir y levantar:**

   ```bash
   docker compose build
   docker compose up -d
   docker compose logs -f akine-api
   ```

   El primer arranque aplica todas las migraciones contra la base vacía. Puede tardar entre 3 y 8
   minutos; el healthcheck espera hasta 10. Termina cuando el log dice `Started AkineApiApplication`.

4. **Primer administrador de plataforma.** Con `AKINE_BOOTSTRAP_ADMIN_EMAIL` cargado en
   `.env.api`, al arrancar llega a esa casilla un enlace para fijar la contraseña (vence a los 7
   días). Entrar en `https://<dominio>`, ir a la consola de plataforma y dar de alta el primer
   centro. Después, borrar la línea de `.env.api` y reiniciar el backend:

   ```bash
   docker compose up -d akine-api
   ```

5. **Comprobar** con el smoke post-deploy (`docs/operaciones/smoke-post-deploy.md`). Corre dentro
   de la red de Docker porque el actuator del backend no se publica:

   ```bash
   docker run --rm --network akine-prod -v "$PWD/../ops:/ops:ro" \
     -e AKINE_SMOKE_API_URL=http://akine-api:8080 -e AKINE_SMOKE_WEB_URL=http://akine-web:8080 \
     -e AKINE_SMOKE_EMAIL=<cuenta de humo> -e AKINE_SMOKE_PASSWORD=<su contraseña> \
     node:24-alpine node /ops/smoke.mjs
   ```

   Y desde afuera, que el certificado y el proxy respondan: `curl -I https://<dominio>/healthz`.

6. **Programar el respaldo diario** (ver más abajo).

## Respaldos

```bash
./backup.sh
```

Deja en `/srv/backups/akine` (o en `AKINE_BACKUP_DIR`) un `pg_dump` consistente, los adjuntos, un
manifiesto y las sumas SHA-256, con retención de 14 días. Con cron:

```
30 3 * * * /srv/akine/appKine-api/deploy/backup.sh >> /var/log/akine-backup.log 2>&1
```

**Copiá los respaldos fuera del servidor** (rclone, `rsync` a otra máquina, un bucket). Restaurar y
verificar: `docs/operaciones/backup-y-restore.md`.

## Actualizar

```bash
cd /srv/akine/appKine-api && git pull
cd ../appKine-web && git pull
cd ../appKine-api/deploy
./backup.sh                                   # antes de migrar, siempre
AKINE_TAG=$(git rev-parse --short HEAD) docker compose build
AKINE_TAG=$(git rev-parse --short HEAD) docker compose up -d
```

Conviene dejar el `AKINE_TAG` nuevo también en `.env`, para que el próximo `up -d` no vuelva al
anterior. Las imágenes viejas quedan en el host con su tag: **volver atrás** es poner el tag
anterior en `.env` y `docker compose up -d`. Si la versión nueva migró la base, la imagen vieja
puede no arrancar contra el esquema nuevo: `docs/operaciones/rollback.md` dice cuándo alcanza con la
imagen y cuándo hay que restaurar.

## IA (opcional)

Las funciones de IA usan Claude con la clave de cada centro (o la que le carga la plataforma): el
despliegue no tiene una propia. Sólo el dictado necesita un servicio local, Whisper:

```bash
docker compose --profile ia up -d
docker compose exec whisper curl -X POST http://localhost:8000/v1/models/deepdml/faster-whisper-large-v3-turbo-ct2
```

El asistente, la evolución del caso y sus sugerencias no tienen interruptor de servidor. Para el
dictado (`AKINE_DICTADO_ENABLED`) y la biblioteca (`AKINE_BIBLIOTECA_ENABLED`), prenderlos en
`.env.api` y reiniciar el backend. Cada centro activa las funciones en Organización → Inteligencia
artificial y acepta el consentimiento.

## Comandos útiles

| Para | Comando |
|---|---|
| Ver estado | `docker compose ps` |
| Logs del backend | `docker compose logs -f --tail 200 akine-api` |
| Consola SQL | `docker compose exec postgres psql -U akine -d akine` |
| Reiniciar el backend | `docker compose restart akine-api` |
| Bajar todo (conserva datos) | `docker compose down` |

**Nunca** `docker compose down -v`: borra los volúmenes, o sea la base y los adjuntos.

Incidentes típicos (base caída, correo que no sale, disco lleno): `docs/operaciones/runbooks.md`.
