# Runbook — Subdominios por centro con Cloudflare Tunnel (wildcard)

Diseño: `docs/diseno/multitenant-subdominios.md`. Este runbook es para operar; **no se ejecuta nada
contra Cloudflare desde el repo**.

## 1. Qué hay que tener

| Variable | Dónde | Ejemplo |
|---|---|---|
| `AKINE_TENANCY_ENABLED` | backend (`deploy/compose.yaml` la pasa) | `true` |
| `AKINE_BASE_DOMAIN` | backend; por defecto `AKINE_DOMINIO` | `akine.app` |
| `AKINE_TENANCY_RESERVED_SLUGS` | backend, opcional | `intranet,beta` |
| `AKINE_TENANCY_LEGACY_HOSTS` | backend, opcional | `akine.codyssey.site`: host histórico que sigue funcionando como un solo host (sin restricción de host) |
| `AKINE_TRUSTED_PROXIES` | backend | subred de Docker donde corren cloudflared/Caddy/nginx (`172.30.0.0/24`) |
| `AKINE_PUBLIC_BASE_URL` / `AKINE_PUBLIC_WEB_URL` | backend | `https://akine.app` (raíz: los enlaces de un centro le insertan `{slug}.`) |
| `AKINE_IDENTITY_LINKS_BASE_URL` | backend, opcional | por defecto `AKINE_PUBLIC_BASE_URL` |
| `TUNNEL_ID`, tipo de tunnel | Cloudflare | `a1b2c3d4-...` |

`deploy/.env.example` y `deploy/.env.api.example` no se pudieron editar en esta rama (lectura
bloqueada por permisos del agente): agregar a mano las tres primeras variables con el valor de
arriba y el comentario "subdominios por centro".

**Despliegue actual (beeserver, 09/12/2026):** base `codyssey.site`, wildcard `*.codyssey.site` ya
activo (tunnel locally-managed, ingress `*.codyssey.site` → nginx). La app histórica vive en
`akine.codyssey.site`: con el flag prendido declarar `AKINE_BASE_DOMAIN=codyssey.site` y
`AKINE_TENANCY_LEGACY_HOSTS=akine.codyssey.site` para que siga igual; `akine` y `test` son reservados.
`demo` **no** está reservado porque ya hay un centro con ese slug.

**Antes de prender:** revisar `organization_slug_historial` (V91 cambió los slugs que no servían como
subdominio) y avisar a esos centros su dirección nueva.

## 2. Tipo de tunnel

- Hay un `config.yml` con `ingress:` → **locally-managed**.
- `cloudflared` corre con `--token` → **remote-managed** (se configura en Zero Trust → Networks →
  Tunnels → Public Hostnames).

## 3. DNS (una sola vez)

CNAME `*` → `<TUNNEL_ID>.cfargotunnel.com`, proxy activado (nube naranja). O:
`cloudflared tunnel route dns <TUNNEL> "*.akine.app"`. El wildcard **no** cubre la raíz: `akine.app`
necesita su propio registro (ya existe). Los registros específicos (`api`, `www`) ganan sobre el
wildcard; no borrarlos (y todos están en la lista de reservados, así que nunca son un centro).

## 4. Ingress

Locally-managed:

```yaml
tunnel: <TUNNEL_ID>
credentials-file: /etc/cloudflared/<TUNNEL_ID>.json
ingress:
  - hostname: akine.app
    service: http://akine-web:8080
  - hostname: "*.akine.app"
    service: http://akine-web:8080
  - service: http_status:404        # catch-all obligatorio, al final
```

`cloudflared tunnel ingress validate` y `cloudflared tunnel ingress rule https://prueba.akine.app`
(tiene que matchear el wildcard). Remote-managed: Public Hostname `*` / `akine.app` →
`http://akine-web:8080`, y verificar a mano que exista el CNAME del §3.

**No setear `httpHostHeader`** en la regla wildcard: el backend saca el centro del `Host`.

## 5. Convivencia con `deploy/compose.yaml` y Caddy

- Con tunnel, TLS lo pone Cloudflare: `cloudflared` (en la red `akine`) apunta directo a
  `akine-web:8080`. Caddy deja de ser la puerta pública (se puede dejar sin publicar puertos).
- Si se mantiene Caddy en el medio, su sitio tiene que aceptar `*.{$AKINE_DOMINIO}` y la raíz, y un
  certificado wildcard de Let's Encrypt exige desafío DNS-01 (plugin de Cloudflare para Caddy). Por
  eso la recomendación es tunnel → nginx sin Caddy.
- El nginx del frontend ya reenvía `Host $host` y `X-Forwarded-Host $host`: no tocarlo. Frontend y
  API **tienen que ser mismo origen** (la SPA llama a `/api` de su propio subdominio): si la API
  viviera en otro host, el backend no vería el subdominio del centro.
- `AKINE_TRUSTED_PROXIES` tiene que incluir la subred de cloudflared y nginx; solo desde ahí se cree
  `X-Forwarded-For` y `X-Forwarded-Host`.
- SSL universal: cubre `akine.app` y `*.akine.app` (un nivel). Nunca `acme.app.akine.app`.

## 6. Desarrollo local

`AKINE_TENANCY_ENABLED=true`, `AKINE_BASE_DOMAIN=localhost`, `AKINE_PUBLIC_BASE_URL=http://localhost:4200`.
Entrar por `http://acme.localhost:4200` (los navegadores resuelven `*.localhost` a 127.0.0.1). El
proxy de desarrollo del frontend tiene que conservar el `Host` (`changeOrigin: false`) o mandar
`X-Forwarded-Host` desde `127.0.0.1` declarado en `AKINE_TRUSTED_PROXIES`. Con `localhost` como base,
CORS acepta `http`.

## 7. Verificación

- [ ] `dig +short cualquiercosa.akine.app` devuelve IPs de Cloudflare.
- [ ] `curl -s https://akine.app/api/v1/public/host-context` → `{"tipo":"RAIZ",...}`.
- [ ] `curl -s https://<slug-existente>.akine.app/api/v1/public/host-context` → `TENANT` con el nombre
      del centro, certificado válido.
- [ ] `curl -si https://no-existe-xyz.akine.app/api/v1/public/host-context` → **404 de la app**
      (`application/problem+json`), no error de Cloudflare.
- [ ] Healthcheck `GET /actuator/health/liveness` sigue respondiendo desde dentro del contenedor.
- [ ] Aprobar un pedido de la landing y entrar enseguida a `https://{slug}.akine.app` sin tocar DNS.
- [ ] Login en el subdominio del centro A con una cuenta del centro B → 403 `wrong-tenant-host`.
- [ ] Un token del centro B contra el subdominio del A → 404.
- [ ] Login de un miembro de un centro en `https://akine.app` → 403 `wrong-tenant-host` con `centros`.
- [ ] Alta con slug reservado (`www`), inválido (`A_B`) o duplicado → 400 / 400 / 409.
- [ ] Los correos de invitación y activación llegan con `https://{slug}.akine.app/...`.

## 8. Volver atrás

`AKINE_TENANCY_ENABLED=false` y reiniciar el backend: vuelve a un solo host. Los slugs migrados por
V91 no se revierten solos; si hiciera falta, el `UPDATE` está en el encabezado de la migración.
