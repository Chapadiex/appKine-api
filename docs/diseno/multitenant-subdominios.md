# AKINE — Multi-tenancy por subdominio

- **Estado:** diseño aprobado por el usuario en lo sustancial (decisiones de §1); implementado en la
  rama `feat/multitenant-subdominios`, sin push.
- **Fecha:** 09/12/2026
- **Base:** `main` en contrato **0.233.0**, última migración **V90**.
- **Fuente:** `multi-tenant-subdominios.md` (documento de contexto externo, Cloudflare Tunnel +
  wildcard) adaptado al stack y a las reglas de AKINE.
- **Trazabilidad:** no hay RF que pida subdominios. Se apoya en RF-M01-001 (crear organización),
  RF-M01-005 (seleccionar contexto organizacional), RN-M01-001 y RN-M01-003 (el backend resuelve y
  valida el tenant), y en las decisiones del usuario de §1, que valen como decisión documentada
  (§44 de los requerimientos).

## 1. Decisiones del usuario (no se rediscuten)

1. **Una sesión por subdominio.** Quien entra por `{slug}.BASE_DOMAIN` pertenece solo a ese tenant.
   La cookie de refresh sigue *host-only* (sin `Domain`).
2. **Dominio raíz** = landing + pedido de alta + consola de plataforma (`PLATFORM_ADMIN`).
   **Subdominio de tenant** = login y aplicación acotados a ese centro.
3. **Alta automática:** el visitante pide el centro desde la landing **proponiendo un slug** (con
   chequeo de disponibilidad en vivo); la plataforma lo ve, puede corregirlo al aprobar, y aprobar
   provisiona el tenant. El subdominio funciona sin tocar DNS ni infraestructura.
4. **Todo detrás de `akine.tenancy.enabled`** (`AKINE_TENANCY_ENABLED`, default `false`) con
   `akine.tenancy.base-domain` (`AKINE_BASE_DOMAIN`). Apagado, el sistema se comporta como hoy:
   `main` sigue desplegable con Caddy en un solo host.

## 2. Qué existía

- `organization.slug` `varchar(64) COLLATE akine_ci NOT NULL`, `uk_organization_slug`, JPA
  `updatable=false`. `Slugs.normalizar/derivar` sin reservados y hasta 64.
- El tenant del request sale del JWT (`organizationId`/`consultorioId`) y se revalida en la base en
  cada request (`TenantContextFilter`). Nada lee `Host`.
- CORS y `OriginCsrfFilter` con lista exacta. `RefreshCookies` sin `Domain`.
- Enlaces absolutos: `akine.identity.links.base-url` (**no estaba cableado** a ninguna variable: en
  producción los correos de activación, recuperación e invitación apuntaban al default
  `http://localhost:4200`), `akine.notification.email.base-url` y `akine.telegram.url-app` ←
  `AKINE_PUBLIC_BASE_URL`, retorno de Mercado Pago ← `AKINE_PUBLIC_WEB_URL`.
- Topología de despliegue: Caddy → nginx del frontend (SPA + proxy `/api`, reenvía `Host $host` y
  `X-Forwarded-Host $host`) → backend. **Frontend y API son mismo origen**: esa es la condición que
  hace que el backend vea el subdominio del tenant en `Host`.

## 3. Diseño

### 3.1 Reglas del slug (siempre activas, con o sin flag)

- Formato `^[a-z0-9]([a-z0-9-]{1,28}[a-z0-9])$` (3 a 30, minúsculas, dígitos y guiones, sin guion
  al borde).
- Reservados: los del documento (`www, api, app, admin, auth, login, static, assets, cdn, mail,
  smtp, ftp, status, docs, blog, support, help, dev, staging, test, demo`) más los que el
  repositorio o el despliegue ya usan o pueden usar (`plataforma, platform, consola, akine, web,
  public, publico, landing, soporte, ayuda, registro, health, actuator, swagger, metrics, grafana,
  prometheus, tunnel, ns1, ns2, imap, pop, webmail, autodiscover, localhost`). Extensible con
  `akine.tenancy.reserved-slugs` (`AKINE_TENANCY_RESERVED_SLUGS`, separados por coma).
