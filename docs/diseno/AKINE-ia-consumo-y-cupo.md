# IA: consumo, cupo mensual y costo oficial

Estado: implementado (contrato 0.230.0, migración V89). Continúa
`AKINE-ia-con-key-propia.md` §7 («Fuera de alcance: cupo y consumo»).

## 1. Decisiones

- Con IA integrada (`Adicional.IA`) AKINE paga a Anthropic y cada centro tiene un **cupo mensual en dólares**.
  Vive solo en AKINE: lo fija el administrador de plataforma por centro; sin valor propio rige
  `akine.ia.cupo-mensual-usd-por-defecto` (20).
- Aviso al 80 % (`akine.ia.aviso-porcentaje`). Al 100 % la IA del centro se detiene hasta el mes siguiente. El centro
  no pide más cupo. Se guarda el historial completo; nada se borra.
- Con `IA_PROPIA` el centro paga directo: AKINE estima su consumo solo para mostrárselo al propio ORG_ADMIN. La
  plataforma no lo ve (ni en la ficha, ni en el historial, ni en la pantalla de consumo).
- Meses y días son **UTC**, igual que los buckets de Anthropic.

## 2. Piezas

| Pieza | Módulo | Qué hace |
|---|---|---|
| `ObservadorDeConsumoDeIa` | platform (spi) | `registrar(org, función, modelo, tokensEntrada, tokensSalida, cacheLeída, cacheEscrita[, cacheEscrita1h])`. Cada llamada es **una consulta**; `registrarPasoPrevio` suma tokens y costo sin contar consulta (la interpretación de la biblioteca). Lo llaman las funciones de IA (asistente, biblioteca, sugerencias y dictado) |
| `RegistroDeConsumoDeIa` | organization | Implementación real: estima el costo con `PreciosDeIa` y suma con upsert atómico. Nunca lanza |
| `PreciosDeIa` / `IaProperties` | organization | `akine.ia.precios.<modelo>.{entrada,salida,cache-leida,cache-escrita}` en USD por millón. Caché escrita sin precio: 1,25 × entrada (con TTL de 1 hora, siempre 2 × entrada); caché leída sin precio: 0,10 × entrada. `akine.ia.modelo` y cada `modelos-permitidos` tienen que tener precio de entrada y salida: si falta, **la aplicación no arranca** (un consumo sin precio no sumaría al cupo). Un modelo sin precio que igual llegue (p. ej. el fallback del servidor): costo `NULL` y WARN. El cupo por defecto tiene que ser mayor a cero |
| `ia_consumo_diario` (V89) | organization | Una fila por centro, día, función y modelo: consultas, tokens, costo estimado |
| `ia_cupo_del_centro` (V89) | organization | Historia del cupo (solo se agregan filas; rige la más reciente con `vigente_desde <= ahora`) |
| `ia_costo_oficial_diario`, `ia_tarea_lock` (V89) | organization | Costo oficial por centro y día; lease de la tarea |
| `IaConsumoService` | organization | Corte (`exigirDisponible`), fijar cupo, mes en curso, historial, pantalla de consumo |
| `SincronizacionDeCostoOficial` + worker | organization | Cada hora, solo con `AKINE_ANTHROPIC_ADMIN_KEY`, un nodo a la vez |
| `AdminDeAnthropic.costoPorWorkspace` | platform (spi) | `GET /v1/organizations/analytics/cost`, header `anthropic-beta: analytics-usage-cost-2026-08-24`, agrupado por `workspace_id`, buckets diarios, ventana de 31 días |

### El corte, en un solo punto

`IaDelCentro.resolver(orgId)` es por donde pasa toda función de IA antes de llamar a Claude. Con nivel INTEGRADA y
credencial disponible llama a `IaConsumoService.exigirDisponible` y, si el estimado del mes es ≥ el cupo, lanza
`IaCupoAgotadoException` (503 `ia-cupo-agotado`, mensaje genérico de la IA del centro). El asistente la traduce en
`ProveedoresSegunElPlan` a `AsistenteCupoAgotadoException` con el mensaje pedido («El asistente llegó al cupo de este
mes y no puede responder. Avisale a quien administra el centro.»); es un `ModeloNoDisponibleException`. Telegram
contesta ese mismo mensaje, y el de «sin servicio» del asistente o del dictado, en vez de «Probá de nuevo en un rato»
(que queda solo para una caída del modelo). No se arma cliente ni se llama a Claude. `IA_PROPIA` nunca pasa por el cupo.
Las demás funciones resuelven la credencial con `resolver` (como el asistente) y dejan que la
excepción suba: el handler de `organization` la mapea a 503.

### Sobregiro cerca del cupo (aceptado, sin reserva)

