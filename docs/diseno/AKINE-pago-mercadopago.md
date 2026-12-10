# AKINE — Precios y pago de la suscripción con Mercado Pago

- **Estado (27/11/2026):** implementado en el backend (migración `V62`, contrato `0.205.0`; renumerados dos veces al integrar `origin/main`: el 28/11, que trajo V56–V59 y 0.203.0, y el 30/11, cuando recepción tomó V60–V61 y 0.204.0). Ver §15 (decisiones al implementar). Falta la web y la prueba manual (`docs/qa/pago-mercadopago.md`).
- **Fecha:** 27/11/2026
- **Rama:** `akine-pago-mp` (worktree `wt-API-PAGO`); la web va en su rama espejo con el mismo nombre.
- **Base:** `main` en contrato **0.197.0**, última migración **V51**.
- **Números reservados (provisorios):** migración **`V62`**, contrato **0.205.0**. Hay ramas en vuelo que ya
  tomaron V52–V53/0.198.0 (`wt-API-TANDA`) y 0.199.0 (`wt-API-GCAL`): confirmar al rebasear.

## 1. Qué se quiere y por qué

El usuario quiere que **una persona compre AKINE sola, desde la web, con precios publicados y pagando por
Mercado Pago**, sin que la plataforma tenga que cobrar a mano.

Hoy no hay precios en ningún lado y el cobro lo carga la plataforma
(`POST /platform/organizations/{id}/cobros`, ver `AKINE-cobro-mensual.md`). Todo lo que viene después de
cobrar —`pagado_hasta`, avisos de 15/10/5/2/1 días, gracia de 3 días, sólo lectura, sin acceso— ya existe y
**no cambia**: el pago por Mercado Pago es otra forma de registrar el mismo cobro.

El usuario decidió el 27/11/2026 hacerlo en dos tramos:

- **Tramo A (este documento):** un centro que ya existe —en prueba o pagando— paga su suscripción desde
  Suscripción.
- **Tramo B (después, encima de A):** un visitante compra desde la landing y el centro se crea solo. Reabre
  la decisión del 18/11 ("los centros los crea sólo la plataforma"). Queda fuera de este documento salvo §12.

## 2. Objetivos, no objetivos y anti-objetivos

**Objetivos**

1. La plataforma carga y cambia precios desde su consola, con historia.
2. La landing muestra el total del armador con los precios vigentes.
3. El administrador del centro elige 1–12 meses, ve el total con el descuento, paga en Mercado Pago y vuelve.
4. Un pago aprobado extiende `pagado_hasta` solo, exactamente una vez.
5. La plataforma ve cada intento de pago y resuelve los que quedan a revisar.

**No objetivos (en esta etapa)**

- Débito automático mensual (Suscripciones/preapproval de Mercado Pago). Se monta después sobre lo mismo.
- Factura electrónica de AFIP. Mercado Pago da comprobante del pago; facturar es una etapa propia.
- Devoluciones desde AKINE: se hacen desde el panel de Mercado Pago.
- Prorrateo al cambiar de plan a mitad del período.
- Formulario de tarjeta dentro de AKINE (Bricks).

**Anti-objetivos (sería un fracaso aunque "ande")**

- Que un pago aprobado no extienda el acceso, o lo extienda dos veces.
- Que el monto lo decida el navegador.
- Que una notificación falsa o repetida registre un cobro.
- Que se cobre la plata y el centro quede sin acceso sin que nadie lo vea.

## 3. Enfoques considerados

1. **Checkout Pro con notificación (elegido).** El backend crea la preferencia con el monto calculado, el
   usuario paga en Mercado Pago y vuelve; la notificación (webhook) dispara la verificación contra la API de
   Mercado Pago y el registro del cobro. AKINE nunca ve datos de tarjeta, acepta todos los medios (incluido
   efectivo) y es el camino más chico.
2. **Bricks (formulario embebido).** No sale de AKINE, pero agrega pantalla, estados de error y manejo
   aparte del efectivo. No compensa para un pago mensual.
3. **Link de pago manual de la plataforma.** Casi sin código, pero sigue siendo cobro manual.

