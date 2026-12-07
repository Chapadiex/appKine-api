# Movimientos: ingresos y egresos — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pantalla única Movimientos (registrar cualquier ingreso o egreso + lista de todo lo que movió plata) sobre `movimiento_caja`.

**Architecture:** El backend amplía la lista de caja (rango, origen, contraparte) y suma un resumen del período; el frontend arma `/movimientos` con un panel "Registrar" que delega en las operaciones existentes, extrayendo a componentes el alta de egreso y el reparto del ingreso de obra social.

**Tech Stack:** Java 21 · Spring Boot 4.1 · PostgreSQL 18 · Angular 21 zoneless + signals · cliente generado openapi-generator.

**Spec:** `docs/diseno/AKINE-movimientos-ingresos-y-egresos.md`

## Global Constraints

- Contrato **0.219.0**, cambio **aditivo** (parámetros opcionales, campos opcionales, operación nueva, valores de enum que el código ya emitía). Sin migración.
- Permiso `caja:operate` en todo (lectura, resumen y la pantalla).
- Ninguna regla de negocio cambia: cada tipo registra con la operación que ya existe.
- Worktrees: api `wt-API-MOVIMIENTOS` (rama `akine-movimientos`), web `wt-WEB-MOVIMIENTOS` (misma rama, para el CI cruzado). Un PR por repo; api entra primero.
- Tests pocos (preferencia del usuario): reglas y lo que reproduce un defecto. Suites completas las corre el CI, no la sesión.
- UI: norma global de `appKine-web/DESIGN.md` (tokens, una acción primaria, tablas con buscador/embudo/orden/paginación de 10, claro y oscuro, 1440 y 375 px sin desborde).
- Vocabulario: "Pagos y saldos" para el paciente, nunca "cuenta corriente".

## Review Focus

1. `desde` > `hasta` → 400 `validation-error` con mensaje propio, no lista vacía silenciosa.
2. Sólo `desde` o sólo `hasta` → rango abierto de ese lado (no 400).
3. `fechaNegocio` junto con `desde`/`hasta` → 400: son excluyentes.
4. Contraparte de un movimiento cuyo origen fue dado de baja (cobro anulado, egreso anulado, paciente dado de baja) → la fila sale igual, con `contraparte` nula, nunca 500.
5. Registrar "Otro ingreso"/"Gasto en el acto" con la caja cerrada → el panel lo avisa antes de enviar y ofrece ir a Caja diaria; si igual llega el 409 del backend, se muestra su mensaje.

---

## Backend (`wt-API-MOVIMIENTOS`)

### Task 1: Rango de fechas y origen en la lista de movimientos

**Files:**
- Modify: `src/main/java/com/akine/billing/infrastructure/MovimientoCajaRepository.java` (query `buscar`, ~líneas 104–121)
- Modify: `src/main/java/com/akine/billing/domain/port/MovimientoCajaRepositoryPort.java`
- Modify: `src/main/java/com/akine/billing/application/MovimientoCajaService.java` (`buscar`, ~l. 209)
- Modify: `src/main/java/com/akine/billing/api/CajaController.java` (`movimientos`, ~l. 324)
- Test: `src/test/java/com/akine/billing/application/MovimientoCajaServiceTest.java` (o el existente que cubra `buscar`); IT: `src/test/java/com/akine/billing/MovimientosPorRangoIT.java`

**Interfaces:**
- Produces: `GET /consultorios/{id}/caja/movimientos?desde=&hasta=&origen=&origen=…` (todos opcionales). `origen` ∈ `OrigenMovimiento` (repetible).
- Produces: `MovimientoCajaService.buscar(long orgId, long consultorioId, Long jornadaId, LocalDate fechaNegocio, LocalDate desde, LocalDate hasta, String tipo, Set<OrigenMovimiento> origenes, int limite, int desplazamiento)`.

- [ ] **Step 1:** Unitario `rechaza_desde_posterior_a_hasta` (400 `validation-error`, mensaje "La fecha desde no puede ser posterior a hasta") y `rechaza_fecha_negocio_junto_con_rango`.
- [ ] **Step 2:** Agregar a la query nativa `AND (CAST(:desde AS date) IS NULL OR fecha_negocio >= :desde) AND (CAST(:hasta AS date) IS NULL OR fecha_negocio <= :hasta)` y el filtro de origen. Para la lista de orígenes: parámetro `text[]` con `(CAST(:sinOrigen AS boolean) OR tipo_origen = ANY(CAST(:origenes AS text[])))` — o bien un `String` separado por comas con `string_to_array`; elegí lo que ya use otro repositorio del módulo.
- [ ] **Step 3:** Validaciones en el servicio (Review Focus 1–3), parámetros nuevos en el controller con `@Parameter` describiendo rango inclusivo y exclusión con `fechaNegocio`.
- [ ] **Step 4:** IT `MovimientosPorRangoIT`: tres movimientos manuales en días 1, 3 y 5 → `desde=2&hasta=4` devuelve sólo el del día 3; `origen=MANUAL&origen=COBRO` filtra; sin parámetros sigue igual que antes.
- [ ] **Step 5:** `./mvnw -o test -Dtest="com.akine.billing.**.*Test" -Djacoco.skip=true` → verde. Commit `Caja: lista de movimientos por rango de fechas y origen`.