El control es **previo y sin reserva**: `exigirDisponible` lee el consumo ya sumado y compara contra el cupo; el
consumo de una consulta se suma recién cuando Claude responde. Las consultas que pasan el control mientras otras están
en vuelo no ven el costo de éstas, así que con el estimado justo debajo del cupo pueden pasar varias a la vez y el mes
cierra **por encima del cupo**. El exceso queda acotado por las consultas concurrentes del centro (la concurrencia del
asistente, `akine.asistente.concurrencia`, más las otras funciones) por el costo de una consulta. No se agrega una
reserva: el cupo es una protección de costo, no un límite contable, y reservar obligaría a estimar el costo antes de
llamar. Después del sobregiro el corte rige normalmente: la consulta siguiente ya ve el estimado ≥ cupo.

### Qué cuenta como consulta

El asistente registra **una vez por consulta**, al terminar (también si terminó en error: los tokens ya se gastaron),
con la suma de las vueltas y el modelo que informó Anthropic (`UsoDelModelo` ganó `cacheEscrita` y `modelo`; el
constructor de tres argumentos se conserva).

Las demás funciones registran cada llamada con el modelo **de la respuesta** (con el fallback del servidor puede no ser
el pedido). En el streaming de la biblioteca el consumo se informa en un `finally` apenas llegó `message_start`, también
si se cancela o se corta: sin `message_delta` la salida se estima por el texto emitido (unos 4 caracteres por token).
Una pregunta a la biblioteca cuenta **una** consulta: la interpretación se registra como paso previo (tokens y costo
sí, consulta no) y la generación cuenta la consulta. Si la interpretación termina en una aclaración sin generación, la
pregunta suma su costo pero no una consulta.

## 3. API

| Operación | Quién | Qué |
|---|---|---|
| `PUT /platform/organizations/{orgId}/ia/cupo` | plataforma | Fija el cupo desde ahora, auditado (`ORGANIZATION_IA_PLATAFORMA_CUPO_FIJADO`). Solo IA integrada (409 `ia-no-incluida`). Devuelve el mes en curso |
| `GET /platform/organizations/{orgId}/ia` | plataforma | Suma `consumo` (mes en curso, con costo oficial) solo con IA integrada |
| `GET /platform/organizations/{orgId}/ia/historial` | plataforma | Un ítem por mes, paginado, con detalle por modelo, oficial, cupo que regía al terminar el mes y %. Solo IA integrada |
| `GET /platform/ia/consumo?mes=AAAA-MM` | plataforma | Una fila por cliente con IA integrada y totales. Estado: `ACTIVO`, `CERCA_DEL_CUPO`, `CUPO_AGOTADO`, `FALTA_LA_CLAVE` |
| `GET /organizations/{orgId}/ia/servicio` | miembro | Suma `consumo`: con INTEGRADA a cualquier miembro (USD, %, consultas, restantes, fecha estimada, aviso); con PROPIA solo al ORG_ADMIN y solo el estimado |

Todo es aditivo. Consultas restantes = (cupo − gastado) / costo promedio por consulta del mes. Fecha estimada = ritmo
diario del mes hasta ahora (mínimo un día transcurrido); vacía si no se termina este mes.

## 4. Costo oficial: supuesto a confirmar

El endpoint `analytics/cost` y su beta (`analytics-usage-cost-2026-08-24`) son los que pidió el brief; **su esquema no
se pudo verificar** (no se llamó a Anthropic). El cliente asume la forma del `cost_report` de la Admin API:
`data[].starting_at`, `data[].results[].workspace_id` y el monto en `cost_usd` (dólares) o, si falta, `amount` (centavos),
paginación `has_more`/`next_page`. Si el esquema real difiere, es un cambio localizado en
`AdminDeAnthropicHttp.costoPorWorkspace` y en su test. Un workspace que no está en `ia_workspace_del_centro` se descarta.

## 5. Design challenge

1. **Ownership**: las cuatro tablas nuevas son de `organization`. `assistant` solo conoce `platform.spi` (observador) y
   `organization.spi` (resolver, excepción).
2. **Ciclos**: `assistant → organization.spi → platform.spi`; unidireccional. ArchUnit pasa.
3. **Tenant**: las tres tablas de centro llevan `organization_id` en la PK. `ia_tarea_lock` es de plataforma (excepción
   declarada en `EsquemaMultiTenantIT`).
4. **Reglas maestras**: no toca HC, turnos ni cobros.
5. **Baja lógica**: nada se borra, ni consumo ni cupos ni oficial.
6. **Contrato**: aditivo.
7. **Ruta crítica**: completa la operación de plataforma (plataforma opera la IA integrada).
8. **El caso que rompe el diseño**: muchas consultas simultáneas cuando el consumo está justo bajo el cupo. El corte
   lee el consumo ya sumado, no reserva: pasan las consultas en vuelo y el centro puede excederse por unas pocas
   consultas. Se acepta: el cupo es una protección de costo, no un límite contable; el exceso queda acotado por la
   concurrencia del asistente (`akine.asistente.concurrencia`).

## 6. Fuera de alcance

La UI (centro y consola), el costo oficial por modelo, alertas por correo al 80 %.