También se eligió **pago por período** (1–12 meses) sobre **débito automático**: encaja con `meses` y
`pagado_hasta` tal cual, acepta todos los medios y no duplica la fuente de verdad.

## 4. Precios

### 4.1 Estructura (decidida por el usuario)

```
mensual  = precio(plan) + precio(SEGUNDO_SERVICIO) si contrata los dos + precio(IA) si contrata IA
total    = mensual × meses × (1 − descuento(meses))
```

- El plan incluye **un** servicio (Kinesiología o Actividades); el segundo suma un precio fijo.
- Descuento por cantidad de meses, escalonado: se aplica el del mayor escalón ≤ meses
  (ej.: 3 → 5 %, 6 → 10 %, 12 → 15 %).
- Pesos argentinos, `NUMERIC(12,2)`, redondeo `HALF_UP` a centavos en el total. Nunca `double`.
- **Precios finales, IVA incluido** (decisión del usuario, 27/11): lo que carga la plataforma es lo que paga
  el centro, y la landing, Suscripción y Mercado Pago muestran ese número con el rótulo "IVA incluido".
  `total` del intento y del cobro es **bruto**. El día que se facture, el neto se calcula desde el bruto.
- Los números reales los carga el usuario desde la consola. La migración **no siembra precios**: sin precio
  vigente para lo contratado, el pago no se ofrece (ver §6.4).

### 4.2 Modelo

Tablas globales (sin `organization_id`, como el catálogo; ADR-0023), dueñas: `organization`.

| Tabla | Columnas | Notas |
|---|---|---|
| `precio` | `id`, `concepto` (`PLAN`, `SEGUNDO_SERVICIO`, `ADICIONAL`), `codigo` (código del plan, `null` para segundo servicio, `IA` para adicional), `monto_mensual NUMERIC(12,2) > 0`, `vigente_desde timestamptz`, `cargado_por`, `created_at` | Nunca se edita ni se borra una fila: cambiar un precio es insertar otra con `vigente_desde` nuevo. Vigente = la de mayor `vigente_desde ≤ ahora` por (`concepto`, `codigo`). Unique `NULLS NOT DISTINCT` (`concepto`, `codigo`, `vigente_desde`): `codigo` es nulo en `SEGUNDO_SERVICIO` y dos nulos no chocan en un unique común. |
| `descuento_por_meses` | `id`, `meses_desde 2..12`, `porcentaje NUMERIC(5,2) 0..50`, `vigente_desde`, `cargado_por` | Mismo patrón: el conjunto vigente es el de mayor `vigente_desde ≤ ahora`; se reemplaza la tabla entera de escalones en cada carga. |

Lo ya pagado no se mueve: el intento de pago congela el desglose (§5).

### 4.3 Servicio

`CotizadorDeSuscripcion` (en `organization.application`), puro sobre los precios vigentes:
`cotizar(plan, servicios, adicionales, meses, instante) → Cotizacion(mensual, subtotal, porcentajeDescuento,
descuento, total, desglose[])`. Lo usan la cotización pública de la landing, la del centro y la creación del
intento. Falla con `PrecioNoDefinidoException` si falta algún precio.

## 5. Intento de pago

Tabla `intento_de_pago` (dueña `organization`, con `organization_id`):

| Columna | Qué |
|---|---|
| `organization_id`, `subscription_id` | FK |
| `plan_code`, `servicios`, `adicionales` | foto de la contratación al crear el intento |
| `meses`, `monto_mensual`, `porcentaje_descuento`, `total`, `moneda` (`ARS`) | la cotización congelada |
| `estado` | `CREADO`, `PENDIENTE`, `APROBADO`, `RECHAZADO`, `VENCIDO`, `A_REVISAR`, `DEVUELTO` |
| `motivo_revision` (200) | por qué quedó a revisar |
| `preferencia_id` | id de la preferencia de Mercado Pago |
| `pago_mp_id` | id del pago de Mercado Pago; **unique parcial donde no es nulo** |
| `estado_mp`, `detalle_estado_mp` | lo último que dijo Mercado Pago, para soporte |
| `cobro_id` | FK a `subscription_cobro` cuando se registró |
| `creado_por`, `created_at`, `expira_en`, `resuelto_en`, `version`, `updated_at` | |

