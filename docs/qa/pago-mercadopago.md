# QA manual — pago de la suscripción con Mercado Pago

> Escrita el 27/11/2026 sobre la rama `akine-pago-mp` (migración `V62`, contrato **0.205.0**, ambos
> provisorios hasta el rebase). Diseño: [`../diseno/AKINE-pago-mercadopago.md`](../diseno/AKINE-pago-mercadopago.md).
> **Ejecución pendiente del usuario.** Las reglas del QA del `CLAUDE.md` §6 rigen igual: después de cada
> paso se verifica la base, no se maquilla ningún estado, y se prueba el aislamiento de tenant.

## 1. Preparación

### 1.1 Credenciales y usuarios de prueba de Mercado Pago

Sólo credenciales de **prueba**; nunca las de producción ni valores reales en el repo.

1. Entrar al panel de desarrolladores de Mercado Pago (Tus integraciones) y crear una aplicación de tipo
   **Pagos online → Checkout Pro**.
2. En **Credenciales de prueba** copiar el **Access Token de prueba** (`TEST-...`).
3. En **Webhooks → Configurar notificaciones**, modo de prueba, evento **Pagos**, pegar la URL del túnel
   (§1.2) con la ruta `/api/v1/public/mercadopago/notificaciones`. Copiar la **clave secreta** que genera:
   es el secreto de la firma.
4. En **Cuentas de prueba** crear dos usuarios: un **vendedor** (el dueño de la aplicación) y un
   **comprador**. Con el comprador se paga en el checkout; las tarjetas de prueba y los nombres de titular
   que fuerzan cada resultado (APRO, OTHE, etc.) están en la documentación de Mercado Pago, "Tarjetas
   de prueba". Para efectivo se elige un medio offline (por ejemplo Pago Fácil) en el checkout.

### 1.2 Exponer el backend local con un túnel HTTPS

Mercado Pago sólo notifica a una URL pública con HTTPS. Con cualquier túnel (cloudflared, ngrok):

```bash
cloudflared tunnel --url http://localhost:8080
```

Anotar la URL pública (`https://<algo>.trycloudflare.com`). La notificación queda en
`https://<algo>.trycloudflare.com/api/v1/public/mercadopago/notificaciones`.

### 1.3 Variables de entorno y flag

| Variable | Valor |
|---|---|
| `AKINE_MP_ENABLED` | `true` (propiedad `akine.pago.mercadopago.enabled`, apagada por defecto) |
| `AKINE_MP_ACCESS_TOKEN` | Access Token de prueba |
| `AKINE_MP_WEBHOOK_SECRET` | Clave secreta del webhook (§1.1 paso 3) |
| `AKINE_MP_NOTIFICATION_URL` | URL pública completa de la notificación (§1.2) |
| `AKINE_PUBLIC_WEB_URL` | Raíz del frontend al que vuelve el comprador (`http://localhost:4200`) |

Prendido sin alguna de las tres credenciales, la aplicación no arranca. Levantar con
`ops/levantar.ps1` o `./mvnw spring-boot:run -Dspring-boot.run.profiles=local` y el frontend con
`npm start`. Usar una base propia (no `akine_local`).

### 1.4 Datos de partida

1. Con la cuenta `PLATFORM_ADMIN`, cargar los precios en dólares en la consola de plataforma: **cada
   plan activo con sus tres combinaciones** (Actividades, Kinesiología, Ambos) y la IA, más los descuentos
   por meses. Una carga incompleta o con fecha pasada se rechaza. Matriz de prueba (US$ por mes): Inicial
   10 / 15 / 20, Consultorio 30 / 50 / 65, Centro 60 / 100 / 120, IA 15.
2. En la tarjeta **Tipo de cambio**, cargar el tipo de cambio del día (pesos por dólar, por ejemplo
   `1234.56`, con centavos para ver el redondeo). Sin tipo de cambio la cotización responde 409
   `precio-no-definido` con `falta = TIPO_DE_CAMBIO`. Repetir la misma vigencia da 400.
