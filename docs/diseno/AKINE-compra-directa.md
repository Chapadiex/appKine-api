# AKINE — Compra directa desde la landing (tramo B del pago con Mercado Pago)

- **Fecha:** 28/11/2026 · **Rama:** `akine-pago-mp` (api y web), sobre el tramo A (`AKINE-pago-mercadopago.md`).
- **Migración:** se edita `V55` (no publicada) · **Contrato:** sigue 0.200.0 (no publicado).

## 1. Qué se quiere

Un visitante que ya se decidió **elige plan, servicios, IA y meses en la landing, completa sus datos, paga con
Mercado Pago y queda con su centro activo**, sin prueba de 30 días y sin aprobación de la plataforma.

Cambia la decisión del 18/11/2026 ("los centros los crea sólo la plataforma"): desde ahora también los crea un
**pago aprobado**. La prueba gratis sigue existiendo como hoy.

**Decisión del usuario (28/11):** después de pagar, la persona recibe **un correo para fijar su contraseña**
(flujo de invitación existente, ADR-0018). Si el correo ya tiene cuenta, sólo se le suma el centro nuevo.

## 2. Objetivos, no objetivos, anti-objetivos

- **Objetivos:** comprar sin cuenta previa; centro creado sólo con el pago confirmado; acceso por correo;
  todo pago aprobado termina en un centro activo **o** en la bandeja de la plataforma.
- **No objetivos:** contraseña en el formulario, factura AFIP, cupones, compra de un centro existente desde la
  landing (eso es el tramo A), validar CUIT.
- **Anti-objetivos:** cobrar y no crear el centro sin que nadie se entere; crear un centro sin pago aprobado;
  crear dos centros por un mismo pago; exponer datos del comprador en una URL o en un endpoint público.

## 3. Enfoque

Se reusa todo el tramo A (cotizador, intento congelado, pasarela, aviso firmado, consulta al volver, una cuota,
bandeja a revisar) y el alta de centro de la plataforma. Lo nuevo:

1. **Intento sin centro.** `intento_de_pago.organization_id`, `subscription_id` y `creado_por` pasan a
   **nullables** (CHECK: los tres nulos sólo si `origen = 'COMPRA'`; los tres presentes si `origen = 'CENTRO'`).
   Columna nueva `origen` (`CENTRO` | `COMPRA`, default `CENTRO`). El unique de idempotencia pasa a
   `(coalesce(organization_id, 0), idempotency_key)`.
2. **Tabla `compra_directa`** (global, dueña `organization`), 1-1 con el intento: `intento_id` (unique, FK),
   `nombre`, `apellido`, `email`, `telefono` (opcional), `nombre_centro`, `ciudad`, `zona_horaria`,
   `plan_code`, `servicios`, `adicionales`, `terminos_version`, `estado`
   (`ESPERANDO_PAGO`, `PROVISIONANDO`, `LISTA`, `A_REVISAR`), `organization_id` (null hasta crear),
   `motivo`, `created_at`, `updated_at`, `version`. Datos personales sólo acá: nunca en la URL ni en el aviso.
3. **Alta al aprobarse el pago, en dos pasos** (lección del tramo A: un efecto lateral no puede revertir el
   dinero):
   - `ProcesadorDePago` (mismo lock y orden que hoy): un intento `COMPRA` aprobado con monto y moneda correctos
     pasa a `APROBADO` **sin cobro todavía**, `compra_directa.estado = PROVISIONANDO`, y publica el evento
     `organization.spi.CompraDirectaPagada(referencia)`. Monto distinto → `A_REVISAR` como siempre.
   - En `identity`, `AltaPorCompraDirecta` escucha **AFTER_COMMIT** en una transacción **REQUIRES_NEW** y hace,
     **todo o nada**: alta del centro con el orquestador de la plataforma (`AltaDeCentroPlataformaService` o lo
     que este reuse; `prueba = false`, primera sede con el nombre del centro), cuenta del dueño nueva o
     existente + membresía de dueño + invitación por el outbox, y **acreditación del intento**: un puerto nuevo
     de `organization.spi` (p. ej. `AcreditacionDeCompra.acreditar(referencia, organizationId)`) que fija
     `organization_id`/`subscription_id`/`creado_por` del intento, registra el cobro con `registrarPorPago`
     (la suscripción queda `ACTIVA` con `pagado_hasta` = ahora + meses) y deja `compra_directa = LISTA`.
   - **Idempotente:** si la compra ya está `LISTA`, no hace nada. Un aviso repetido no crea otro centro (lock del
     intento + estado de la compra).
   - **Si falla** (cualquier excepción): se registra en otra transacción `compra_directa = A_REVISAR` con motivo,
     intento `A_REVISAR` y evento `PagoARevisar` (correo a la plataforma). La bandeja de pagos permite
     **reintentar el alta** o resolver sin cobro (devolución en Mercado Pago).
   - **Red de seguridad:** la consulta pública del estado (§4) relanza el alta si encuentra una compra
     `PROVISIONANDO` de más de 2 minutos (p. ej. el proceso murió después del commit).