- `external_reference` de la preferencia = `id` del intento (UUID público del intento, no el `Long`).
- **Estados:**
  - `CREADO` → al crear la preferencia.
  - `PENDIENTE` → Mercado Pago informa `pending`/`in_process` (efectivo sin acreditar, revisión de MP).
  - `APROBADO` → informa `approved`, montos coinciden y el cobro se registró. Terminal salvo `DEVUELTO`.
  - `RECHAZADO` → `rejected`/`cancelled`. Terminal: se reintenta con un intento nuevo (corregido en §15.1: un pago aprobado o pendiente posterior sobre el mismo intento sí se procesa).
  - `VENCIDO` → `CREADO` sin novedades pasado `expira_en` (la preferencia vence a las 48 h; el efectivo en
    `PENDIENTE` no vence en AKINE: manda Mercado Pago). Se calcula al leer, igual que el estado de la
    suscripción; no hay tarea.
  - `A_REVISAR` → aprobado en Mercado Pago pero no se pudo registrar el cobro (§6.3).
  - `DEVUELTO` → `refunded`/`charged_back` después de aprobado.
- Un centro puede tener varios intentos abiertos (abrió dos pestañas). Si se pagan los dos, se registran los
  dos: cada cobro suma sus meses desde `max(pagado_hasta, ahora)`, que es la regla vigente.

`subscription_cobro` suma `origen` (`MANUAL` | `MERCADO_PAGO`, default `MANUAL`), `total NUMERIC(12,2) null`
e `intento_id null`. `registrado_por` en un cobro de Mercado Pago es `creado_por` del intento.

## 6. Flujo con Mercado Pago

### 6.1 Crear el pago

`POST /api/v1/organizations/{orgId}/subscription/pagos` (`tenant:update`), cuerpo `{ meses: 1..12 }`, idempotente por
`Idempotency-Key`.

1. Lee la contratación actual y cotiza (§4.3). El cliente no manda montos.
2. Crea el intento en `CREADO`.
3. Crea la preferencia en Mercado Pago (`POST /checkout/preferences`): un ítem
   "AKINE — <plan> — <meses> mes(es)" con el total, `external_reference`, `notification_url`,
   `back_urls` (éxito/pendiente/fallo a `/organizacion/suscripcion?pago=<id>`), `auto_return=approved`,
   `expiration_date_to` = `expira_en`, `payer.email` del administrador.
4. Responde `{ intentoId, initPoint }`. El frontend redirige a `initPoint`.

Si la creación de la preferencia falla, el intento queda `RECHAZADO` con `detalle_estado_mp` y responde
`502` `pago-no-disponible`.

### 6.2 Notificación

`POST /api/v1/public/mercadopago/notificaciones`, sin autenticación, fuera del contexto de tenant.

1. **Firma:** valida `x-signature` (`ts=…,v1=…`) con HMAC-SHA256 del manifiesto
   `id:<data.id>;request-id:<x-request-id>;ts:<ts>;` y el secreto del webhook. HMAC que no coincide → `401` y nada
   más; HMAC correcto con `ts` de más de 5 minutos se trata como sin firma (los reintentos de §15.2 conservan el
   `ts` original). Comparación en tiempo constante. **Sin cabecera de firma**
   se procesa igual, con log de advertencia: la seguridad real es el paso 3 (nunca se usa el cuerpo, se
   vuelve a consultar el pago con el access token), así que una notificación falsa sólo provoca una consulta.
   **A verificar con credenciales de prueba al empezar:** que las notificaciones de la `notification_url`
   de la preferencia traen `x-signature`. Si no la traen, el paso 1 queda como defensa opcional y el diseño
   no cambia.
   **Verificado el 10/12/2026:** los avisos `MercadoPago WebHook v1.0` (`?data.id=…&type=payment`) traen
   `x-signature` y validan. Los `MercadoPago Feed v2.0` (IPN, `?id=…&topic=…`) también traen `x-signature`, pero
   no validan con este manifiesto y reciben `401`; no hacen falta. Llegan desde servidores en EE. UU.: un WAF o
   filtro por país delante tiene que dejar pasar el `POST` a esta ruta. Detalle en
   [`../operaciones/mercadopago-notificaciones.md`](../operaciones/mercadopago-notificaciones.md).
