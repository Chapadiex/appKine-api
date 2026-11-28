# QA manual — pago de la suscripción con Mercado Pago

> Escrita el 27/11/2026 sobre la rama `akine-pago-mp` (migración `V55`, contrato **0.200.0**, ambos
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

1. Con la cuenta `PLATFORM_ADMIN`, cargar los precios en la consola de plataforma: **todos los planes
   activos**, el segundo servicio y la IA, más los descuentos por meses. Una carga incompleta o con fecha
   pasada se rechaza.
2. Tener un centro con `ORG_ADMIN` (con `tenant:update`) y suscripción activa.

```sql
SELECT id, concepto, codigo, monto_mensual, vigente_desde FROM precio ORDER BY vigente_desde DESC, id;
SELECT * FROM subscription WHERE organization_id = :org;
```

## 2. Primer chequeo: la notificación llega firmada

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
desglose (IVA incluido) y **Pagar con Mercado Pago**. Verificar la base después de cada caso (§4).

### 3.1 Tarjeta aprobada

Pagar con la tarjeta que aprueba (titular APRO). Al volver, la pantalla dice **Aprobado**.
Esperado: `intento_de_pago.estado = APROBADO` con `pago_mp_id`, `cobro_id` y `estado_mp = approved`; una fila
en `subscription_cobro` con `origen = MERCADO_PAGO`, `intento_id` y `total` igual al del desglose;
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

- Sin precios cargados: la pantalla dice «El pago en línea no está disponible» y la cotización responde 409
  `precio-no-definido`.
- Flag apagada: las rutas de pago y la notificación responden 404.
- Segundo pago aprobado (otro `pago_mp_id`) sobre un intento ya aprobado: el intento no cambia, se audita
  `PAGO_A_REVISAR` y la plataforma recibe un email (uno por `pago_mp_id`). La plataforma lo resuelve por fuera:
  registra un cobro manual por esos meses o devuelve el segundo pago desde el panel de Mercado Pago.
- Aislamiento: con el token de un `ORG_ADMIN` de otro centro, `GET /organizations/{orgA}/subscription/pagos` y
  `.../pagos/{intentoId}` de A responden 404.

## 4. Verificación contra la base

```sql
SELECT id, referencia, estado, meses, total, pago_mp_id, estado_mp, detalle_estado_mp, cobro_id,
       motivo_revision, created_at, resuelto_en
FROM intento_de_pago WHERE organization_id = :org ORDER BY id DESC;

SELECT id, origen, total, intento_id, created_at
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