4. **Sin prueba:** el centro nace `ACTIVA`, nunca `PRUEBA`.

## 4. API (todo bajo el tag "Pagos")

- `POST /api/v1/public/compras` (sin autenticación, `Idempotency-Key` obligatoria): plan, servicios, IA, meses,
  comprador (nombre, apellido, email, teléfono opcional), centro (nombre, ciudad, zona horaria — por defecto
  `America/Argentina/Cordoba`), versión de términos aceptada (tiene que coincidir con la vigente, como el pedido
  de prueba), campo trampa. Cotiza en el servidor, crea intento `COMPRA` + `compra_directa`, crea la
  preferencia (back_urls a `/compra/resultado?ref=<referencia>`, `payer.email` del comprador) y responde
  `{ referencia, initPoint }`. Defensas: límite por IP existente, campo trampa (si viene lleno responde 202
  igual y no crea nada), largos máximos, email válido.
- `GET /api/v1/public/compras/{referencia}`: **sólo estado** (`ESPERANDO_PAGO`, `PAGO_PENDIENTE`, `RECHAZADO`,
  `PROVISIONANDO`, `LISTA`, `A_REVISAR`, `VENCIDA`) y el email **enmascarado** (`e•••@gmail.com`). Hace la misma
  consulta a Mercado Pago que el retorno del tramo A cuando el intento sigue sin resolver.
- Plataforma: la bandeja de pagos muestra los intentos `COMPRA` con el nombre del centro comprado y suma la
  acción **"Reintentar el alta"** (`POST /api/v1/platform/pagos/{referencia}/reintentar-alta`).

## 5. Pantallas

- **Landing:** el armador suma **"Comprar ahora"** junto a "Probalo gratis 30 días" (sólo si hay precios y tipo
  de cambio vigentes y el pago está habilitado; si no, no aparece). Lleva a `/comprar` con la selección.
- **`/comprar`:** resumen de lo elegido (plan, servicios, IA, meses, total en US$ y en pesos, IVA incluido,
  "pago en una sola cuota"), formulario (nombre, apellido, email, teléfono opcional, nombre del centro, ciudad,
  zona horaria), aceptación de términos y **"Pagar con Mercado Pago"**. Mismo estilo que `/prueba`, siempre claro.
- **`/compra/resultado?ref=`:** consulta el estado cada 3 s hasta 60 s: "Confirmando tu pago…", "Pago pendiente
  de acreditación (efectivo): te avisamos por correo", "Rechazado → Reintentar", "**¡Listo! Te mandamos un
  correo a e•••@gmail.com para que fijes tu contraseña y entres**", "Recibimos tu pago; AKINE lo está revisando
  y te escribe". Nunca lee el `status` de la URL.

## 6. Correos

- Al quedar `LISTA`: la invitación existente al dueño (cuenta nueva) o un aviso de "tu centro nuevo ya está
  disponible" (cuenta existente), con el nombre del centro. Reusa plantillas/outbox existentes.
- A la plataforma: el correo de pago a revisar ya existente cuando la compra queda `A_REVISAR`; y uno nuevo
  "Centro comprado: <nombre>" informativo cuando queda `LISTA` (opcional para el implementador: si agrega mucho,
  basta con que aparezca en la bandeja/consola).

## 7. Design challenge