2. **Sólo `type=payment`.** Lo demás → `200` y se ignora.
3. **No se le cree al cuerpo:** consulta `GET /v1/payments/{id}` con el access token y usa esa respuesta.
4. Busca el intento por `external_reference`. Inexistente → `200`, log de advertencia.
5. Procesa según `status` (§5), **idempotente**: con lock del intento (`SELECT … FOR UPDATE`) y en
   `READ_COMMITTED`; si ya está `APROBADO` con el mismo `pago_mp_id`, no hace nada.
6. En `approved` verifica `transaction_amount == total` y `currency_id == ARS`; si no coinciden →
   `A_REVISAR`. Si coinciden, **toma la suscripción con su lock y mira su estado antes de registrar**:
   `SUSPENDIDA`/`CANCELADA` guardada → `A_REVISAR`. Sólo si admite el cobro llama a
   `CobroDeSuscripcionService.registrarPorPago(...)` en la misma transacción y pasa a `APROBADO` con
   `cobro_id`. No se usa el `CobroNoAdmitidoException` como control de flujo: una excepción de runtime que
   cruza el proxy `@Transactional` marca la transacción para rollback y guardar `A_REVISAR` después termina
   en `UnexpectedRollbackException` (trampa ya pagada en este proyecto).
   Un segundo pago aprobado con otro `pago_mp_id` sobre un intento ya cerrado no lo cambia (§15.3).
7. Responde `200` siempre que la notificación fue auténtica, aunque haya quedado a revisar. Un error
   inesperado responde `500` para que Mercado Pago reintente (reintenta con backoff; ver §15.2: no pasa a `A_REVISAR`).

### 6.3 Cuándo queda a revisar

- Monto o moneda distintos de lo cotizado.
- La suscripción está `SUSPENDIDA` o `CANCELADA` guardada (el registro manual da 409 ahí): la plata entró y
  la plataforma decide.
- Cualquier otro rechazo del registro del cobro.

Al quedar `A_REVISAR` (o `DEVUELTO`; el correo sale después del commit y no rompe el pago, §15.6), `organization` publica un evento nuevo en `organization.spi`
(`PagoARevisar`) y un listener en `identity` encola el correo a los administradores de plataforma con un
`NotificationType` nuevo, igual que `AvisosDeCobro` y `AvisosDePruebaGratis`. `organization` no depende de
`notification` (cerraría un ciclo); la arista `identity → organization.spi` ya existe.

La bandeja (§8) permite **registrar el cobro igual** (reusa el registro manual con `intento_id`) o **marcar
resuelto sin cobro** (con nota; la devolución se hace en Mercado Pago). Registrar igual respeta la regla
vigente del cobro manual: si la suscripción sigue `SUSPENDIDA`/`CANCELADA` guardada, la plataforma primero la
reactiva por la vía de siempre y después registra. (Decisión de diseño: no se abre una excepción a esa regla.)

### 6.4 Retorno del usuario

`back_urls` llevan a Suscripción con `?pago=<intentoId>`. La pantalla consulta
`GET /api/v1/organizations/{orgId}/subscription/pagos/{intentoId}` y muestra el estado real del intento (no el `status` de la
URL, que se puede editar). Si la notificación todavía no llegó, la pantalla consulta cada pocos segundos
hasta un minuto y además el backend, al recibir esta lectura con el intento en `CREADO`, puede consultar el
pago a Mercado Pago por `external_reference` (búsqueda `GET /v1/payments/search`) y procesarlo por el mismo
camino del §6.2. Así no depende de que la notificación llegue.

### 6.5 Devoluciones y contracargos