- **Dónde viven:** `platform.spi.tenant.ReglasDeSlug`. Las usan dos módulos —`organization` al
  crear, `platform` al leer el `Host`— y `platform` no puede importar `organization`; `Slugs`
  (organization) delega en ellas (`esValido`, `esReservado`, `derivar`).
- **Derivar** del nombre: normalizar (sin acentos, minúsculas, `[^a-z0-9]+` → `-`), recortar a 30,
  y si el candidato no es válido, es reservado o está ocupado, probar `-2`, `-3`… recortando la base
  para que el total no pase de 30. Nombre vacío → `centro`.
- **Slug explícito** (registro, alta administrativa, alta de centro, pedido de la landing): se
  normaliza como hoy (minúsculas, sin acentos) y se valida. Inválido → **400
  `organization-slug-invalid`** con `motivo: INVALIDO|RESERVADO`. Ocupado → **409
  `organization-slug-taken`** (ya existía). El índice único sigue siendo quien cierra la carrera.
- **Por qué no van detrás del flag:** son una invariante de datos. Si se validaran solo con el flag
  prendido, al prenderlo habría tenants creados en el ínterin a los que no se puede llegar por
  subdominio. Con el flag apagado el único efecto visible es que un slug explícito de más de 30, de
  menos de 3 o reservado se rechaza con 400, y que el derivado se recorta a 30. Se registra como
  desvío consciente de "exactamente como hoy".
- **Sin CHECK en la base:** ~50 fixtures de IT insertan organizaciones por SQL con slugs de más de 30
  (`"org-" + UUID`). La regla la hace cumplir la aplicación; la migración normaliza lo existente.

### 3.2 Migración V91 (datos)

`organization.slug` es no actualizable por JPA, no por SQL. La migración:

1. Crea `organization_slug_historial (id, organization_id, slug_anterior, slug_nuevo, motivo,
   registrado_en)` — propiedad de `organization`, con `organization_id` y FK.
2. Recorre en PL/pgSQL las organizaciones cuyo slug no cumple el formato (comparado con `COLLATE "C"`:
   la regex no admite la colación no determinista `akine_ci`) o es reservado, en orden de `id`, y les
   asigna el primer candidato libre con la misma regla que `derivar` (base recortada a 30, sufijo
   `-2`…). Cada cambio deja su fila en el historial.
3. Es idempotente (una segunda corrida no encuentra nada) y **reversible**: el historial tiene el
   slug anterior; volver atrás es un `UPDATE organization o SET slug = h.slug_anterior FROM
   organization_slug_historial h WHERE ...` (el slug viejo no lo reusa nadie: el nuevo dejó libre
   el suyo y los demás cumplen el formato). Está escrito en la propia migración como comentario.
4. Los reservados configurables por entorno no los puede conocer la migración: un slug existente
   que quede reservado por configuración sigue funcionando como dato pero el host no lo resuelve.
   El runbook pide revisar la lista antes de agregar reservados.

### 3.3 Pedido de alta con slug propuesto

- `solicitud_de_prueba.slug_propuesto varchar(64) COLLATE akine_ci NULL` (V92). Global como la
  tabla (ADR-0023: el pedido no tiene organización hasta aprobarse).
- `POST /api/v1/public/solicitudes-de-prueba` acepta `slug` opcional. Se normaliza y se valida el
  formato y los reservados (400 si no cumple). **No** se exige que esté libre: la disponibilidad es
  consultiva y la resuelve la plataforma al aprobar. La idempotencia por clave no cambia.