3. Tener un centro con `ORG_ADMIN` (con `tenant:update`) y suscripción activa.

```sql
SELECT id, concepto, codigo, servicios, monto_mensual, vigente_desde FROM precio ORDER BY vigente_desde DESC, id;
SELECT id, ars_por_usd, vigente_desde, cargado_por FROM tipo_de_cambio ORDER BY vigente_desde DESC;
SELECT * FROM subscription WHERE organization_id = :org;
```

## 2. Primer chequeo: la notificación llega firmada

> Si el entorno tiene un WAF o un filtro por país delante (por ejemplo Cloudflare), los avisos no van a
> llegar hasta que deje pasar el `POST` a la ruta de notificaciones: salen de servidores en EE. UU. Ver
> [`../operaciones/mercadopago-notificaciones.md`](../operaciones/mercadopago-notificaciones.md). En modo
> prueba, el email del pagador en el checkout tiene que ser el del comprador de prueba.

1. Hacer un pago de prueba cualquiera (caso 3.1).
2. En el log del backend (o en el inspector del túnel) confirmar que la notificación `POST .../notificaciones`
   trae los headers **`x-signature`** (`ts=...,v1=...`) y **`x-request-id`**, y que el backend responde `200`.
3. Reenviar la misma notificación sin cambios: el cobro **no** se duplica (idempotencia por pago).
4. Reenviar una con `x-signature` alterado (HMAC que no coincide): `401` y no cambia nada.
5. Reintentos de Mercado Pago: si el backend responde con error (5xx), Mercado Pago reintenta con intervalos
   crecientes y conserva el `ts` original. Una firma con HMAC correcto y `ts` de más de 5 minutos **no** se
   rechaza: se trata como sin firma (advertencia «firma vencida» en el log) y se procesa igual, porque lo que
   protege es volver a consultar el pago.

## 3. Casos

En todos: iniciar sesión como `ORG_ADMIN` del centro, **Organización → Suscripción**, elegir meses, revisar el
desglose en US$ (IVA incluido), el total en pesos con el tipo de cambio y su fecha, y **Pagar con Mercado
Pago**. En el checkout de Mercado Pago, la tarjeta ofrece **una sola cuota** (las cuotas sin interés las paga
el vendedor y se comerían el descuento). Verificar la base después de cada caso (§4).

### 3.1 Tarjeta aprobada

Pagar con la tarjeta que aprueba (titular APRO). Al volver, la pantalla dice **Aprobado**.
Esperado: `intento_de_pago.estado = APROBADO` con `pago_mp_id`, `cobro_id` y `estado_mp = approved`; una fila
en `subscription_cobro` con `origen = MERCADO_PAGO`, `intento_id`, `total` igual al total en pesos de la pantalla y `total_usd` igual al
del desglose; en el intento, `ars_por_usd` es el tipo de cambio que mostró la pantalla y
`total = round(total_usd × ars_por_usd, 2)`;
`pagado_hasta` extendido por los meses elegidos; auditoría `PAGO_INTENTO_CREADO`, `PAGO_APROBADO` y
`PAGO_COBRO_REGISTRADO`.

### 3.2 Tarjeta rechazada y reintento

Pagar con la tarjeta que rechaza (titular OTHE). Esperado: **Rechazado**, sin cobro, `pagado_hasta` sin
cambios. Tocar **Reintentar** y pagar con la tarjeta que aprueba **sobre la misma preferencia**: el intento
pasa a `APROBADO` (un rechazado no es terminal para pagos de Mercado Pago) y se registra un solo cobro.

### 3.3 Efectivo pendiente y luego acreditado

Elegir un medio offline y generar el cupón. Al volver: **Pendiente de acreditación**, `estado = PENDIENTE`,
sin cobro. Acreditar el pago desde el simulador de pagos de prueba de Mercado Pago (o esperar la
notificación). Esperado: pasa a `APROBADO` por la notificación, un solo cobro, `pagado_hasta` extendido.