`refunded` o `charged_back` sobre un intento `APROBADO` → `DEVUELTO` y correo a la plataforma. **No se
revierte `pagado_hasta` automáticamente** (decisión de diseño: quitar acceso es una decisión de la
plataforma, con el historial a la vista).

## 7. Quién puede pagar y desde dónde

- Permiso `tenant:update` (el administrador del centro), como el pedido de cambio de plan.
- Desde **Suscripción** y desde el botón **Pagar** de la franja de "por vencer / en gracia / sólo lectura".
- Las rutas van bajo `/api/v1/organizations/{orgId}/subscription/…`: es el único prefijo que
  `TenantContextFilter` deja escribir con el centro en sólo lectura. Otra ruta daría 409
  `subscription-suspended` justo a quien más necesita pagar.
- **No se crea un intento** con la suscripción `SUSPENDIDA` o `CANCELADA` guardada (suspensión manual de la
  plataforma): 409 `pago-no-admitido` y la pantalla dice "comunicate con AKINE". Así la plata no entra a un
  centro que la plataforma frenó a propósito. (Decisión de diseño.)
- **Sin acceso (`SIN_ACCESO`):** hoy el contexto se rechaza y el centro aparece en el selector sin poder
  elegirse. Para que pueda pagar, el selector muestra **Pagar** al administrador de ese centro y las tres
  operaciones de pago (cotizar, crear, ver intento) aceptan ese único caso: centro en `SIN_ACCESO`, cuenta
  con `tenant:update` en él, sin abrir el resto del contexto.
- Prueba (`PRUEBA`): se puede pagar antes de que venza y **los días de prueba que quedan se conservan**
  (decisión del usuario, 27/11): el período pagado arranca en `max(pagado_hasta, prueba_hasta, ahora)`, no
  en `ahora`. La suscripción pasa a `ACTIVA` en el acto (transición existente), con `pagado_hasta` =
  fin de la prueba + meses. Hoy `SubscriptionCobro.periodo` arranca en `max(pagado_hasta, ahora)` y en
  `PRUEBA` `pagado_hasta` es nulo: se cambia ahí, así que **vale también para el cobro manual** de la
  plataforma (una sola regla para los dos orígenes; decisión de diseño).

## 8. Pantallas

**Plataforma**

- **Precios** (`/plataforma/precios`, sección Catálogo o propia): tabla de precios vigentes por plan,
  segundo servicio e IA, y escalones de descuento; "Cambiar precios" carga una tanda nueva con fecha de
  vigencia (por defecto ya). Historial de cambios debajo.
- **Pagos** (`/plataforma/pagos`): todos los intentos con buscador, filtro por estado y contador de
  `A_REVISAR` en la barra lateral, como cambios de plan. Acciones sobre `A_REVISAR` (§6.3).
- **Centros y suscripciones:** el historial de cobros muestra el origen y el total.

**Centro**

- **Suscripción:** bloque "Pagar" con selector de meses (1, 3, 6, 12 y libre 1–12), desglose (plan,
  segundo servicio, IA, descuento, total) y botón **Pagar con Mercado Pago**; estado del último intento
  (pendiente de acreditación, rechazado con "reintentar", aprobado con el período). Historial de pagos.
  Sin precios cargados: "El pago en línea no está disponible; comunicate con AKINE".
- **Franjas** de vencimiento: botón **Pagar** que lleva a Suscripción.
- **Selector de contexto:** **Pagar** en un centro sin acceso (§7).

**Landing**

- El armador muestra el precio mensual y el total con descuento usando
  `GET /api/v1/public/precios` (precios y escalones vigentes, sin autenticación, cacheable). Sin precios
  cargados, el armador se ve como hoy.

## 9. Configuración y seguridad

- `akine.pago.mercadopago.enabled` (**apagado por defecto**): apagado, las operaciones de pago responden
  `404`, la notificación responde `404` y la pantalla no muestra el bloque de pago. Los precios y la
  cotización funcionan igual (la landing puede mostrar precios sin pago en línea).
