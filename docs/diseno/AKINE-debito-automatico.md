# AKINE — Débito automático de la suscripción con Mercado Pago

- **Estado (01/12/2026):** backend implementado (V68, contrato 0.211.0); la web en su rama espejo.
- **Rama:** `akine-debito-automatico` (worktree `wt-API-DEBITO`); la web va en su rama espejo con el mismo nombre.
- **Base:** `main` `4e9fe8be`, contrato **0.210.0**, última migración **V67**.
- **Números:** migración **`V68`**, contrato **`0.211.0`**. Nacieron `V71`/`0.212.0` y se renumeraron el 02/12 al entrar
  antes que la tanda de plataforma (api #247), que pasa a `V69`–`V71` y `0.212.0` al rebasear (decisión del usuario).

## 1. Qué se quiere y por qué

El usuario quiere que **el centro le pague a AKINE de forma automática todos los meses**: el administrador
activa el débito una vez y Mercado Pago cobra cada mes, sin que nadie tenga que entrar. El objetivo (deducido,
el usuario no lo negó) es que un centro no caiga en gracia ni en solo lectura por olvidarse de pagar.

Alcance decidido por el usuario: **solo el centro pagándole a AKINE**. El paciente pagándole al centro queda
afuera.

Hoy (`AKINE-pago-mercadopago.md`, api #235) el centro paga por período (1–12 meses) con Checkout Pro, y cada
pago aprobado registra un cobro (`subscription_cobro`) que extiende `pagado_hasta`. El débito automático ya
figuraba como no objetivo de ese diseño ("se monta después sobre lo mismo"). Todo lo que pasa después de cobrar
—avisos de 15/10/5/2/1 días, gracia de 3 días, solo lectura, sin acceso (`AKINE-cobro-mensual.md`)— **no
cambia**, salvo una excepción decidida por el usuario el 01/12: **con un débito `AUTORIZADO` no se mandan los
avisos de "por vencer" (15/10/5/2/1 días) ni se muestra la franja de "por vencer"**. Si el cobro falla y la
suscripción vence, los avisos de vencida, gracia, solo lectura y cierre salen como siempre, además del de cobro
rechazado. `situacionDeCobro` sigue diciendo `POR_VENCER`; la que decide si mostrarlo es la web, mirando
`debitoAutomatico`. El job de avisos consulta si hay débito autorizado antes de encolar uno de "por vencer".

## 2. Objetivos, no objetivos y anti-objetivos

**Objetivos**

1. El administrador del centro activa el débito automático desde Suscripción, autoriza en Mercado Pago y vuelve.
2. Cada cobro mensual aprobado extiende `pagado_hasta` un mes, exactamente una vez.
3. **El monto se actualiza solo** (decisión del usuario, opción A): si cambian el tipo de cambio, un precio o la
   contratación del centro, el débito pasa a cobrar el monto nuevo desde el próximo cobro.
4. El centro ve el estado de su débito y lo puede cancelar cuando quiera. La plataforma ve qué centros lo tienen.
5. Si un cobro se rechaza, o Mercado Pago cancela la suscripción, los administradores reciben un aviso. El
   acceso sigue la línea de siempre.

**No objetivos**

- Paciente pagándole al centro (otra etapa; requiere que cada centro conecte su cuenta de Mercado Pago).
- Descuento por cantidad de meses en el débito: siempre se cobra 1 mes al precio mensual.
- Cobrar con el débito los cargos de ajuste de la tanda (`cargo_de_suscripcion`): siguen siendo manuales.
- Prorrateo, factura electrónica, devoluciones desde AKINE (se hacen desde el panel de Mercado Pago, como hoy).
- Formulario de tarjeta dentro de AKINE.

**Anti-objetivos (sería un fracaso aunque "ande")**

- Que un cobro aprobado no extienda el acceso, o lo extienda dos veces.
- Que el centro pague dos veces el mismo mes (débito y pago manual).
- Que el monto del débito quede viejo sin que nadie lo vea.
- Que una notificación falsa o repetida registre un cobro.
- Que Mercado Pago deje de cobrar (rechazos, cancelación) y nadie se entere.

## 3. Enfoques considerados

1. **Una suscripción de Mercado Pago (`/preapproval`) por centro, sin plan asociado (elegido por el usuario).**
   El backend la crea con el monto mensual cotizado en pesos. El centro la autoriza en la página de Mercado Pago
   (`init_point`). Cada cobro llega por webhook. El monto se cambia con `PUT /preapproval/{id}`. AKINE nunca ve
   datos de tarjeta.
2. **Planes de suscripción de Mercado Pago (`/preapproval_plan`), uno por combinación.** Descartado: hay muchas
   combinaciones de plan, servicios e IA, y cambiar el monto de un plan no se propaga a las suscripciones que ya
   existen. Termina siendo el enfoque 1 con más piezas.
3. **Tarjeta guardada y cobro propio de AKINE cada mes.** Descartado: obliga a meter el formulario de tarjeta y a
   resolver la validación del banco en cada cobro. Mucho más trabajo y riesgo.

## 4. Modelo

### 4.1 Tabla `debito_automatico` (dueña `organization`, con `organization_id`)

| Columna | Qué |
|---|---|
| `id`, `referencia uuid` | La referencia es pública y va en `external_reference` de la suscripción de Mercado Pago |
| `organization_id`, `subscription_id` | FK |
| `estado` | `PENDIENTE` (creada, sin autorizar), `AUTORIZADO`, `PAUSADO`, `CANCELADO` |
| `preapproval_id` | id de Mercado Pago; unique parcial donde no es nulo |
| `email_pagador` (254) | Lo que se le mandó a Mercado Pago |
| `monto_ars NUMERIC(12,2)` | Monto mensual que Mercado Pago tiene fijado hoy (lo último que confirmó) |
| `monto_usd NUMERIC(12,2)`, `tipo_de_cambio_id` | De dónde salió `monto_ars` |
| `monto_pendiente_ars NUMERIC(12,2)` | Monto nuevo calculado que todavía no se pudo fijar en Mercado Pago; nulo si está al día |
| `estado_mp`, `motivo_cancelacion` (200) | Lo último que dijo Mercado Pago y por qué terminó (centro, plataforma o Mercado Pago) |
| `creado_por`, `created_at`, `autorizado_en`, `cancelado_en`, `cancelado_por`, `version`, `updated_at` | |

- **A lo sumo un débito vivo por centro:** unique parcial (`organization_id`) donde
  `estado IN ('PENDIENTE','AUTORIZADO','PAUSADO')`.
- Baja lógica: un débito cancelado queda como historia y no se borra.
- `PENDIENTE` vence: si en 24 h no se autorizó, pasa a `CANCELADO` (motivo "no autorizado") y se cancela en Mercado
  Pago. Así se puede volver a intentar.

### 4.2 Historial de montos `debito_automatico_monto`

`id`, `organization_id`, `debito_id`, `monto_ars`, `monto_usd`, `tipo_de_cambio_id`, `fijado_en`. Una fila cada vez
que Mercado Pago confirma un monto. Sirve para validar los cobros (§6.3) y para mostrar los cambios.

### 4.3 Cada cobro es un intento de pago

Cada cobro mensual se registra como una fila de `intento_de_pago` con `meses = 1`, `total` = lo cobrado y una
columna nueva `debito_id` (FK nullable). Así se reusan el unique de `pago_mp_id` (un pago no se registra dos
veces), la bandeja de intentos de la plataforma, `A_REVISAR`, `DEVUELTO` y `registrarPorPago`. El cobro queda en
`subscription_cobro` con un origen nuevo **`DEBITO_AUTOMATICO`**. El Registro de pagos de la tanda lo muestra
como un origen más.

## 5. Flujos

### 5.1 Activar

`POST /api/v1/organizations/{orgId}/subscription/debito-automatico` (`ORG_ADMIN`, como el pago de hoy), cuerpo
`{ "emailPagador": string }`, con `Idempotency-Key`.

1. Se rechaza con 409 si ya hay un débito vivo (`debito-automatico-ya-activo`), si la suscripción está SUSPENDIDA o
   CANCELADA guardada, o si falta algún precio o tipo de cambio vigente (`precio-no-definido`, el mismo de hoy).
2. Se cotiza 1 mes de la contratación actual con `PrecioService.cotizarContratacion(org, 1)`.
3. Se crea la suscripción en Mercado Pago: `reason` "AKINE — <plan> — mensual", `external_reference` = referencia,
   `payer_email`, `auto_recurring` con `frequency 1`, `frequency_type months`, `transaction_amount` = monto en ARS,
   `currency_id ARS` y `start_date` según §5.2. También `back_url` = Suscripción con `?debito=<referencia>` y
   `status pending`.
4. Se guarda `PENDIENTE` y se responde `init_point`. El navegador redirige.

El correo del pagador viene precargado con el del administrador y es editable. La pantalla avisa que tiene que ser
el de su cuenta de Mercado Pago.

### 5.2 Cuándo se cobra por primera vez

- Período pagado vigente (`pagado_hasta` futuro): el primer cobro es en `pagado_hasta`. No se paga dos veces.
- En prueba gratis vigente: al vencer la prueba.
- Vencida, en gracia o en solo lectura, o sin control de cobro: ahora.

Después, Mercado Pago cobra mensualmente desde esa fecha. Cada cobro extiende con la regla de siempre
(`desde = max(pagado_hasta, ahora)`, más un mes calendario en la zona del centro). Un cobro puntual mantiene el
ciclo y uno que llega tarde por reintentos lo reinicia.

### 5.3 Autorización

Mercado Pago avisa con un webhook `subscription_preapproval`. El backend consulta `GET /preapproval/{id}` y busca
el débito por `external_reference`:

- `authorized` → `AUTORIZADO`, `autorizado_en`, primera fila de `debito_automatico_monto`, auditoría
  `DEBITO_AUTOMATICO_AUTORIZADO`.
- `paused` → `PAUSADO`. `cancelled` → `CANCELADO` con motivo "Mercado Pago" y aviso a los administradores
  (correo `DEBITO_AUTOMATICO_CANCELADO`).

Al volver a Suscripción con `?debito=`, la pantalla consulta el estado. Si sigue `PENDIENTE`, el backend consulta
a Mercado Pago en el momento (igual que hoy con `?pago=`), por si el webhook todavía no llegó.

### 5.4 Cobro mensual

Mercado Pago avisa con un webhook `subscription_authorized_payment`. El backend consulta el cobro autorizado
(`GET /authorized_payments/{id}`), que trae el `preapproval_id`, el monto y el pago asociado con su estado:

- **Aprobado:** se crea el intento de pago (`meses = 1`, `debito_id`, `pago_mp_id`) y se registra el cobro con
  `registrarPorPago` en la misma transacción, salvo que el monto no sea válido (§6.3), en cuyo caso queda
  `A_REVISAR`. Idempotente por `pago_mp_id`.
- **Rechazado:** no se registra cobro. Se audita y se avisa a los administradores
  (`DEBITO_AUTOMATICO_RECHAZADO`): "Mercado Pago no pudo cobrar; revisá tu medio de pago". Un solo aviso por
  cobro autorizado. Mercado Pago reintenta por su cuenta y, si sigue fallando, puede cancelar la suscripción
  (§5.3).
- Si el pago se devuelve después desde el panel de Mercado Pago, se aplica el camino `DEVUELTO` que ya existe.

También llega el webhook `payment` de ese pago. El procesador actual lo ignora sin error porque su
`external_reference` no es un intento conocido. Si en el sandbox resulta que no trae esa referencia, igual se
ignora: el registro sale del camino de `authorized_payments`.

### 5.5 Monto que se actualiza solo

Un proceso programado (cada hora, `@Scheduled` como `VencimientoDePasesWorker`) recorre los débitos `AUTORIZADO` y
`PAUSADO`:

1. Cotiza 1 mes de la contratación vigente en ese instante. Así toma tipos de cambio y precios con
   `vigente_desde` futuro cuando entran en vigencia, y también los cambios programados de contratación de la
   tanda cuando se aplican.
2. Si el resultado difiere de `monto_ars`, hace `PUT /preapproval/{id}` con el monto nuevo. Si Mercado Pago lo
   confirma, actualiza `monto_ars`, inserta una fila de historial, borra `monto_pendiente_ars` y audita
   `DEBITO_AUTOMATICO_MONTO_CAMBIADO`. Si falla, guarda `monto_pendiente_ars` y reintenta en la próxima vuelta.
3. Si un débito lleva más de 24 h con monto pendiente, sale en la consola de plataforma como problema.
4. Si falta un precio o tipo de cambio vigente, no se toca el monto y se marca como problema.

Además, al cargar un tipo de cambio o precios vigentes ya, o al cambiar la contratación con efecto inmediato, se
dispara una vuelta para ese centro (o para todos), así no se espera la hora.

Mercado Pago le avisa al pagador del cambio de monto. AKINE no manda un correo propio, solo lo muestra en
Suscripción ("El débito pasa a $ X desde el próximo cobro").

### 5.6 Cancelar

- El centro: `DELETE /api/v1/organizations/{orgId}/subscription/debito-automatico` → `PUT /preapproval/{id}`
  `status cancelled`. Queda `CANCELADO`, motivo "centro". Lo ya pagado se mantiene.
- La plataforma: la misma acción desde la ficha del centro en la consola (`PLATFORM_ADMIN`), motivo "plataforma".
- Si Mercado Pago no responde, 503 y nada cambia del lado de AKINE.
- Cuando la plataforma suspende o cancela el centro (estado guardado SUSPENDIDA o CANCELADA), el débito se
  cancela también. **Decisión de diseño:** la suspensión no se bloquea si Mercado Pago no responde. El débito
  queda marcado `cancelacion_pendiente = true` (columna booleana, no un estado nuevo) y el job del §5.5 reintenta
  la cancelación en cada vuelta. Los cobros que lleguen mientras tanto caen en `A_REVISAR`, porque así trata hoy
  `ProcesadorDePago` todo pago de una suscripción suspendida.

### 5.7 Pago manual con el débito activo

Con un débito **`AUTORIZADO`** no se ofrece el pago por período: el endpoint de crear intento responde 409
`debito-automatico-activo` y la pantalla esconde el botón. Para pagar varios meses juntos (con descuento), el
centro cancela el débito primero. El cobro manual de la plataforma no se bloquea: es una decisión de quien lo
carga.

**Decisiones de diseño:**
- Un débito `PENDIENTE` no bloquea: crear un intento manual lo cancela (en Mercado Pago y en AKINE, motivo
  "reemplazado por pago manual"). Así un centro en solo lectura que abandonó la autorización puede pagar ya.
- Un débito `PAUSADO` no bloquea. Si Mercado Pago lo reanuda, el cobro extiende desde `pagado_hasta` como
  siempre: no paga el mismo mes dos veces, a lo sumo paga por adelantado.
- Activar con un intento manual `CREADO` o `PENDIENTE` (por ejemplo, efectivo por acreditarse) da 409
  `pago-en-curso`. Sin esa regla, `start_date` se calcularía sin ese pago y el centro podría pagar dos veces el
  mismo mes.

## 6. Reglas

1. **Se procesa lo que dice la API de Mercado Pago, nunca el cuerpo de la notificación.** El webhook solo aporta
   el tipo y el id, como hoy, con la misma verificación de firma.
2. **Un cobro de Mercado Pago extiende el acceso una sola vez:** unique de `pago_mp_id` en `intento_de_pago`,
   procesamiento en `READ_COMMITTED` con relectura, como `ProcesadorDePago`.
3. **Monto válido:** el cobro aprobado se acepta si su monto es uno de los fijados para ese débito en
   `debito_automatico_monto`, o el pendiente (Mercado Pago pudo haber aplicado el cambio antes de confirmarlo).
   Si no coincide con ninguno, queda `A_REVISAR` con aviso a la plataforma, igual que un pago de hoy con monto
   distinto.
4. **Cobro de un débito cancelado:** si llega un cobro aprobado de un débito que AKINE ya canceló (carrera con la
   cancelación), se registra igual: la plata entró y el mes está pago.
5. **Apagado por despliegue:** `akine.pago.debito.enabled`, **apagado por defecto**, y requiere además
   `akine.pago.mercadopago.enabled`. **Decisión de diseño:** apagarlo frena el alta (POST 404) y el
   recálculo de montos. **No** frena los débitos que ya existen: sus cobros se siguen registrando y se pueden
   seguir viendo y cancelando, porque Mercado Pago cobra igual. Si se ignoraran, entraría la plata sin extender el
   acceso (primer anti-objetivo).

## 7. Contrato (0.211.0, aditivo)

- `GET /organizations/{orgId}/subscription/debito-automatico` → débito vivo o 404: estado, monto ARS y USD, monto
  pendiente, email del pagador, próximo cobro si Mercado Pago lo informa (`next_payment_date`), últimos cobros.
- `POST .../debito-automatico` → `{ referencia, initPoint }`.
- `DELETE .../debito-automatico` → 204.
- `POST /platform/organizations/{orgId}/debito-automatico/cancelacion` → 204.
- `ContratacionResponse` y `PlatformOrganizationResponse` suman `debitoAutomatico` (`NINGUNO | PENDIENTE |
  AUTORIZADO | PAUSADO`) y, en plataforma, `debitoConProblema`.
- `OrigenDeCobro` suma `DEBITO_AUTOMATICO`.
- Problem types: `debito-automatico-ya-activo`, `debito-automatico-activo`, `pago-en-curso`.
- La notificación pública no cambia de firma: acepta además los tipos `subscription_preapproval` y
  `subscription_authorized_payment`.

## 8. Pantallas (web)

- **Suscripción del centro**, tarjeta "Pago automático":
  - Sin débito: "Activar pago automático", con el monto mensual estimado ("≈ $ X por mes, se ajusta con el tipo
    de cambio y los precios vigentes") y el correo de la cuenta de Mercado Pago.
  - Pendiente: "Esperando la autorización en Mercado Pago" y un enlace para retomarla.
  - Activo: monto vigente, monto nuevo si hay uno pendiente o recién cambiado, próximo cobro, "Cancelar pago
    automático" con confirmación.
  - Pausado o con el último cobro rechazado: aviso con qué hacer.
  - Con débito vivo, el pago por período se esconde con una línea que explica por qué.
- **Consola de plataforma:** columna o insignia "Débito" en el listado de centros, el estado en la ficha con
  "Cancelar débito", y los débitos con problema en el Inicio de plataforma.
- **Manual:** se actualiza la ficha de Suscripción (y la de la consola si tiene ficha) en el mismo PR (regla del
  `CLAUDE.md` §4).

## 9. Relación con la tanda del 01/12

**Decisión de diseño:** esta rama no depende de `akine-api-tanda-01-12`, sale de `main` y funciona sin ella.

- El recálculo del §5.5 cotiza la contratación vigente cada hora, así que toma un cambio programado de la tanda
  cuando se aplica, aunque no exista un disparador inmediato para ese caso.
- El origen `DEBITO_AUTOMATICO` se suma a `OrigenDeCobro`, que ya existe en `main`. La tanda lo va a mostrar en
  su Registro de pagos cuando la rama que entre segunda se rebasee sobre la otra.
- La rama que entre segunda agrega el disparador inmediato al aplicar un cambio programado.

## 10. Lo que queda para quien construye

- Nombres exactos de clases, el diseño del job (puede reusar el patrón de los jobs de pases) y cómo partir
  `ProcesadorDePago` para los dos tipos nuevos de notificación.
- El simulador `mp-falso.mjs` de `AKINE/.claude/` hay que extenderlo con `/preapproval` y
  `/authorized_payments` para probar en local. La forma real de las respuestas se confirma en el sandbox de
  Mercado Pago antes de dar la etapa por cerrada. Los campos de §5 salen de la documentación pública y no se
  verificaron contra el sandbox.
- Tests: concurrencia de dos notificaciones del mismo cobro (IT), monto válido e inválido, cobro de un débito
  cancelado, job con fallo de Mercado Pago. No más que eso (preferencia del usuario: pocos tests).

## 11. Antes de prender el débito en un despliegue

1. **Webhooks de suscripciones en el panel de Mercado Pago.** La suscripción (`/preapproval`) no
   acepta `notification_url` como la preferencia: Mercado Pago avisa los cambios de la suscripción y
   cada cobro sólo si en el panel de la aplicación (Tus integraciones → Webhooks) están activados
   los temas **Planes y suscripciones** (`subscription_preapproval` y
   `subscription_authorized_payment`), con la misma URL
   `/api/v1/public/mercadopago/notificaciones` y la misma clave secreta que los pagos. Sin eso, la
   autorización se ve igual (Suscripción consulta en el momento), pero **ningún cobro mensual se
   registra** y el centro cae en solo lectura aunque pague.
2. **Probar en el sandbox** con una cuenta compradora de prueba: activar, autorizar, un cobro, una
   devolución desde el panel y una cancelación, y confirmar los nombres de campos de `/preapproval`
   y `/authorized_payments` contra lo que asume `MercadoPagoPasarela`.
3. Recién entonces `AKINE_MP_DEBITO_ENABLED=true`.

**Conciliación (02/12, saldó la deuda de la revisión del 01/12):** en la misma vuelta horaria de
`RecalculoDeMontos`, cada débito `AUTORIZADO` o `PAUSADO` consulta
`GET /authorized_payments/search?preapproval_id=` y pasa por `ProcesadorDeDebito.procesarCobro` los
cobros con pago que no tienen intento o lo tienen `CREADO`/`PENDIENTE` (idempotente por
`debito:<cobro>`). Un aviso perdido queda registrado como mucho una hora después. Una falla de
Mercado Pago no frena el recálculo del monto; un 404 se lee como "sin cobros". **A confirmar en el
sandbox:** el orden y el tamaño de página por defecto de la búsqueda (no se pagina: alcanza mientras
la página traiga los cobros recientes).
Los pagos de un cobro ya registrado (devolución, acreditación tardía) sí se aplican aunque lleguen
sólo como `payment`: se buscan por `pago_mp_id`.