1. **Ownership:** `compra_directa` es de `organization`; `identity` sólo la toca por el puerto de `spi`.
2. **Ciclos:** `organization` publica un evento en su `spi`; `identity` lo escucha y llama a `organization.spi`
   (arista existente). `organization` nunca llama a `identity`.
3. **Tenant:** `compra_directa` es global porque existe antes que el centro; guarda `organization_id` al crearlo.
4. **Reglas maestras:** el cobro de la suscripción sigue siendo de `organization`, no de `billing`.
5. **Baja lógica:** compras e intentos nunca se borran.
6. **Contrato:** aditivo.
7. **Ruta crítica:** se apoya en el tramo A completo y en el alta de centro de plataforma.
8. **El caso que rompe el diseño:** el pago se aprueba, el centro se crea, y el proceso muere antes de acreditar.
   No puede pasar a medias: alta y acreditación van en la misma transacción REQUIRES_NEW. Si muere antes del
   commit, no quedó nada y la compra sigue `PROVISIONANDO` → la consulta del estado o el reintento de la
   plataforma la relanzan. Si muere después, ya está `LISTA`. Segundo caso: dos avisos del mismo pago → el
   segundo ve el intento `APROBADO` y no publica otra vez; el listener además chequea `LISTA` antes de crear.

## 8. Lo que queda al implementador

Nombres exactos, si `AltaPorCompraDirecta` reusa `AltaDeCentroPlataformaService` o extrae su núcleo, el texto
de los correos, y la forma de la consulta de "más de 2 minutos" (timestamp de la compra).

## 9. Ajustes tras la revisión del diseño (28/11/2026)

Decisiones del agente sobre lo que encontró el revisor (corregibles por el usuario):

1. **Cuenta "sistema".** `V55` siembra una cuenta `sistema@akine.interno` **sin credencial** (no puede iniciar
   sesión) que firma el alta, la invitación (`invitada_por_account_id`), el cobro (`registrado_por`) y queda como
   `creado_por` del intento `COMPRA`. La auditoría muestra "Sistema (compra directa)".
2. **Siempre invitación**, tenga o no cuenta el correo: la membresía de dueño nace al aceptar (así ya funciona
   `ColaboradorInvitacionService.aceptar` para cuentas existentes). Protege de un correo mal tipeado en un
   formulario público. Se descarta el correo "tu centro ya está disponible".
3. **Devolución durante el alta.** El alta relee el intento con `FOR UPDATE` y **aborta** si ya no está
   `APROBADO` (p. ej. llegó `refunded`): la compra pasa a `A_REVISAR`. `compra_directa.estado` suma `CERRADA`
   (resuelta sin cobro por la plataforma).
4. **Compras trabadas.** La bandeja de pagos lista y cuenta como "a revisar" las compras `PROVISIONANDO` de más
   de 5 minutos, con "Reintentar el alta". El GET público también la relanza a los 2 minutos.
5. **Mismo correo, dos compras:** se permite (cada pago crea su centro; una cadena puede comprar varios).
6. **Null-safety del tramo A:** todo lo que hoy asume `organization_id` (audits, dedupe del segundo pago,
   `resueltoSinCobroPorLaPlataforma`, `PagoARevisar`, vistas y búsquedas del centro, bandeja con inner join)
   tiene que tolerar intentos `COMPRA` sin centro; la bandeja usa left join y muestra el nombre del centro
   comprado. "Registrar el cobro igual" no aplica a `COMPRA`: se reemplaza por "Reintentar el alta".
7. **Idempotencia:** `UNIQUE NULLS NOT DISTINCT (organization_id, idempotency_key)`; para `COMPRA` la clave
   repetida compara el **pedido entero** (hash del cuerpo), no sólo los meses; distinto → 409
   `idempotency-key-conflict`.
8. **Rutas públicas** `/api/v1/public/compras` y `/api/v1/public/compras/**` exentas de contexto en
   `TenantContextFilter` (por prefijo), públicas en `SecurityConfig` y dentro de `RateLimitFilter` con un límite
   que no corte la consulta cada 3 s durante 60 s.