### 3.4 Devolución desde el panel de Mercado Pago

Sobre un pago aprobado (3.1), devolverlo desde el panel de Mercado Pago. Esperado:
`intento_de_pago.estado = DEVUELTO`, auditoría `PAGO_DEVUELTO` y **email a la plataforma** (revisar Mailpit).
Qué hacer con el cobro ya registrado lo decide la plataforma desde su bandeja de pagos.

### 3.5 Centro en prueba: se conservan los días

Con un centro en prueba con días por delante, pagar. Esperado: el cobro se suma **a continuación** de la
prueba; `pagado_hasta` = fin de la prueba + meses pagados, no desde hoy.

### 3.6 Centro SIN_ACCESO paga

Con un centro sin acceso por falta de pago (dejar vencer una suscripción de forma natural, sin tocar la
base), iniciar sesión como `ORG_ADMIN`. Esperado: el selector de contextos lo muestra con
`sinAcceso = true`; entra en modo **sólo pago**; sólo responden las cuatro rutas de pago (cotización, crear,
listar y ver pago) y el resto da 403; un usuario sin `tenant:update` no lo puede elegir. Pagar: al aprobarse,
el centro recupera el acceso (refrescar el contexto).

### 3.7 Casos de borde

- Cargar un tipo de cambio nuevo con un intento ya creado y sin pagar: al pagar, Mercado Pago cobra el monto
  en pesos del intento (el tipo de cambio quedó congelado), no el del tipo nuevo.
- Sin precios o sin tipo de cambio cargados: la pantalla dice «El pago en línea no está disponible» y la cotización responde 409
  `precio-no-definido`.
- Flag apagada: las rutas de pago y la notificación responden 404.
- Segundo pago aprobado (otro `pago_mp_id`) sobre un intento ya aprobado: el intento no cambia, se audita
  `PAGO_A_REVISAR` y la plataforma recibe un email (uno por `pago_mp_id`). La plataforma lo resuelve por fuera:
  registra un cobro manual por esos meses o devuelve el segundo pago desde el panel de Mercado Pago.
- Aislamiento: con el token de un `ORG_ADMIN` de otro centro, `GET /organizations/{orgA}/subscription/pagos` y
  `.../pagos/{intentoId}` de A responden 404.

### 3.8 Compra directa desde la landing (tramo B)

Sin sesión, desde la landing: armar plan, servicios, IA y meses, **Comprar ahora**, completar `/comprar`
(nombre, apellido, correo sintético, nombre del centro, ciudad, zona horaria), aceptar los términos y **Pagar
con Mercado Pago**. Mercado Pago vuelve a `/compra/resultado?ref=<referencia>`, que consulta el estado cada
3 s. Diseño: `docs/diseno/AKINE-compra-directa.md` (§9 manda sobre lo anterior).

- **Aprobada** (titular APRO): la pantalla pasa de «Confirmando tu pago…» a **¡Listo!** con el correo
  enmascarado. Esperado: `compra_directa.estado = LISTA` con `organization_id`; un centro nuevo `ACTIVA` (nunca
  `PRUEBA`) con una sede del mismo nombre y la contratación comprada; `pagado_hasta` ≈ ahora + meses; un cobro
  `origen = MERCADO_PAGO` con `registrado_por` = la cuenta `sistema@akine.interno`; el intento `APROBADO` con
  `organization_id`, `subscription_id` y `cobro_id`; una invitación `ORG_ADMIN` al correo (Mailpit) firmada por la
  cuenta del sistema. Aceptarla: con correo nuevo pide contraseña; con un correo que ya tiene cuenta, suma el
  centro a sus contextos. Repetir la notificación no crea otro centro.
- **Rechazada** (titular OTHE): **Rechazado → Reintentar**; sin centro, `compra_directa.estado = ESPERANDO_PAGO`.
- **Efectivo pendiente**: «Pago pendiente de acreditación»; al acreditarse en el simulador, el centro se crea
  por la notificación.