- `GET /api/v1/public/slugs/{slug}/disponibilidad` → `{slug, disponible, motivo}` con
  `motivo ∈ LIBRE|OCUPADO|RESERVADO|INVALIDO` y `slug` ya normalizado. Público, con rate limit
  (cupo general, clave por patrón de ruta y no por slug). No filtra nada del tenant: "ocupado" es
  lo que cualquiera averigua tipeando el subdominio.
- La respuesta de la bandeja (`SolicitudDePruebaResponse`) trae `slug` (el propuesto; columna `slug_propuesto`, V92).
- **Aprobar** = `POST /api/v1/platform/organizations` (`AltaDeCentroController`) con `solicitudId`. Se agrega `slug`
  opcional: el corregido por la plataforma. Slug efectivo = `slug` del pedido de alta → si no,
  `slug` propuesto en la solicitud → si no, derivado del nombre. Explícito ocupado → 409; carrera
  contra el índice único → la misma `OrganizationSlugTakenException` que ya traduce
  `provisionTenant`, la transacción entera vuelve atrás (no queda la solicitud aprobada a medias).
- Al confirmar el alta se invalida la entrada del slug en el caché de hosts (incluida una negativa
  cacheada por alguien que probó el subdominio antes de que existiera).

### 3.4 Resolución host → tenant (`platform`)

Piezas:

| Pieza | Paquete | Qué hace |
|---|---|---|
| `TenancyProperties` | `platform.infrastructure.tenant` | `enabled`, `base-domain`, `reserved-slugs`, `cache-ttl` (60 s). Flag prendido sin dominio base → no arranca |
| `ClasificadorDeHost` | `platform.infrastructure.tenant` | `extractSlug` del documento (minúsculas, sin puerto, sufijo `.BASE_DOMAIN`, un solo nivel) y clasificación `RAIZ`/`TENANT`/`DESCONOCIDO`. Reservado → `DESCONOCIDO` |
| `DirectorioDeTenants` | `platform.spi.tenant` (puerto) | `porSlug`, `porId`. Lo implementa `organization.infrastructure` (solo organizaciones vigentes). Puerto invertido como `MembershipDirectory`: `platform` no compila contra `organization` |
| `ResolutorDeHost` | `platform.infrastructure.tenant` | Caché `slug → tenant` en memoria, TTL 60 s, con entradas negativas, invalidable (`InvalidacionDeTenants`) |
| `HostDelPedidoFilter` | `platform.infrastructure.tenant` | Primer filtro de la cadena (antes del rate limit). Lee el host, publica `HostDelPedido` como atributo del request. Slug inexistente o host desconocido → 404 |
| `HostDelPedidoActual` | `platform.spi.tenant` | Lectura del host del request para los controllers (capa `api`) de cualquier módulo |

- **Origen del host:** `Host`. `X-Forwarded-Host` **solo** si el peer del socket está en
  `AKINE_TRUSTED_PROXIES` (misma regla que `X-Forwarded-For`, `ResolutorDeIpDeCliente`). El slug
  nunca sale de otro header, query ni body.
- **Con el flag apagado** el filtro publica `HostDelPedido.sinSubdominios()` y no mira nada: todo
  sigue como hoy.
- **Hosts legados** (`akine.tenancy.legacy-hosts`, `AKINE_TENANCY_LEGACY_HOSTS`): el host histórico
  del despliegue (`akine.codyssey.site` con base `codyssey.site`) sigue como un solo host, sin
  restricción, mientras conviven los subdominios. `demo` sale de la lista de reservados del
  documento: ya hay un centro con ese slug y reservarlo lo renombraría.
- **Host desconocido con el flag prendido** (`localhost`, IP, `api.BASE_DOMAIN`, dos niveles): 404
  salvo `/actuator/**`, para que los probes del orquestador sigan respondiendo.
- **Caché:** por instancia (el despliegue es de una). TTL acota lo viejo; el alta invalida.
  Negativas también, para que un barrido de subdominios al azar no sea un barrido de la base.