- Credenciales por entorno, nunca en el repo ni en `application*.yml`:
  `AKINE_MP_ACCESS_TOKEN`, `AKINE_MP_WEBHOOK_SECRET`, `AKINE_MP_NOTIFICATION_URL` (URL pública con HTTPS),
  `AKINE_PUBLIC_WEB_URL` (para `back_urls`).
- Cliente HTTP con `RestClient` de Spring y timeouts (conexión 5 s, lectura 10 s), sin el SDK oficial
  (menos dependencias, Boot 4). Adaptador detrás de un puerto `PasarelaDePago` en
  `organization.application`, implementado en `organization.infrastructure.mercadopago`.
- El access token y el secreto no se loguean; los cuerpos de Mercado Pago se loguean sin datos del pagador.
- La notificación pública entra en el límite por IP existente y en la lista de rutas públicas de seguridad.
- Auditoría: cambio de precios, creación de intento, aprobación, a revisar, resolución manual, devolución.

## 10. Contrato (aditivo, 0.205.0)

- Público: `GET /public/precios`, `POST /public/mercadopago/notificaciones` (marcada interna en la doc).
- Centro, bajo `/organizations/{orgId}`: `GET /subscription/cotizacion?meses=`, `POST /subscription/pagos`,
  `GET /subscription/pagos`, `GET /subscription/pagos/{intentoId}`.
- Plataforma: `GET/POST /platform/precios`, `GET /platform/precios/historial`,
  `GET /platform/pagos?estado=&q=`, `POST /platform/pagos/{intentoId}/registrar-cobro`,
  `POST /platform/pagos/{intentoId}/resolver`.
- `CobroView` suma `origen`, `total`, `intentoId`.
- `problemType` nuevos: `precio-no-definido` (409), `pago-no-disponible` (502), `pago-no-admitido` (409).

## 11. Pruebas

- Unitarias del cotizador (escalones, redondeo, faltantes), de la validación de firma y de la máquina de
  estados del intento.
- ITs con Mercado Pago simulado (servidor HTTP falso en el contexto de test): aprobado, pendiente →
  aprobado, rechazado, notificación repetida, notificación con firma inválida, monto distinto, suscripción
  suspendida, devolución, dos notificaciones concurrentes del mismo pago (un solo cobro).
- Prueba manual con credenciales y usuarios de prueba de Mercado Pago y un túnel HTTPS hacia el backend
  local; guía en `docs/qa/`.
- Según la preferencia vigente, **las suites las corre el CI**; en local sólo lo que toca el cambio.

## 12. Tramo B (sólo para no cerrarle la puerta)

Comprar desde la landing reusaría el cotizador, la pasarela y el intento: la diferencia es que el intento
nace sin organización (con los datos del formulario de prueba) y la aprobación del pago dispara el alta de
centro de la plataforma con invitación al dueño. Por eso `intento_de_pago.organization_id` y
`subscription_id` deben poder ser nulos **en B**, no en A. Se diseña aparte.

## 13. Design challenge

1. **Ownership.** `precio`, `descuento_por_meses` e `intento_de_pago` son de `organization`, igual que
   `plan`, `subscription` y `subscription_cobro`. Ningún otro módulo las toca.
2. **Ciclos.** Precios, intento y pasarela viven en `organization`. El correo a la plataforma sale de un
   listener en `identity` sobre un evento nuevo de `organization.spi`, como los avisos del cobro mensual:
   la arista `identity → organization.spi` ya existe, no se agrega ninguna.
3. **Tenant.** `intento_de_pago` lleva `organization_id`. `precio` y `descuento_por_meses` son globales por
   naturaleza (los fija la plataforma para todos), como `plan` (ADR-0023). `pago_mp_id` es unique global a
   propósito: el id de Mercado Pago es único en su sistema y un mismo pago no puede acreditar a dos centros.
4. **Reglas maestras.** El cobro de la suscripción **no es** el `Cobro` de `billing` (deuda del paciente,
   caja): no se reusa nada de `billing`. Precio ≠ intento ≠ cobro: tres cosas.