- **Devolución antes del alta**: difícil de forzar a mano; lo cubre `CompraDirectaIT`. Si se reproduce: sin
  centro, `compra_directa = CERRADA` con `causa_revision = DEVUELTO`, intento `DEVUELTO`, el resultado dice «Tu pago
  fue devuelto» (`DEVUELTA`) y llega el correo a la plataforma.
- **Falla del alta → bandeja → reintentar**: con un plan que se deja de ofrecer entre la compra y el pago
  (Plataforma → Planes), pagar. Esperado: sin centro, compra e intento `A_REVISAR`, correo a la plataforma, la
  bandeja de pagos la muestra a revisar con el nombre del centro comprado y **Registrar el cobro** responde 409.
  Volver a ofrecer el plan y tocar **Reintentar el alta**: la compra queda `LISTA` y el centro se crea. **Resolver
  sin cobro** la deja `CERRADA` (la devolución se hace en Mercado Pago).
- **Trabada**: una compra `PROVISIONANDO` de más de 2 minutos se relanza al consultar su estado; de más de 5
  minutos se cuenta a revisar en la bandeja.
- **Defensas**: el campo trampa responde con la misma forma y no guarda nada (el resultado dice vencida); la
  consulta pública solo trae `estado` y `emailEnmascarado`; la misma `Idempotency-Key` con otro pedido es 409.
- **Causa de revisión**: pagar un monto distinto (o un segundo pago sobre una compra cerrada) deja la fila de la
  bandeja con `causaRevision` `MONTO_DISTINTO`/`SEGUNDO_PAGO` y **Reintentar el alta** responde 409; sólo
  `ALTA_FALLIDA` se reintenta. Con el pago apagado o sin tipo de cambio, `GET /api/v1/public/precios` trae
  `pagoEnLinea = false` y la landing no muestra «Comprar ahora».

```sql
SELECT c.estado, c.causa_revision, c.organization_id, c.motivo, i.estado AS intento, i.organization_id AS org_intento, i.cobro_id
FROM compra_directa c JOIN intento_de_pago i ON i.id = c.intento_id WHERE i.referencia = :ref;
```

## 4. Verificación contra la base

```sql
SELECT id, referencia, estado, meses, monto_mensual_usd, total_usd, ars_por_usd, total, pago_mp_id, estado_mp, detalle_estado_mp, cobro_id,
       motivo_revision, created_at, resuelto_en
FROM intento_de_pago WHERE organization_id = :org ORDER BY id DESC;

SELECT id, origen, total, total_usd, intento_id, created_at
FROM subscription_cobro WHERE organization_id = :org ORDER BY id DESC;
```

El cobro de cada intento `APROBADO` tiene `intento_id` apuntando a él e `intento_de_pago.cobro_id` al cobro;
no hay dos cobros por el mismo `pago_mp_id`.

```sql
SELECT a.id, a.event_type, a.entity_type, a.entity_id, a.actor_account_id, a.reason,
       LEFT(a.details, 220) AS details, a.occurred_at
FROM audit_event a
WHERE a.organization_id = :org AND a.occurred_at >= :desde
  AND a.event_type IN ('PAGO_INTENTO_CREADO', 'PAGO_APROBADO', 'PAGO_COBRO_REGISTRADO', 'PAGO_A_REVISAR',
                       'PAGO_DEVUELTO', 'PAGO_RESUELTO_SIN_COBRO', 'PAGO_NO_ADMITIDO', 'PAGO_NO_DISPONIBLE')
ORDER BY a.id;
```

Los detalles de la auditoría no deben llevar el access token, el secreto ni datos del pagador. No se ajusta
ninguna fila a mano: si un caso no llega al estado esperado, es un hallazgo.

## 5. Al terminar

Apagar el túnel, quitar las variables `AKINE_MP_*` del entorno y, si se usó otra base, borrarla. Las
credenciales de prueba no se versionan.