- `GET /api/v1/public/host-context` → `{subdominiosHabilitados, dominioBase, tipo: RAIZ|TENANT,
  slug, nombreCentro}`. 404 en un subdominio inexistente (lo responde el filtro). Con el flag
  apagado: `subdominiosHabilitados=false`, `tipo=RAIZ`.

### 3.5 Autenticación acotada al host (flag prendido)

La regla se aplica en dos lugares, y ninguno confía en el otro:

1. **`TenantContextFilter`** (todas las rutas autenticadas salvo `/actuator`, también las
   exceptuadas de contexto como `/auth/context` y `/me/contexts`):
   - Host `RAIZ`: solo `PLATFORM_ADMIN`. Cualquier otra cuenta → **403 `wrong-tenant-host`** ("entrá
     por el subdominio de tu centro").
   - Host `TENANT` (org X): un token cuya organización no es X → **404 `not-found`**, igual que
     cualquier cross-tenant. Un token `pre_context` pasa (tiene que poder elegir sede).
2. **`SessionService`** (recibe el `HostDelPedido` del controller como parámetro; `application` no
   conoce HTTP):
   - **Login** en `TENANT` (org X): la cuenta autenticada tiene que tener membership vigente en X;
     si no → **403 `wrong-tenant-host`** con `centros: [{slug, nombre}]` (los suyos). En `RAIZ`:
     solo `PLATFORM_ADMIN`; el resto → el mismo 403 con sus centros, para que el frontend lo lleve
     al subdominio correcto. Credenciales inválidas siguen siendo el 401 uniforme de siempre: la
     lista se arma recién después de verificar la contraseña, y es información de la propia cuenta.
   - **Refresh** en `TENANT`: cuenta sin membership vigente en X → 401 `invalid-refresh`; contexto
     recordado de otra organización → se degrada a `pre_context` (camino existente). En `RAIZ`:
     cuenta que no es `PLATFORM_ADMIN` → 401 `invalid-refresh`.
   - **`POST /auth/context`** en `TENANT`: organización ≠ X → 404 (`ContextNotAvailableException`,
     auditado como `CONTEXTO_RECHAZADO`).
   - **`GET /me/contexts`** en `TENANT`: solo los contextos de X.
- El portal de pacientes usa el mismo login, contexto y filtro (rol `PACIENTE`): queda cubierto
  sin código propio.
- La cookie de refresh no cambia: host-only, `Path=/api/v1/auth`. Cada subdominio tiene la suya.

### 3.6 CORS y `OriginCsrfFilter`

Además de la lista exacta: `https://{slug}.BASE_DOMAIN` (y la raíz `https://BASE_DOMAIN`) cuando el
flag está prendido, validado por la misma función que el host (un nivel, formato de slug, no
reservado). Nunca `*`. Para desarrollo con `BASE_DOMAIN=localhost` se admite `http` y cualquier
puerto de la lista configurada. `OriginCsrfFilter` usa exactamente el mismo predicado.

### 3.7 Enlaces por tenant

`platform.spi.tenant.EnlacesPublicos.base(baseUrlConfigurada, organizationId)`: con el flag prendido
y una organización conocida, inserta `{slug}.` delante del host de la base configurada (conserva
esquema y puerto: `http://localhost:4200` → `http://acme.localhost:4200`). Sin organización, o con
el flag apagado, devuelve la base tal cual.

| Enlace | Organización |
|---|---|
| Activación del onboarding | la creada |
| Invitación de colaborador / dueño / paciente | la de la invitación |
| Recuperación de contraseña y reenvío de activación | la del host desde donde se pidió (raíz → raíz) |
| Telegram | la del bot |
| Retorno de Mercado Pago (suscripción y débito) | la que paga; compra directa → raíz |

`akine.identity.links.base-url` pasa a leer `AKINE_IDENTITY_LINKS_BASE_URL` con fallback a
`AKINE_PUBLIC_BASE_URL`.

### 3.8 Infraestructura

Runbook en `docs/operaciones/subdominios-cloudflare.md`: CNAME `*`, ingress wildcard con catch-all
404, tipo de tunnel, Universal SSL de un nivel, no `httpHostHeader`, convivencia con Caddy/compose,
proxies de confianza, desarrollo con `*.localhost` y la lista de verificación del documento
adaptada a AKINE.

## 4. Design challenge (CLAUDE.md §3)

1. **Ownership.** Tabla nueva `organization_slug_historial`: `organization`. Columna nueva
   `solicitud_de_prueba.slug_propuesto`: `organization` (ya era su tabla). Nadie más las toca.
   `platform` no lee tablas de nadie: consulta `DirectorioDeTenants`, que implementa `organization`.
2. **Ciclos.** Las flechas nuevas son `organization → platform.spi` (implementa
   `DirectorioDeTenants`, usa `ReglasDeSlug` e `InvalidacionDeTenants`), `identity → platform.spi`
   (`HostDelPedido`, `EnlacesPublicos`, `DirectorioDeTenants`), `assistant → platform.spi`. Todas
   hacia el módulo base, que ya era el sentido existente. `platform` no gana ninguna flecha hacia un
   módulo funcional. `ModuleArchitectureTest` corre en el cierre.
3. **Tenant.** `organization_slug_historial` lleva `organization_id` (no tiene uniques). La columna
   de `solicitud_de_prueba` es de una tabla global por ADR-0023. El único unique involucrado es
   `uk_organization_slug`, global a propósito: el slug identifica al tenant entre tenants.
4. **Reglas maestras.** No toca HC/Caso/Sesión, Turno/Sesión ni Obligación/Cobro/Caja. La 11
   (multi-tenancy) se refuerza: el host suma una barrera, no reemplaza la revalidación de
   membership de cada request (T-7 intacto). La 12: el backend decide, el frontend solo consulta
   `host-context`.
5. **Baja lógica.** No hay borrados. El cambio de slug de la migración deja historial con el valor
   anterior. Una organización dada de baja deja de resolver su subdominio (404), sin tocar sus datos.
6. **Contrato.** Aditivo: endpoints nuevos (`host-context`, `disponibilidad`), campos nuevos
   opcionales (`slug` en el pedido, en su respuesta y en el alta de centro), y
   valores nuevos del enum `ProblemType` (`organization-slug-invalid`, `wrong-tenant-host`). Minor:
   **0.233.0 → 0.234.0**. Las restricciones de los DTO existentes no se angostan (el tope de 30 lo
   aplica el servicio con su 400), para no volver incompatible un campo publicado.
7. **Ruta crítica.** Es cimiento (Tenant → Membership): no adelanta ningún módulo. Depende de lo que
   ya existe —alta de centro, pedido de la landing, sesión, contexto— y no lo cambia con el flag
   apagado.
8. **El caso que rompe el diseño.** *Frontend y API en hosts distintos* (`acme.akine.app` llama a
   `api.akine.app`): el `Host` del request sería siempre `api.` y el backend no sabría el tenant.
   Se resuelve no soportándolo: el contrato de despliegue es mismo origen (el nginx del frontend
   hace de proxy de `/api` y reenvía `Host`), `api` es reservado y el host desconocido da 404, así
   que un despliegue mal armado falla cerrado y a la vista, no abierto. Segundo caso: *un token del
   tenant B presentado en el host del tenant A*: lo corta `TenantContextFilter` con 404 antes de
   cualquier controller, y además la membership se sigue revalidando en la base. Tercero: *carrera
   de dos aprobaciones con el mismo slug*: el índice único decide, la perdedora recibe 409 y su
   transacción entera vuelve atrás (organización, contratación, invitación y aprobación de la
   solicitud).

## 5. Fuera de alcance

- Dominios propios del cliente (Cloudflare for SaaS, `custom_domain`).
- Renombrar el slug de un tenant existente desde la consola (el slug sigue siendo no editable).
- Cambios del frontend (`appKine-web`): los hace otro agente sobre este contrato.