5. **Baja lógica.** Precios y descuentos son de sólo inserción; intentos y cobros nunca se borran.
6. **Contrato.** Aditivo: operaciones y campos nuevos, `origen` con default `MANUAL`.
7. **Ruta crítica.** Se apoya en cobro mensual (V45), contratación (V44) y pedido de plan (V50), todos en
   `main`.
8. **El caso que rompe el diseño.** El usuario vuelve de Mercado Pago, su pantalla consulta el intento (que
   dispara la búsqueda del §6.4) **al mismo tiempo** que llegan dos notificaciones repetidas del mismo pago:
   tres caminos quieren registrar el cobro. Lo resuelve el `SELECT … FOR UPDATE` del intento en
   `READ_COMMITTED` dentro de un único método de procesamiento: el primero registra y pasa a `APROBADO`, los
   otros dos releen `APROBADO` con el mismo `pago_mp_id` y no hacen nada; el unique de `pago_mp_id` es la
   red de seguridad. Segundo caso adverso: la plataforma suspende el centro a mano mientras el
   administrador paga → `A_REVISAR` con aviso, la plata nunca queda "perdida" en silencio.

## 14. Lo que queda al implementador

- Nombres de clases y paquetes dentro de `organization`, y si la notificación vive en un controller propio.
- Orden exacto de commits (sugerido: precios + cotizador + consola; intento + pasarela + notificación;
  pantallas del centro; landing).
- Textos de pantallas y del correo a la plataforma.
- El intervalo de consulta del retorno (§6.4).

## 15. Decisiones tomadas durante la implementación (27/11/2026)

1. **Un pago aprobado o pendiente que llega para un intento `RECHAZADO` se procesa.** Una tarjeta rechazada y
   luego reintentada sobre la misma preferencia es el caso normal, así que `RECHAZADO` no es terminal para
   pagos de Mercado Pago. Sólo se ignora el mismo `pagoMpId` que la plataforma ya resolvió sin cobro.
2. **Un error inesperado al registrar el cobro responde 500**, para que Mercado Pago reintente. No pasa a
   `A_REVISAR`.
3. **Un segundo pago aprobado (otro `pagoMpId`) sobre un intento ya `APROBADO`, `A_REVISAR` o `DEVUELTO`** deja
   el intento intacto, escribe una auditoría `PAGO_A_REVISAR` y avisa por email a la plataforma, sin repetir
   el aviso para el mismo `pagoMpId`.
4. **Centro `SIN_ACCESO`:** un administrador con `tenant:update` puede elegir ese contexto y refrescarlo; ese
   contexto sólo llega a las cuatro rutas de pago; `/me/contexts` lo marca `sinAcceso: true` y la web muestra el
   modo «sólo pago».
5. **La carga de precios** se serializa (advisory lock), tiene que estar completa (todos los planes activos,
   segundo servicio e IA) y no puede ser retroactiva (más de un minuto en el pasado).
6. **El email a la plataforma sale después del commit** y nunca rompe el procesamiento del pago.
7. **El nombre de auditoría es `PAGO_INTENTO_CREADO`** (no `PAGO_INICIADO`).

## 16. Ajuste del 28/11/2026: precios en dólares, matriz por plan y servicios, IA en todos los planes

Decisiones del usuario (28/11/2026), con la matriz de precios que pasó. **Reemplazan §4.1 y §4.2** donde
choquen:

1. **Los precios se fijan en dólares** y se cobran en pesos (Mercado Pago Argentina cobra sólo en ARS) con un
   **tipo de cambio que carga la plataforma**.
2. **Un precio por plan y por combinación de servicios** (no un recargo por el segundo servicio):

   | US$ por mes, IVA incluido | Inicial (1 sede, 2 prof.) | Consultorio (3 sedes, 6 prof.) | Centro (sin tope) |
   |---|---|---|---|
   | Actividades y clases | 10 | 30 | 60 |
   | Kinesiología y rehabilitación | 15 | 50 | 100 |
   | Ambos servicios | 20 | 65 | 120 |
   | Inteligencia artificial (adicional) | +15 | +15 | +15 |

3. **La IA es un adicional de US$ 15 en todos los planes** (la matriz original la excluía de Inicial e
   incluía con tope en Centro; el usuario lo simplificó).
