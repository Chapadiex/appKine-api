# Precios y pago con Mercado Pago (tramo A) — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax.

**Goal:** que un centro existente pague su suscripción (1–12 meses) con Mercado Pago Checkout Pro a precios
que fija la plataforma, y que el pago aprobado extienda `pagado_hasta` solo y una única vez.

**Architecture:** todo en el módulo `organization`: precios de sólo inserción y un cotizador puro; un
`IntentoDePago` que congela la cotización; un puerto `PasarelaDePago` con adaptador `RestClient` a Mercado
Pago (patrón de `infrastructure/geo`); un `ProcesadorDePago` único al que entran la notificación pública y
la consulta de retorno, serializado por `FOR UPDATE` del intento en `READ_COMMITTED`. Los avisos a la
plataforma salen por un evento de `organization.spi` que escucha `identity`.

**Tech Stack:** Java 21, Spring Boot 4.1, PostgreSQL 18, Flyway, springdoc; Angular 21 con cliente generado.

**Spec:** `docs/diseno/AKINE-pago-mercadopago.md` (leerlo entero antes de cada tarea).

## Global Constraints

- Rama `akine-pago-mp` en `wt-API-PAGO`; la web en `wt-WEB-PAGO`, rama **con el mismo nombre** (CI cruzado).
- Migración **`V62__pago_mercadopago.sql`**, contrato **0.205.0**: provisorios, confirmar al rebasear
  (`wt-API-TANDA` tomó V52–V53/0.198.0, `wt-API-GCAL` 0.199.0).
- Plata en `BigDecimal`/`NUMERIC(12,2)`, redondeo `HALF_UP` a 2 decimales sólo en el total; comparar con
  `compareTo`. Precios **finales, IVA incluido**; rótulo "IVA incluido" en toda pantalla con precio.
- Meses 1..12 (`SubscriptionCobro.MESES_MAXIMOS`). Descuento 0..50 %, escalones `meses_desde` 2..12.
- Interruptor `akine.pago.mercadopago.enabled`, **apagado por defecto**; apagado → pago y notificación `404`,
  precios y cotización siguen andando.
- Credenciales sólo por entorno: `AKINE_MP_ACCESS_TOKEN`, `AKINE_MP_WEBHOOK_SECRET`,
  `AKINE_MP_NOTIFICATION_URL`, `AKINE_PUBLIC_WEB_URL`. Nunca se loguean.
- Rutas del centro bajo `/api/v1/organizations/{orgId}/subscription/…` (único prefijo que `TenantContextFilter`
  deja escribir en sólo lectura).
- Preferencias del usuario: **sin TDD, pocos tests** (reglas de negocio, concurrencia, lo que reproduce un
  defecto); **no correr suites en local**: sólo los tests de la tarea; el CI corre todo.