### Task 2: Contraparte en cada movimiento y enum de origen completo

**Files:**
- Create: `src/main/java/com/akine/billing/application/ContraparteDeMovimientos.java`
- Create: `src/main/java/com/akine/billing/application/Contraparte.java`
- Modify: `application/MovimientoCajaView.java`, `api/dto/MovimientoCajaResponse.java`, `MovimientoCajaService.buscar`
- Test: `src/test/java/com/akine/billing/application/ContraparteDeMovimientosTest.java`

**Interfaces:**
- Produces: `record Contraparte(TipoDeContraparte tipo, long id, String nombre)`; `enum TipoDeContraparte { PACIENTE, FINANCIADOR, EGRESO }`. `id` = `personaId`, `financiadorId` o `egresoId` (lo que la web usa para enlazar).
- Produces: `Map<Long, Contraparte> ContraparteDeMovimientos.resolver(long orgId, List<MovimientoCaja> movimientos)` — clave = id del movimiento; ausente = sin contraparte.
- Produces: `MovimientoCajaResponse.contraparte` (opcional, schema `ContraparteDeMovimiento` con `tipo`, `id`, `nombre`).

- [ ] **Step 1:** Unitario con mocks: un `COBRO` → `PACIENTE` "Pérez, Ana" (por `Cobro.personaId` + `PacienteDirectory.find`); un `REINTEGRO` → el paciente del cobro del reintegro; un `PAGO_FINANCIADOR` → `FINANCIADOR` (por `FinanciadorPago.financiadorId` + `CoberturaCatalogoDirectory.findFinanciador`); un `PAGO_EGRESO` → `EGRESO` con `Egreso.beneficiarioNombre`; un `MANUAL` → ausente; un cobro cuyo paciente ya no existe → ausente (Review Focus 4).
- [ ] **Step 2:** Implementar en lote: agrupar `referenciaOrigen` por origen, una consulta por tipo (`findAllById` o equivalente del puerto), nombres de paciente por `PacienteDirectory` (deduplicar `personaId`). Para una `REVERSION`, resolver la contraparte del `movimientoOrigenId`. Sin N+1: a lo sumo una consulta por origen más las de nombres.
- [ ] **Step 3:** `MovimientoCajaView` suma `Contraparte contraparte` (nullable; `de(movimiento)` la deja en null, `buscar` la completa). Response + schema.
- [ ] **Step 4:** Corregir el enum publicado de `tipoOrigen` en `MovimientoCajaResponse` para que salga de `OrigenMovimiento` completo (`COBRO`, `MANUAL`, `PAGO_EGRESO`, `REVERSION`, `PAGO_FINANCIADOR`, `REINTEGRO`) — tiparlo como el enum o declarar `allowableValues`.
- [ ] **Step 5:** ArchUnit (`./mvnw -o test -Dtest="*Arquitectura*,*ArchUnit*" -Djacoco.skip=true`) y unitarios de billing → verde. Commit `Caja: contraparte de cada movimiento y orígenes completos en el contrato`.

### Task 3: Resumen del período

**Files:**
- Modify: `MovimientoCajaRepository.java` (query nueva), su puerto, `MovimientoCajaService.java`, `CajaController.java`
- Create: `api/dto/ResumenDeMovimientosResponse.java`
- Test: extender `MovimientosPorRangoIT`

**Interfaces:**
- Produces: `GET /consultorios/{id}/caja/movimientos/resumen?desde&hasta` (los dos obligatorios) → `ResumenDeMovimientos { ingresos, egresos, neto, moneda, porMedio: [{ medio, ingresos, egresos, neto }] }`. `operationId: resumenDeMovimientos`.
- Reglas: `ingresos = Σ INGRESO − Σ REVERSION_DE_INGRESO`; `egresos = Σ EGRESO − Σ REVERSION_DE_EGRESO`; `neto = ingresos − egresos` (mismas fórmulas que `totalesPorMedio`, filtrando por sede y rango en vez de jornada).