4. Los planes se muestran como **Inicial / Consultorio / Centro** (códigos `BASE` / `CRECIMIENTO` / `RED`
   sin cambio; sólo cambia `plan.name`).
5. **Tope de pacientes activos** (perfil de paciente vigente, `MAX_PACIENTES`): Inicial 20, Consultorio 60, Centro
   sin tope; se aplica al activar un perfil (409 `plan-limit-exceeded`) y cuenta como exceso al bajar de plan.

### 16.1 Modelo (V62, que no se publicó todavía, se edita)

- `precio`: `concepto` pasa a `PLAN` | `ADICIONAL`. Para `PLAN`, `codigo` = código del plan y columna nueva
  `servicios` (`ACTIVIDADES` | `KINESIOLOGIA` | `AMBOS`, obligatoria sólo en `PLAN`); para `ADICIONAL`,
  `codigo` = `IA` y `servicios` nulo. `monto_mensual` está **en US$**. Se borra el concepto `SEGUNDO_SERVICIO`.
  Unique `NULLS NOT DISTINCT (concepto, codigo, servicios, vigente_desde)`.
- Tabla nueva **`tipo_de_cambio`** (global, sólo inserción): `ars_por_usd NUMERIC(12,2) > 0`,
  `vigente_desde`, `cargado_por`. Se carga **aparte** de los precios (cambia más seguido). Vigente = el de
  mayor `vigente_desde ≤ ahora`. Sin tipo de cambio vigente no se cotiza en pesos (409 `precio-no-definido`).
- `descuento_por_meses` sin cambios (puede quedar vacío → 0 %).
- `plan.name`: `Inicial`, `Consultorio`, `Centro`.
- `intento_de_pago` congela `monto_mensual_usd`, `total_usd`, `ars_por_usd` y `total` (**ARS** =
  `total_usd × ars_por_usd`, `HALF_UP` a centavos). La preferencia y la verificación del monto siguen en ARS.
- `subscription_cobro` suma `total_usd` (el `total` sigue siendo lo cobrado en ARS).

### 16.2 Cotización

`mensual_usd = precio(PLAN, plan, combinación) + (IA ? precio(ADICIONAL, IA) : 0)`;
`total_usd = mensual_usd × meses × (1 − pct/100)` (escalón como antes); `total_ars = total_usd × tc`.
La respuesta trae los montos en US$, el tipo de cambio, el total en ARS y su fecha.

### 16.3 Pantallas

- **Plataforma → Precios** se rehace con la forma de la matriz (patrones de tabla de `DESIGN.md`):
  filas Actividades / Kinesiología / Ambos / Inteligencia artificial, columnas Inicial / Consultorio /
  Centro, celdas con el vigente y el campo nuevo; descuentos por meses debajo; una tarjeta aparte
  **Tipo de cambio** (vigente, cargar nuevo, historial). Historial de tandas debajo.
- **Landing:** la matriz en US$ con "IVA incluido" y la nota "Se paga en pesos al tipo de cambio del día";
  el armador muestra US$ por mes y, si hay tipo de cambio, "≈ $ … por mes".
- **Suscripción del centro:** desglose en US$ y **total a pagar en pesos** con el tipo de cambio y su fecha.

### 16.4 Decisiones de diseño (del agente, corregibles)

- Tipo de cambio cargado aparte de los precios, con su propio historial.
- El tipo de cambio se congela en el intento: si cambia mientras el centro está en Mercado Pago, se cobra
  lo cotizado.
- Se carga la matriz del usuario como tanda inicial **en la base de prueba**, no en la migración (los
  precios siguen sin sembrarse en producción).
- **Pago en una sola cuota** (`payment_methods.installments = 1` en la preferencia): las cuotas sin interés
  las paga el vendedor y se comerían el descuento por meses.
- Topes de carga: precio mensual hasta **US$ 4.000** y tipo de cambio hasta **100.000 pesos por dólar**, para
  que plan + IA por 12 meses al tipo máximo entre en el `NUMERIC(12,2)` del total en pesos.