- Commits en prosa normal, terminando con `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Sin push ni PR hasta que el usuario lo pida.

## Review Focus

1. **Notificación repetida o concurrente del mismo pago** → un solo `subscription_cobro`
   (`ProcesadorDePagoConcurrenteIT`, Task 4).
2. **Volver de Mercado Pago antes de que llegue la notificación** → la pantalla muestra el estado real, no el
   `status` de la URL; la consulta de retorno procesa el pago (Task 4 IT `retornoSinNotificacionAprueba`).
3. **Centro en `SIN_ACCESO` o en sólo lectura que quiere pagar** → puede cotizar, pagar y ver el intento;
   ninguna otra escritura se abre (Task 3 IT `sinAccesoPuedePagarYNadaMas`).
4. **Precio cambiado entre cotizar y pagar** → se cobra lo congelado en el intento; si Mercado Pago informa
   otro monto, `A_REVISAR` (Task 4 IT `montoDistintoQuedaARevisar`).
5. **Centro sin precios cargados para su contratación** → 409 `precio-no-definido` y la pantalla dice que el
   pago en línea no está disponible, sin romperse (Task 1 test + Task 8).

---

### Task 1: Precios, descuentos y cotizador

**Files:**
- Create: `src/main/resources/db/migration/V60__pago_mercadopago.sql` (sólo las tablas de esta tarea; Task 2–3
  agregan las suyas al mismo archivo mientras no haya commit publicado)
- Create: `organization/domain/Precio.java`, `ConceptoDePrecio.java`, `DescuentoPorMeses.java`,
  `organization/domain/port/PrecioRepositoryPort.java`
- Create: `organization/infrastructure/PrecioRepository.java`, `DescuentoPorMesesRepository.java`
- Create: `organization/application/CotizadorDeSuscripcion.java`, `PrecioService.java`,
  `PrecioNoDefinidoException.java` (en `domain/exception`)
- Create: `organization/api/PrecioController.java` (plataforma), `PrecioPublicoController.java`,
  DTOs `PreciosVigentesResponse`, `CargarPreciosRequest`, `CotizacionResponse`
- Modify: `organization/api/OrganizationProblemHandler.java` (409 `precio-no-definido`),
  `platform/infrastructure/config/SecurityConfig.java` (`GET /api/v1/public/precios` público)
- Test: `src/test/java/com/akine/organization/application/CotizadorDeSuscripcionTest.java`

**Interfaces:**
- Produces:
  - `enum ConceptoDePrecio { PLAN, SEGUNDO_SERVICIO, ADICIONAL }`
  - `CotizadorDeSuscripcion.cotizar(String planCode, Set<Servicio> servicios, Set<Adicional> adicionales,
    int meses, Instant instante) : Cotizacion` — lanza `PrecioNoDefinidoException`.
  - `record Cotizacion(BigDecimal mensual, BigDecimal subtotal, BigDecimal porcentajeDescuento,
    BigDecimal descuento, BigDecimal total, List<LineaDeCotizacion> desglose)`;
    `record LineaDeCotizacion(ConceptoDePrecio concepto, String codigo, BigDecimal mensual)`.
  - `PrecioService.vigentes(Instant) : PreciosVigentes`, `PrecioService.cargar(CargaDePrecios, long actor)`,
    `PrecioService.historial() : List<...>`.
  - HTTP: `GET /api/v1/public/precios`, `GET|POST /api/v1/platform/precios`,
    `GET /api/v1/platform/precios/historial`, `GET /api/v1/organizations/{orgId}/subscription/cotizacion?meses=`.

- [ ] **Step 1:** Migración: tablas `precio` y `descuento_por_meses` según spec §4.2. `CHECK monto_mensual > 0`,
  `CHECK meses_desde BETWEEN 2 AND 12`, `CHECK porcentaje BETWEEN 0 AND 50`,
  `UNIQUE NULLS NOT DISTINCT (concepto, codigo, vigente_desde)`, `UNIQUE (meses_desde, vigente_desde)`.
  Sin semillas de precio. Constraints nombradas con la tabla adelante.
- [ ] **Step 2:** Entidades y repositorios. Vigente por (`concepto`, `codigo`) = mayor `vigente_desde ≤ instante`
  (una consulta `DISTINCT ON`). Escalones vigentes = todas las filas con el mayor `vigente_desde ≤ instante`.
- [ ] **Step 3:** `CotizadorDeSuscripcion.cotizar`: `mensual = plan + (servicios.size()==2 ? SEGUNDO_SERVICIO : 0)
  + (adicionales contiene IA ? ADICIONAL/IA : 0)`; porcentaje = escalón con mayor `meses_desde ≤ meses`
  (0 si no hay); `subtotal = mensual × meses`; `descuento = subtotal × pct/100`; `total = (subtotal −
  descuento).setScale(2, HALF_UP)`. Falta cualquier precio necesario → `PrecioNoDefinidoException(concepto, codigo)`.
- [ ] **Step 4:** `PrecioService.cargar` inserta una tanda completa (todos los precios + todos los escalones) con
  el mismo `vigente_desde` (default `now`), auditada (`PRECIOS_CAMBIADOS`). Controllers: plataforma con el rol
  de plataforma como `PlatformSubscriptionController`; público sin auth; cotización del centro con
  `tenant:update` leyendo la contratación de `ContratacionService.ver(orgId)`.
- [ ] **Step 5: Tests** `CotizadorDeSuscripcionTest`:
  - `unServicioSinIa_unMes`: plan 30000.00 → total `30000.00`.
  - `dosServiciosConIa_doceMeses_conEscalones`: plan 30000, segundo 15000, IA 20000, escalones {3:5, 6:10,
    12:15} → mensual `65000.00`, subtotal `780000.00`, descuento `117000.00`, total `663000.00`.
  - `sieteMeses_tomaEscalonDeSeis`: porcentaje `10`.
  - `redondeoHalfUp`: plan 33333.33, 3 meses, 5 % → total `94999.99` (99999.99 × 0.95 = 94999.9905).
  - `faltaPrecioDeIa_lanzaPrecioNoDefinido`.
- [ ] **Step 6:** `./mvnw -o test -Dtest="CotizadorDeSuscripcionTest" -Djacoco.skip=true` → BUILD SUCCESS.
- [ ] **Step 7:** Commit "Precios de la suscripción y cotizador".

### Task 2: El cobro conoce su origen y respeta los días de prueba

**Files:**
- Modify: `V60__pago_mercadopago.sql` (columnas en `subscription_cobro`)
- Modify: `organization/domain/SubscriptionCobro.java:82-88`, `organization/application/CobroDeSuscripcionService.java`,
  `organization/api/dto/CobroDeSuscripcionResponse.java`
- Test: `src/test/java/com/akine/organization/domain/SubscriptionCobroTest.java` (crear si no existe)

**Interfaces:**
- Produces:
  - `SubscriptionCobro.periodo(Instant pagadoHasta, Instant pruebaHasta, Instant ahora, int meses, ZoneId zona)`:
    `desde = max(pagadoHasta, pruebaHasta, ahora)` ignorando nulos. Se borra la firma vieja y se ajustan sus
    llamadores.
  - `enum OrigenDeCobro { MANUAL, MERCADO_PAGO }`; columnas `origen` (default `'MANUAL'`), `total NUMERIC(12,2)`,
    `intento_id` (FK a `intento_de_pago`, se agrega en Task 3).
  - `CobroDeSuscripcionService.registrarPorPago(long organizationId, int meses, BigDecimal total, long intentoId,
    long actorAccountId) : CobroView` — asume que el llamador ya verificó que la suscripción admite cobro.
  - `CobroView` suma `OrigenDeCobro origen, BigDecimal total, Long intentoId`.

- [ ] **Step 1:** Cambiar `periodo` y pasarle `subscription.getPruebaHasta()` sólo cuando el estado guardado es
  `PRUEBA` (una prueba ya convertida no extiende nada). Vale para el registro manual también (spec §7).
- [ ] **Step 2:** `registrarPorPago` reusa la misma escritura que `registrar` (extraer un método privado común).
- [ ] **Step 3: Tests** `SubscriptionCobroTest`:
  - `enPrueba_conservaLosDiasQueQuedan`: ahora 05/12 10:00Z, pruebaHasta 30/12 10:00Z, 12 meses, zona
    `America/Argentina/Cordoba` → desde 30/12 10:00Z, hasta 30/12 del año siguiente.
  - `pruebaYaVencida_arrancaHoy`.
  - `pagadoHastaFuturo_ganaSobrePrueba`.
- [ ] **Step 4:** `./mvnw -o test -Dtest="SubscriptionCobroTest,CobroDeSuscripcionServiceTest" -Djacoco.skip=true`.
- [ ] **Step 5:** Commit "El cobro de la suscripción conserva los días de prueba y registra su origen".

### Task 3: Intento de pago, pasarela de Mercado Pago y acceso para pagar

**Files:**
- Modify: `V60__pago_mercadopago.sql` (tabla `intento_de_pago` según spec §5 + FK `subscription_cobro.intento_id`)
- Create: `organization/domain/IntentoDePago.java`, `EstadoDeIntento.java`, `port/IntentoDePagoRepositoryPort.java`
- Create: `organization/application/PasarelaDePago.java` (puerto), `PagoService.java`, `PagoNoAdmitidoException`,
  `PagoNoDisponibleException` (en `domain/exception`)
- Create: `organization/infrastructure/IntentoDePagoRepository.java`,
  `organization/infrastructure/mercadopago/{MercadoPagoProperties, MercadoPagoConfig, MercadoPagoPasarela,
  PasarelaApagada}.java` (mismo patrón que `infrastructure/geo`)
- Create: `organization/api/PagoController.java`, DTOs `CrearPagoRequest`, `PagoIniciadoResponse`,
  `IntentoDePagoResponse`
- Modify: `OrganizationProblemHandler` (409 `pago-no-admitido`, 502 `pago-no-disponible`),
  `platform/infrastructure/tenant/TenantContextFilter.java:253` (excepción `SIN_ACCESO` sólo para las rutas de pago),
  `src/main/resources/application.yml` (propiedades con placeholders de entorno, `enabled: false`)
- Test: `src/test/java/com/akine/organization/application/PagoIT.java`

**Interfaces:**
- Consumes: `CotizadorDeSuscripcion.cotizar` (Task 1).
- Produces:
  - `enum EstadoDeIntento { CREADO, PENDIENTE, APROBADO, RECHAZADO, VENCIDO, A_REVISAR, DEVUELTO }`;
    `IntentoDePago.estadoEfectivo(Instant ahora)` devuelve `VENCIDO` para `CREADO` pasado `expira_en` (48 h).
  - `interface PasarelaDePago { PreferenciaCreada crearPreferencia(SolicitudDePreferencia s);
    Optional<PagoInformado> consultarPago(String pagoId); Optional<PagoInformado> buscarPorReferencia(UUID ref); }`
  - `record PagoInformado(String pagoId, String status, String statusDetail, BigDecimal monto, String moneda,
    UUID referenciaExterna)`.
  - `PagoService.crear(long orgId, int meses, long actor, String idempotencyKey) : PagoIniciado(UUID intentoId,
    String initPoint)`; `PagoService.ver(long orgId, UUID intentoId) : IntentoDePagoView`;
    `PagoService.listar(long orgId)`.
  - HTTP: `POST|GET /api/v1/organizations/{orgId}/subscription/pagos`,
    `GET /api/v1/organizations/{orgId}/subscription/pagos/{intentoId}`.

- [ ] **Step 1:** Migración de `intento_de_pago`: `id bigint`, `referencia uuid UNIQUE` (va en
  `external_reference`), CHECK de estados, `UNIQUE (pago_mp_id) WHERE pago_mp_id IS NOT NULL`, índice
  `(organization_id, created_at DESC)`.
- [ ] **Step 2:** `PagoService.crear`: suscripción `SUSPENDIDA`/`CANCELADA` guardada → `PagoNoAdmitidoException`;
  cotiza; guarda `CREADO` con la cotización congelada; llama a `crearPreferencia` (ítem "AKINE — <plan> —
  <n> mes(es)", `back_urls` a `${AKINE_PUBLIC_WEB_URL}/organizacion/suscripcion?pago=<referencia>`,
  `auto_return=approved`, `expiration_date_to = expira_en`, `payer.email` del actor). Falla de la pasarela →
  intento `RECHAZADO` con detalle y `PagoNoDisponibleException`. Idempotencia por `Idempotency-Key` como el
  pedido de cambio de plan.
- [ ] **Step 3:** `MercadoPagoPasarela` con `RestClient` (timeouts 5 s/10 s): `POST /checkout/preferences`,
  `GET /v1/payments/{id}`, `GET /v1/payments/search?external_reference=`. Bearer `AKINE_MP_ACCESS_TOKEN`.
  `PasarelaApagada` cuando `enabled=false`: los controllers de pago responden 404.
- [ ] **Step 4:** `TenantContextFilter`: si la membership no `allowsContextUsage()` porque el estado es
  `SIN_ACCESO`, dejar pasar **sólo** `GET …/subscription/cotizacion`, `GET|POST …/subscription/pagos` y
  `GET …/subscription/pagos/{id}`; todo lo demás sigue rechazado.
- [ ] **Step 5: Tests** `PagoIT` (pasarela reemplazada por un `@TestConfiguration` falso):
  - `crearCongelaLaCotizacionYDevuelveInitPoint`: total del intento = total cotizado.
  - `suspendidaManual_409PagoNoAdmitido`.
  - `sinPrecios_409PrecioNoDefinido`.
  - `sinAccesoPuedePagarYNadaMas`: centro `SIN_ACCESO` → `POST …/pagos` 201, `GET /consultorios` sigue rechazado.
- [ ] **Step 6:** `./mvnw -o verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=PagoIT -Djacoco.skip=true`.
- [ ] **Step 7:** Commit "Intento de pago y pasarela de Mercado Pago".

### Task 4: Procesar el pago: notificación y retorno

**Files:**
- Create: `organization/application/ProcesadorDePago.java`, `organization/infrastructure/mercadopago/FirmaDeNotificacion.java`
- Create: `organization/api/NotificacionMercadoPagoController.java`
- Modify: `PagoService.ver` (si el intento está `CREADO`/`PENDIENTE`, `buscarPorReferencia` y procesar),
  `SecurityConfig` (`POST /api/v1/public/mercadopago/notificaciones` público), `TenantContextFilter`
  (ruta exceptuada de contexto)
- Test: `organization/infrastructure/mercadopago/FirmaDeNotificacionTest.java`,
  `organization/application/ProcesadorDePagoIT.java`, `ProcesadorDePagoConcurrenteIT.java`

**Interfaces:**
- Consumes: `PasarelaDePago`, `IntentoDePagoRepositoryPort`, `CobroDeSuscripcionService.registrarPorPago` (Task 2).
- Produces:
  - `ProcesadorDePago.procesar(PagoInformado pago) : EstadoDeIntento` — `@Transactional(isolation = READ_COMMITTED)`,
    toma el intento por `referencia` con `FOR UPDATE`.
  - `FirmaDeNotificacion.valida(String xSignature, String xRequestId, String dataId, Instant ahora) : boolean`.

- [ ] **Step 1:** `FirmaDeNotificacion`: parsea `ts=…,v1=…`, HMAC-SHA256 de `id:<dataId>;request-id:<xRequestId>;ts:<ts>;`
  con `AKINE_MP_WEBHOOK_SECRET`, `MessageDigest.isEqual`, rechaza `ts` a más de 5 min.
- [ ] **Step 2:** Controller: firma presente e inválida → 401; sin firma → log y sigue; `type != payment` → 200;
  `consultarPago(data.id)` → `procesar`; excepción inesperada → 500.
- [ ] **Step 3:** `ProcesadorDePago.procesar` según spec §5–§6: ya `APROBADO` con ese `pago_mp_id` → no-op;
  `approved` + monto/moneda iguales + suscripción (tomada con lock) en `PRUEBA`/`ACTIVA` → `registrarPorPago` y
  `APROBADO`; cualquier discrepancia → `A_REVISAR` con `motivo_revision`; `pending|in_process` → `PENDIENTE`;
  `rejected|cancelled` → `RECHAZADO`; `refunded|charged_back` sobre `APROBADO` → `DEVUELTO`. Sin excepciones
  como control de flujo. Auditoría `PAGO_APROBADO`, `PAGO_A_REVISAR`, `PAGO_DEVUELTO` (y `PAGO_INICIADO` en
  `PagoService.crear`). La ruta pública queda dentro del límite por IP existente (`RateLimitFilter`).
- [ ] **Step 4: Tests**
  - `FirmaDeNotificacionTest`: firma correcta (vector calculado en el test con el secreto `test-secret`) → true;
    un byte cambiado → false; `ts` de hace 6 min → false.
  - `ProcesadorDePagoIT`: `aprobadoRegistraUnCobro` (pagado_hasta avanza `meses`, cobro `MERCADO_PAGO`),
    `notificacionRepetidaNoDuplica`, `montoDistintoQuedaARevisar`, `suspendidaEntreMediasQuedaARevisar`,
    `pendienteLuegoAprobado`, `devolucionMarcaDevueltoSinTocarPagadoHasta`, `retornoSinNotificacionAprueba`
    (`GET …/pagos/{id}` con la pasarela falsa respondiendo `approved` a la búsqueda).
  - `ProcesadorDePagoConcurrenteIT` (con `CarreraDirigida`, como los demás ITs de concurrencia): dos `procesar`
    del mismo pago `approved` en paralelo → exactamente una fila en `subscription_cobro`.
- [ ] **Step 5:** correr los tres con los comandos de unitarias e IT de `CLAUDE.md` §4.
- [ ] **Step 6:** Commit "Procesamiento del pago por notificación y por retorno".

### Task 5: Bandeja de pagos de la plataforma y aviso

**Files:**
- Create: `organization/spi/PagoARevisar.java` (evento), `organization/api/PlatformPagoController.java`,
  DTOs `IntentoDePagoPageResponse`, `ResolverPagoRequest`
- Modify: `organization/application/PagoService.java` (listado global, `registrarCobroDeIntento`, `resolverSinCobro`),
  `ProcesadorDePago` (publica `PagoARevisar` al pasar a `A_REVISAR` o `DEVUELTO`),
  `notification/spi/NotificationType.java` (`PAGO_A_REVISAR`), `identity/application/AvisosDePago.java` (crear,
  igual que `AvisosDePruebaGratis` con `PlatformAdminRoster`), plantilla del correo donde viven las demás,
  `organization/api/PanelDePlataformaController` o el contador que usa la barra (sumar pagos `A_REVISAR`)
- Test: `organization/application/BandejaDePagosIT.java`

**Interfaces:**
- Produces:
  - `record PagoARevisar(long organizationId, String nombreCentro, UUID referencia, String motivo, EstadoDeIntento estado)`.
  - HTTP: `GET /api/v1/platform/pagos?estado=&q=&page=`, `POST /api/v1/platform/pagos/{referencia}/registrar-cobro`,
    `POST /api/v1/platform/pagos/{referencia}/resolver` (`{ nota }`, obligatoria, ≤ 200).

- [ ] **Step 1:** Registrar cobro de un intento `A_REVISAR`: si la suscripción no admite cobro → 409 de siempre
  (la plataforma reactiva primero, spec §6.3); si admite → `registrarPorPago`, intento `APROBADO`.
- [ ] **Step 2:** Resolver sin cobro: intento queda `A_REVISAR` → `RECHAZADO` con `motivo_revision` = nota y
  `resuelto_en`; auditado.
- [ ] **Step 3: Tests** `BandejaDePagosIT`: `aRevisarAvisaAPlataforma` (fila en el outbox con `PAGO_A_REVISAR`),
  `registrarCobroDeIntentoConSuspendida409`, `resolverSinCobroPideNota`.
- [ ] **Step 4:** correr el IT. Commit "Bandeja de pagos de la plataforma y aviso de pagos a revisar".

### Task 6: Contrato, manual y guía de QA

**Files:**
- Modify: `openapi/akine-api.yaml` (regenerado), `pom.xml`/`application.yml` (`akine.contract.version` 0.205.0)
- Modify: `src/main/resources/manual/organizacion.md` (sección de Suscripción: pagar, estados del pago, sin
  precios), según `docs/diseno/AKINE-manual-de-usuario.md` §5.1 y §5.7
- Create: `docs/qa/pago-mercadopago.md` (credenciales y usuarios de prueba de Mercado Pago, túnel HTTPS,
  casos: tarjeta aprobada, rechazada, efectivo pendiente, devolución desde el panel)
- Modify: `docs/diseno/AKINE-pago-mercadopago.md` (estado: implementado; números definitivos)

- [ ] **Step 1:** `./mvnw verify -Dakine.contract.update=true -Dit.test=OpenApiContractIT -Dtest=none
  -Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true` → contrato regenerado, sin `operationId` repetido.
- [ ] **Step 2:** `./mvnw -o test -Dtest="CargadorDelManualTest" -Djacoco.skip=true` → verde.
- [ ] **Step 3:** Commit "Contrato 0.205.0, manual y guía de QA del pago con Mercado Pago".

### Task 7: Web — cliente y Plataforma → Precios

**Files (en `wt-WEB-PAGO`, rama `akine-pago-mp`):**
- Modify: `src/app/api/generated/**` (`npm run api:generate` contra `../wt-API-PAGO/openapi/akine-api.yaml`),
  versión fijada del contrato que lee `scripts/check-contract-version.mjs`
- Create: `src/app/features/platform/pages/precios/precios-page.{ts,html,css}`
- Modify: `src/app/features/platform/platform.routes.ts` (ruta `precios`), `models/rutas-de-plataforma.ts`,
  `src/app/layout/navegacion-principal/secciones.ts` (Catálogo → "Precios")

**Interfaces:**
- Consumes: `GET/POST /platform/precios`, `GET /platform/precios/historial` del cliente generado.

- [ ] **Step 1:** Generar cliente; `npm run api:check` verde.
- [ ] **Step 2:** Pantalla: tabla de vigentes (plan × 3, segundo servicio, IA) y escalones; "Cambiar precios"
  abre un formulario con todos los montos y escalones precargados y la fecha de vigencia (default hoy);
  historial debajo. Montos con formato `es-AR` y rótulo "IVA incluido". Patrones de `DESIGN.md`.
- [ ] **Step 3:** `npx vitest run src/app/features/platform/pages/precios` (una spec: carga y envío del formulario).
- [ ] **Step 4:** Commit "Plataforma: pantalla de precios".

### Task 8: Web — pagar desde Suscripción, franjas y selector

**Files:**
- Modify: `src/app/features/organization/pages/subscription/subscription-page.{ts,html}`
- Create: `src/app/features/organization/components/pago-de-suscripcion/pago-de-suscripcion.{ts,html,css}`
- Modify: `src/app/layout/franja-de-prueba/franja-de-prueba.ts`, `src/app/layout/franja-de-solo-lectura/franja-de-solo-lectura.ts`,
  el aviso de "por vencer / en gracia" (donde vive hoy), `src/app/features/organization/pages/context-selector/*`

**Interfaces:**
- Consumes: `cotizacion`, `crear pago`, `listar/ver pagos` del cliente generado; `ContratacionResponse.situacionDeCobro`.

- [ ] **Step 1:** Componente `pago-de-suscripcion`: botones 1/3/6/12 meses + campo 1–12; desglose desde la
  cotización (plan, segundo servicio, IA, descuento, total, "IVA incluido"); "Pagar con Mercado Pago" →
  `window.location.assign(initPoint)`. `precio-no-definido` → "El pago en línea no está disponible;
  comunicate con AKINE". `pago-no-admitido` → mismo texto. Interruptor apagado (404) → el bloque no se muestra.
- [ ] **Step 2:** Retorno: con `?pago=<referencia>` en la URL, consultar `GET …/pagos/{ref}` cada 3 s hasta 60 s o
  estado terminal; mostrar aprobado (con el período), pendiente de acreditación, rechazado ("Reintentar") o
  "estamos confirmando tu pago". Nunca leer el `status` de la URL. Historial de pagos debajo.
- [ ] **Step 3:** Franjas: botón "Pagar" a `/organizacion/suscripcion` para quien tiene `tenant:update`.
  Selector: en un centro sin acceso, botón "Pagar" que entra al centro sólo para la pantalla de Suscripción
  (o abre el componente de pago con ese `orgId` si el contexto no se puede elegir).
- [ ] **Step 4:** Spec del componente: `sinPreciosMuestraNoDisponible`, `retornoIgnoraStatusDeLaUrl`.
  `npx vitest run src/app/features/organization`.
- [ ] **Step 5:** Commit "Pagar la suscripción con Mercado Pago desde Suscripción".

### Task 9: Web — bandeja de pagos y cobros con origen

**Files:**
- Create: `src/app/features/platform/pages/pagos/pagos-page.{ts,html,css}`
- Modify: `platform.routes.ts`, `rutas-de-plataforma.ts`, `secciones.ts` (Centros → "Pagos" con contador de
  `A_REVISAR`), `src/app/features/platform/pages/suscripcion-de-centro/*` (columnas origen y total en el historial)

- [ ] **Step 1:** Tabla con buscador, filtro por estado y orden por fecha; en `A_REVISAR`, menú "⋯" con
  "Registrar el cobro" y "Resolver sin cobro" (pide nota).
- [ ] **Step 2:** `npx vitest run src/app/features/platform/pages/pagos` (una spec de las dos acciones).
- [ ] **Step 3:** Commit "Plataforma: bandeja de pagos".

### Task 10: Web — precios en la landing

**Files:**
- Modify: `src/app/features/landing/models/armador-de-plan.ts`, `src/app/features/landing/components/armador-de-plan/*`

- [ ] **Step 1:** Leer `GET /public/precios` una vez; el armador muestra precio mensual y, con selector de meses,
  el total con descuento, rótulo "IVA incluido". Sin precios o error → se ve como hoy (sin montos). Quitar el
  comentario "Sin precios" del modelo.
- [ ] **Step 2:** `npx vitest run src/app/features/landing`. Commit "Landing: precios en el armador".

---

## Orden y paralelismo

Tasks 1 → 2 → 3 → 4 → 5 → 6 en el backend, en ese orden (cada una consume la anterior). Las tareas web arrancan
después de la 6 (necesitan el contrato): 7 primero (cliente), después 8, 9 y 10 en cualquier orden. Al final:
`/simplify`, `/code-review` y push/PR cuando el usuario lo pida.