- [ ] **Step 1:** En el IT: ingreso 1000 efectivo, egreso 300 transferencia, reversión del ingreso → `ingresos 0, egresos 300, neto -300`, `porMedio` con dos filas. Rango inválido → 400 igual que Task 1.
- [ ] **Step 2:** Query agregada por `medio` con `organization_id`, `consultorio_id`, `fecha_negocio BETWEEN`; totales generales sumados en el servicio con `BigDecimal` (escala 2, half-up, como el resto del módulo).
- [ ] **Step 3:** Endpoint + `@WebMvcTest` del controller si el piso de JaCoCo de `billing` lo pide (lo pidió en PR anteriores).
- [ ] **Step 4:** Commit `Caja: resumen de ingresos y egresos por período`.

### Task 4: Contrato, ficha del manual y PR del backend

**Files:**
- Modify: `pom.xml` / `akine.contract.version` y `openapi/akine-api.yaml` → **0.219.0**
- Create: `src/main/resources/manual/movimientos.md` (formato de `docs/diseno/AKINE-manual-de-usuario.md` §5.1)
- Modify: fichas `caja` y `egresos` (el movimiento manual pasa a Movimientos)

- [ ] **Step 1:** `./mvnw verify -Dakine.contract.update=true -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=OpenApiContractIT -Djacoco.skip=true` regenera el YAML. Revisar el diff: sólo parámetros/campos/operación nuevos y los tres valores de enum.
- [ ] **Step 2:** Fichas; `./mvnw -o test -Dtest=CargadorDelManualTest -Djacoco.skip=true` → verde.
- [ ] **Step 3:** Commit, push, PR `Movimientos: lista por período, contraparte y resumen (contrato 0.219.0)`, `--auto` squash. Leer el CI.

---

## Web (`wt-WEB-MOVIMIENTOS`, desde `origin/main`, `node_modules` por enlace al checkout principal)

### Task 5: Cliente 0.219.0 y servicio de movimientos

**Files:**
- Regenerate: `src/app/api/generated/` (`npm run api:generate` contra `../wt-API-MOVIMIENTOS/openapi/akine-api.yaml`); `contractVersion` en los dos `environment*.ts`
- Create: `src/app/features/billing/services/movimientos-api.ts`

**Interfaces:**
- Produces: `MovimientosApi.listar(filtro: { desde: string; hasta: string; tipo?: string; origenes?: string[]; limite: number; desplazamiento: number }): Observable<MovimientoDeCaja[]>` y `MovimientosApi.resumen(desde: string, hasta: string): Observable<ResumenDeMovimientos>`; toman la sede de `TenantContextStore`.

- [ ] **Step 1:** Regenerar, compilar (`npx ng build --configuration development` sólo si dudás de un breaking), `npm run api:check` → alineado.
- [ ] **Step 2:** Servicio delgado sobre `CajaService` generado. Commit `Cliente 0.219.0 y servicio de movimientos`.

### Task 6: Extraer alta de egreso y reparto del ingreso de obra social

**Files:**
- Create: `src/app/features/billing/components/alta-de-egreso/alta-de-egreso.{ts,html,css}` (el formulario hoy en `pages/egresos/egresos-page.html` ~l. 258–499 y su lógica en `egresos-page.ts`)
- Create: `src/app/features/billing/components/reparto-de-ingreso/reparto-de-ingreso.{ts,html,css}` (el bloque "Registrar el ingreso" de `estado-de-cuenta-de-financiador-page.html` ~l. 205–280 y las señales `imputaciones`, `medio`, `fechaPago`, `comprobante`, `registrando`, `errorDelIngreso` del `.ts`)
- Modify: `egresos-page.*` y `estado-de-cuenta-de-financiador-page.*` para usarlos

**Interfaces:**
- Produces: `<app-alta-de-egreso (registrado)="…: Egreso" (cancelar)="…" />`.
- Produces: `<app-reparto-de-ingreso [financiadorId]="number" [liquidaciones]="LiquidacionDelEstadoDeCuenta[]" (registrado)="…" />` — dueño del POST `registrarIngresoDeFinanciador` y de su validación ("Marcá a qué liquidaciones corresponde el ingreso.").

- [ ] **Step 1:** Mover sin cambiar comportamiento; los specs existentes de las dos páginas siguen pasando: `npx ng test --watch=false --no-coverage --include "src/app/features/billing/pages/{egresos,estado-de-cuenta-de-financiador}/**/*.spec.ts"`.
- [ ] **Step 2:** Commit `Billing: alta de egreso y reparto de ingreso como componentes`.

### Task 7: Pantalla Movimientos

**Files:**
- Create: `src/app/features/billing/pages/movimientos/movimientos-page.{ts,html,css,spec.ts}`
- Create: `src/app/features/billing/components/registrar-movimiento/registrar-movimiento.{ts,html,css}`
- Create: `src/app/features/billing/movimientos.routes.ts`; Modify: `src/app/app.routes.ts` (ruta `movimientos`, `contextGuard` + `permissionGuard(PERMISO_CAJA_OPERATE)`, `ANCHO_AMPLIO`)