9. **Campo trampa:** responde con la misma forma que una compra real (`referencia` aleatoria e `initPoint` hacia
   la propia página de resultado, que mostrará "vencida"), sin crear nada. Se evalúa **antes** que la validación
   del cuerpo y que `Idempotency-Key`: el bot recibe el éxito falso y nunca un 400. Que el `initPoint` apunte a
   nuestra página es inofensivo: la web sólo redirige a hosts de Mercado Pago y no lo sigue.
10. **Transacciones del alta:** el listener AFTER_COMMIT **no es transaccional** y corre **asíncrono** (ejecutor
    acotado) para no retener la conexión del aviso; llama por proxy a la transacción del alta (REQUIRES_NEW:
    lock del intento → chequeo `LISTA`/`APROBADO` → alta → acreditación) y, si falla, a otra transacción que
    escribe `A_REVISAR` sin pisar nunca una compra `LISTA`. El catch queda **fuera** de los límites
    transaccionales (trampa de `UnexpectedRollbackException`).
11. Si el plan dejó de ofrecerse entre el pago y el alta, la compra cae en `A_REVISAR` (correcto).

## 10. Decisiones tomadas durante la implementación (28/11/2026)

1. **Idempotencia con dos índices parciales** y no `UNIQUE NULLS NOT DISTINCT (organization_id, idempotency_key)`:
   `(organization_id, idempotency_key) WHERE origen = 'CENTRO'` y `(idempotency_key) WHERE origen = 'COMPRA'`. El
   intento `COMPRA` recibe `organization_id` al acreditarse, y con el unique común su clave dejaría de chocar con
   el reintento del mismo pedido. El hash del pedido vive en `intento_de_pago.request_hash` (obligatorio en `COMPRA`).
2. **`compra_directa` no repite plan, servicios ni IA**: los congela el intento, que es 1-1.
3. **Cuenta del sistema** `DESACTIVADA` y sin `password_hash`; la expone `platform.spi.identity.CuentaDelSistema`.
4. **El reintento** lo atiende `PlatformPagoController` (`reintentarAltaDeCompra`) por un puerto invertido
   `organization.spi.ReintentoDeAltaPorCompra` que implementa `identity`; responde la fila de la bandeja.
5. **Ejecutor propio** (`EjecutorDeAltaPorCompra`, 2 hilos, cola de 50) en vez de `@EnableAsync`; con la cola llena
   la compra queda `PROVISIONANDO` y la relanzan la consulta pública o la bandeja.
6. **La consulta pública** responde `VENCIDA` para una referencia que no existe (la del campo trampa) y muestra
   `CERRADA` como `A_REVISAR`.
7. Una devolución que llega con la compra `PROVISIONANDO` deja el intento `DEVUELTO` y la compra `A_REVISAR`; el
   alta que corra después no crea nada. *Reemplazado por la 12.*
8. **Causa de revisión (`compra_directa.causa_revision`)**: `MONTO_DISTINTO`, `ALTA_FALLIDA`, `DEVUELTO`,
   `SEGUNDO_PAGO`. **Reintentar el alta sólo admite `ALTA_FALLIDA`** (y una `PROVISIONANDO` trabada); el resto es
   409 «este pago no se puede reintentar; resolvelo sin cobro o revisalo en Mercado Pago». La bandeja la expone
   como `causaRevision`.
9. **Segundo pago aprobado** para una compra que ya no espera pago (p. ej. `CERRADA` por la plataforma): el intento
   queda `A_REVISAR` con motivo, auditoría `PAGO_A_REVISAR` y correo; la compra queda con causa `SEGUNDO_PAGO` y
   nunca se provisiona.
10. **Precios públicos** suman `pagoEnLinea` = Mercado Pago prendido + tipo de cambio vigente + precio para cada
    plan ofrecido, combinación e IA. Con `false` la landing oculta «Comprar ahora».
11. **Límite por IP**: `POST /api/v1/public/compras` usa el cupo del registro (5/min); la consulta cuenta por el
    patrón `/api/v1/public/compras/{referencia}` (30/min), no por referencia.
12. **Devolución antes del alta**: la compra se **cierra sola** (`CERRADA`, causa `DEVUELTO`), la consulta pública
    responde el estado nuevo **`DEVUELTA`** («Tu pago fue devuelto») y la plataforma recibe auditoría y correo.