**Interfaces:**
- Consumes: `MovimientosApi` (Task 5), `app-alta-de-egreso`, `app-reparto-de-ingreso` (Task 6), `CajaService.registrarMovimiento` y la jornada abierta (como hoy `caja-page.ts`).
- Produces: ruta `/movimientos`; `RegistrarMovimiento` con `tipo = signal<'INGRESO'|'EGRESO'>` y `clase = signal<'OBRA_SOCIAL'|'PACIENTE'|'OTRO_INGRESO'|'FACTURA'|'GASTO_EN_EL_ACTO'>`.

- [ ] **Step 1:** Lista: filtros desde/hasta (por defecto, lunes de la semana de la sede → hoy, con `hoyEnZona`), buscador (concepto y contraparte, local sobre la página), embudo (tipo, origen, medio), columnas Fecha · Tipo · Origen · Quién · Medio · Importe (egresos y reversiones de ingreso con signo menos), paginación de 10 (servidor: `limite`/`desplazamiento`), totales del `resumen` arriba (Ingresos · Egresos · Neto). "Quién" enlaza: `PACIENTE` → `/pacientes/:id/cuenta-corriente`, `FINANCIADOR` → `/presentaciones/obras-sociales/:id`, `EGRESO` → `/egresos/:id`. Estados vacío, cargando y error con `app-alerta`.
- [ ] **Step 2:** Panel "Registrar" (`app-panel-lateral`): segmento Ingreso/Egreso (mismo estilo que el de caja), selector de clase, y por clase: obra social → selector de financiador + `app-reparto-de-ingreso` con sus liquidaciones (las del estado de cuenta: `getEstadoDeCuentaDeFinanciador` o el nombre que tenga en el cliente); paciente → buscador de persona del padrón y botón "Ir a cobrar" a `/pacientes/:id/cuenta-corriente/cobrar`; otro ingreso / gasto en el acto → importe, medio, concepto, con aviso "La caja está cerrada" + enlace a `/caja` si no hay jornada abierta (Review Focus 5) e `idempotencyKey`; factura → `app-alta-de-egreso`. Al registrar, refrescar lista y resumen.
- [ ] **Step 3:** Spec mínimo de la página: cambia campos al cambiar de clase; con caja cerrada deshabilita "Registrar" en otro ingreso y muestra el aviso; arma la query con desde/hasta/origen. Correr sólo ese spec.
- [ ] **Step 4:** Commit `Movimientos: pantalla única de ingresos y egresos`.

### Task 8: Menú, pestañas, Caja diaria y verificación

**Files:**
- Modify: `src/app/layout/navegacion-principal/secciones.ts` (Economía: Caja diaria · **Movimientos** · **Egresos por pagar** (`/egresos`) · Honorarios · Presentaciones · Reportes)
- Modify: `src/app/features/billing/models/pestanas-de-economia.ts` (misma lista)
- Modify: `src/app/features/billing/pages/caja/caja-page.{html,ts}`: quitar el panel `movimiento` y su lógica; botón secundario "Registrar en Movimientos" → `/movimientos`
- Modify: specs que afirman "Egresos" en menú/migas (`barra-superior.spec.ts`, `secciones` spec si existe) y los de caja que abren el panel manual

- [ ] **Step 1:** Cambios y specs afectados en verde (sólo esas carpetas).
- [ ] **Step 2:** Verificación en navegador contra el backend de la rama (api en puerto aparte, base copia de `akine_main`, proxy con `Origin: http://localhost:4200`): registrar cada una de las cinco clases, ver que aparecen en la lista con su "Quién" y que los totales cambian; caja cerrada; claro y oscuro; 1440 y 375 px sin desborde. Capturas al usuario.
- [ ] **Step 3:** `npm run lint`, `npx prettier@3.10.1 --check` de lo tocado, `npm run manual:verificar` (fichas `movimientos`, `caja`, `egresos`).
- [ ] **Step 4:** Commit, push, PR web con el cliente 0.219.0, `--auto` squash después de que entre el de api. Leer CI (atención: piso de funciones web ~80 %, bundle inicial ≤ 480 kB — la pantalla es lazy).
- [ ] **Step 5:** Al mergear los dos: borrar worktrees (`node_modules` es enlace: `cmd //c "rmdir wt-WEB-MOVIMIENTOS\node_modules"` antes de `worktree remove`), ramas local y remota, configs de `launch.json`; actualizar `AKINE/CLAUDE.md` con migración libre `V79` y contrato **0.220.0**.
