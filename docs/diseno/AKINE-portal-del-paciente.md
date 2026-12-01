# AKINE — Portal del paciente (PWA)

> Diseño del 30/11/2026. Rama `akine-portal-paciente` en los dos repos (mismo nombre, para el CI
> cruzado). Migración reservada **`V67`**, contrato **`0.210.0`** (`V65`/`0.208.0` y `V66`/`0.209.0` los tienen
> `akine-coberturas-reglas`, en vuelo; confirmar al rebasear).

## 1. Qué se quiere y por qué

Cuando el centro da de alta a un paciente, el paciente recibe acceso a una aplicación instalable
en el teléfono desde la que puede:

- ver sus turnos, **reservar** uno nuevo y **cancelar** uno propio;
- ver cómo va su tratamiento (sin contenido clínico);
- ver sus clases: inscripciones, asistencias y saldo del pase.

Es deliberadamente básico. El objetivo es que el paciente deje de depender del teléfono de
recepción para lo que más pregunta: "¿cuándo tengo turno?", "¿me quedan sesiones?", "¿puedo
cambiarlo?".

Hoy nada de esto existe: el rol `PACIENTE` tiene cero permisos, el alcance `OWN` está declarado y
sin implementar (DP-22), no hay vínculo entre una cuenta y una persona, toda la API de turnos,
casos y clases es de staff y recibe `personaId` libre, y el frontend no es una PWA.

## 2. Objetivos, no objetivos y lo que sería un fracaso

**Objetivos**

1. Vínculo cuenta ↔ persona, con invitación por correo y contraseña (decisión del usuario).
2. API propia del paciente, `/api/v1/portal/*`, que **nunca** recibe un `personaId`.
3. Reserva directa en huecos libres con reglas del centro (decisión del usuario; `TURNO.md` §25).
4. Portal dentro de `appKine-web`, en rutas lazy `/portal/*`, instalable como PWA.

**No objetivos (quedan afuera a propósito)**

- Solicitud de turno con aprobación de recepción (`TURNO.md` §26).
- Contenido clínico: diagnóstico, notas, evolución, mediciones, adjuntos, timeline.
- Pagos desde el portal, comprobantes, deuda.
- Inscribirse o darse de baja de una clase; comprar o renovar un pase.
- Notificaciones push y uso sin conexión (sin conexión se muestra un aviso, nada más).
- Editar datos personales, ficha de ingreso o datos declarados.
- Una cuenta que represente a varias personas del mismo centro (madre e hijo con el mismo
  correo): en esta versión, una cuenta es una persona por centro.
- Reprogramar como operación propia: el paciente cancela y reserva de nuevo.
- Ingreso sin correo (DNI + código) o por enlace mágico.

**Sería un fracaso aunque funcione**

- Que un paciente pueda leer o tocar algo de otra persona.
- Que el portal abra un camino para saltear las reglas de la agenda (lock de `agenda_sede`,
  solapamientos, tope de sobreturnos, feriados, bloqueos).
- Que el alta de pacientes consuma cupo de profesionales o de miembros del plan.
- Que el bundle inicial del frontend pase el tope de 460 kB (hoy 458,43).

## 3. Caminos considerados

| | Camino | Por qué sí / por qué no |
|---|---|---|
| **A (elegido)** | Portal dentro de `appKine-web` + módulo `portal` en el backend con API propia | Reusa login, términos, cliente generado, tokens de diseño, CI y deploy. La fuga entre pacientes se evita por construcción: la persona sale de la cuenta, no de un parámetro. Cuesta cuidar el bundle y el aterrizaje por rol. |
| B | Segunda app Angular (`projects/portal`) | Bundle y PWA aislados, pero duplica auth, interceptores, estilos, pipeline y despliegue. Demasiado para algo básico. |
| C | Abrir los endpoints de staff con alcance `OWN` (DP-22 "de verdad") | Toca la matriz de permisos y todos los módulos cerrados; cada endpoint recibe `personaId` y un solo olvido es una fuga. Descartado. |

El usuario delegó la elección técnica; A es decisión de quien escribe, con ese motivo.

## 4. Decisiones del usuario

- **Ingreso:** invitación por correo + contraseña.
- **Turnos:** ver, cancelar y **reservar directo**, acotado por reglas del centro.

Todo lo demás de este documento es propuesta de quien escribe, marcada como tal en §10.

## 5. Backend

### 5.1 Módulo nuevo `portal`

`com.akine.portal` con `api`, `application`, `domain`, `infrastructure`. Depende de `spi` de
`organization`, `identity`, `person`, `scheduling`, `clinical`, `offering`, `notification` y de
`activity` (que hoy no tiene `spi`: se crea, sólo lectura). Ningún módulo depende de `portal`,
salvo por puertos `spi` que `portal` implementa. Antes de comprometer una arista, clase sonda y
ArchUnit (regla de ciclos largos).

Lleva su propio `ApiActor` con nombre propio (`PortalApiActor`) y su propio advice de problemas.

### 5.2 Datos (`V66`)

**`portal_acceso`** — el vínculo. Una fila por persona con acceso al portal.

| Columna | Nota |
|---|---|
| `organization_id`, `persona_id` | tenant y persona (referencia lógica, sin FK física) |
| `email_normalizado` | el correo al que se invitó, congelado |
| `estado` | `INVITADO` · `ACTIVO` · `REVOCADO` |
| `invitacion_id` | invitación vigente (referencia lógica a `colaborador_invitacion`) |
| `account_id`, `membership_id` | nulos hasta aceptar |
| `invitado_por_account_id`, `revocado_por_account_id`, `revocado_motivo` | trazabilidad |
| `version`, `created_at`, `updated_at` | |

Únicos: `(organization_id, persona_id)` mientras no esté revocado, y
`(organization_id, account_id)` mientras esté activo (columnas generadas con centinela, patrón
del proyecto). Una persona revocada puede volver a invitarse.

**`portal_politica`** — una fila por organización.

| Columna | Default |
|---|---|
| `habilitado` | `false` |
| `invitar_al_activar` | `true` (sólo cuenta si `habilitado`) |
| `anticipacion_minima_horas` (para reservar) | 2 |
| `cancelacion_hasta_horas` (antes del turno) | 24 |
| `max_turnos_futuros` | 3 |
| `dias_hacia_adelante` (ventana de búsqueda) | 30 |

**`portal_oferta`** — `(organization_id, oferta_id)`: las ofertas que el paciente puede reservar.
Vacía por defecto: nada es reservable hasta que el centro lo marque.

Nombres de constraints únicos por esquema. Sin tocar tablas de otros módulos.

### 5.3 Invitación y acceso

**Disparo.** `PerfilPacienteService.activar` hoy no publica nada. Se agrega un puerto en
`person.spi` (`PerfilDePacienteObserver`, con `activado` y `desactivado`), invocado dentro de la
transacción; `portal` lo implementa. Si el portal está habilitado, `invitar_al_activar` es
verdadero y la persona tiene correo → invita. Si falta el correo, no hace nada y no falla.
El observador **no puede hacer fallar el alta**: sus errores de negocio (correo ya usado por otra
persona del centro, por ejemplo) se registran y se ven en la ficha, no se propagan.

**Invitación manual.** `POST /api/v1/personas/{personaId}/portal/invitacion` (staff,
`paciente:manage`), más reenviar y revocar. `GET .../portal` devuelve el estado para la ficha.

**Mecánica.** Se reusa la invitación existente (`colaborador_invitacion`, token, expiración,
outbox, `/auth/invitacion`) con `role_code = PACIENTE` y `consultorio_id` nulo (el paciente es de
la organización). Correo nuevo `INVITACION_AL_PORTAL`, con el nombre del centro y sin lenguaje de
"colaborador". Al aceptar, `identity`/`organization` crean cuenta y membership como hoy y avisan
por un puerto `spi` que `portal` implementa: ahí el acceso pasa a `ACTIVO` con `account_id` y
`membership_id`.

**Confirmación de identidad al aceptar.** El correo lo cargó recepción y puede estar mal escrito.
Para una invitación de rol `PACIENTE`, aceptar exige además el **número de documento** de la
persona; si no coincide, 400 sin distinguir el motivo, y a los cinco intentos la invitación se
cancela. La vista previa pública de la invitación no muestra nombre ni documento, sólo el centro.
Se compara contra el documento normalizado que la persona tiene **al aceptar**. Una persona **sin
documento no se puede invitar**: la ficha lo dice y la invitación automática la saltea, igual que
cuando falta el correo.

**Plan.** Las memberships `PACIENTE` no cuentan para `MAX_PROFESIONALES` ni para el
`MAX_MIEMBROS_ACTIVOS` de los planes viejos: se excluyen del conteo (`TenantUsageCounter`) **y**
del control al crear (`MembershipService.exigirCupoDeMiembros`, que hoy corre siempre al aceptar
una invitación). La pantalla de Suscripción no las cuenta. `MAX_PACIENTES` no cambia: el acceso al
portal no consume nada. Tampoco aparecen en los listados de colaboradores ni en el selector de
profesionales.

**Pacientes que ya existen.** En Organización → Portal del paciente, "Invitar a los pacientes
actuales" invita a todos los pacientes vigentes con correo y documento que no tengan acceso. Corre
en segundo plano por tandas a través del outbox, es idempotente (no reinvita a quien ya está
invitado o activo) y al terminar informa cuántos invitó y cuántos salteó por falta de correo o de
documento. *(Confirmado por el usuario el 30/11/2026.)*

**Revocación.** Automática al desactivar el perfil de paciente o dar de baja a la persona; manual
desde la ficha, con motivo. Revocar da de baja la membership `PACIENTE` y corta la sesión en el
próximo pedido. Cambiar el correo de la persona no cambia la cuenta.

**Términos.** Vale el mecanismo actual (403 `terminos-pendientes` hasta aceptar).

### 5.4 Cómo autoriza `/api/v1/portal/**`

Un único resolvedor (`TitularDelPortal`) usado por todos los controllers:

1. cuenta autenticada con membership `PACIENTE` vigente en la organización del contexto;
2. fila `portal_acceso` `ACTIVO` para esa cuenta → `personaId`;
3. `portal_politica.habilitado` y perfil de paciente vigente.

Si algo falla: 403 `portal-sin-acceso`. No se toca `RolePermissions`: el rol `PACIENTE` sigue sin
permisos.

**El contexto.** Hoy un contexto es el par (organización, sede) y una membership de organización
produce uno por sede (`ActiveContext`, `AccountContextDirectory`). No se cambia: el paciente tiene
un contexto por sede, el frontend toma el primero sin mostrar el selector (salvo que tenga más de
un centro) y **la API del portal sólo usa la organización del contexto**, nunca la sede.

**Cierre de lo que hoy autoriza sólo por pertenencia.** Hay lecturas de staff que alcanzan con
tener membership, `PACIENTE` incluido (`OfertaService`, habilitaciones, precios particulares, y
probablemente sedes, colaboradores y otras). En vez de barrer módulo por módulo, un filtro único:
si el rol que gobierna el contexto es `PACIENTE`, sólo pasan `/api/v1/portal/**`, `/api/v1/me/**`,
auth, términos y la marca del centro; todo lo demás es 403. Lista blanca, no negra.

**Personal que también es paciente de su centro: fuera de esta versión.** La invitación ya rechaza
a quien tiene membership activa en la organización (`ColaboradorYaVinculadoException`) y el unique
de membership lo impide. La ficha lo dice ("ya es colaborador del centro") y no se invita.

Ningún endpoint del portal acepta
`personaId`; los ids de turno que recibe se validan contra la persona resuelta y, si no son
suyos, responde **404**.

### 5.5 Endpoints del paciente

| Método y ruta | Qué devuelve / hace |
|---|---|
| `GET /portal/inicio` | nombre, centro (con marca), próximo turno, resumen de tratamiento y de clases, política vigente |
| `GET /portal/turnos?cuando=proximos\|pasados` | turnos propios en todas las sedes: fecha, hora, servicio, profesional, sede y dirección, estado, si se puede cancelar y hasta cuándo |
| `GET /portal/ofertas` | sedes y ofertas reservables (`portal_oferta` ∩ ofertas activas) |
| `POST /portal/disponibilidad` | huecos libres de una oferta en un rango, opcionalmente por profesional |
| `POST /portal/turnos` | reserva (`Idempotency-Key` obligatoria) |
| `POST /portal/turnos/{id}/cancelacion` | cancela un turno propio |
| `GET /portal/tratamientos` | por caso activo o reciente: nombre del caso tal como figura, estado, por oferta del plan vigente: sesiones realizadas / previstas; próximo turno del caso |
| `GET /portal/clases` | inscripciones vigentes, asistencias de los últimos 90 días, pases con saldo y vencimiento |

`/portal/tratamientos` usa `clinical.spi` (`CasoDirectory`, `PlanVigenteDirectory`,
`RealizadoEnElCasoProbe`). No expone diagnóstico, objetivos, notas ni versiones del plan: sólo
conteos y estado. Por no llevar contenido clínico no pide justificación de acceso; la consulta se
audita como lectura del titular.

### 5.6 Reserva y cancelación

`scheduling.spi` gana un puerto, `AutogestionDeTurnos` (reservar, cancelar, turnos de la persona,
huecos), **implementado dentro de `scheduling`** sobre el mismo camino que usa recepción
(`TurnoService`/`RevalidadorDeSlot`, lock de `agenda_sede`, `READ_COMMITTED`). No es un segundo
camino de escritura: es otra puerta de entrada al mismo. Diferencias con la de staff:

- no evalúa `turno:manage`; la autorización ya la hizo `TitularDelPortal`;
- `origen = PORTAL`, valor **nuevo** de `OrigenDeTurno` (`PACIENTE` ya significa "recepción
  empezó la reserva desde la ficha" y reusarlo marcaría mal los turnos existentes);
  `OrigenDeCancelacion.PACIENTE` sí se reusa; actor = la cuenta del paciente;
- **nunca** crea sobreturno ni fuerza nada: sin lugar es 409 `slot-no-disponible`;
- no permite series ni traslados.

Reglas que valida `portal` antes de llamar (todas con su `problemType`, declarado en el contrato):

| Regla | Respuesta |
|---|---|
| oferta no habilitada para el portal | 409 `portal-oferta-no-reservable` |
| menos de `anticipacion_minima_horas` o más de `dias_hacia_adelante` | 409 `portal-fuera-de-ventana` |
| ya tiene `max_turnos_futuros` turnos vivos | 409 `portal-tope-de-turnos` |
| cancelar con menos de `cancelacion_hasta_horas` | 409 `portal-cancelacion-fuera-de-plazo` (el mensaje dice que llame al centro) |
| turno en un estado que no admite cancelación (ya recibido, en atención, etc.) | 409 el que ya devuelve la cancelación |

**Qué cuenta el tope.** Sólo los turnos futuros vivos **reservados desde el portal**
(`origen = PORTAL`), en toda la organización. Los que cargó recepción (una serie de diez sesiones,
por ejemplo) no cuentan: si contaran, quien está en tratamiento no podría reservar nunca. Se
cuenta dentro de la transacción de la reserva, después del lock de `agenda_sede`. Ese lock es por
sede: dos reservas simultáneas en dos sedes distintas pueden pasar el tope por uno. Se acepta; es
un límite de cortesía, no un invariante, y no justifica una fila-lock por paciente.

**Cobertura.** La primera de `CoberturasAplicablesDirectory` para la persona y la práctica
principal de la oferta (la lista ya viene ordenada, principal primero); si la lista está vacía o
la oferta no declara prácticas, particular. Recepción la corrige al recibir. Se construye sobre el
`spi` de hoy; si `akine-coberturas-reglas` lo cambia, se adapta al rebasear. El cobro previo del
centro no cambia: se resuelve en recepción.

**Caso y plan.** "Compatible" = caso activo cuyo plan vigente tiene un ítem para esa oferta.

- Exactamente un caso compatible → la reserva lleva `casoId` y `planId`, como las de recepción:
  gasta sesiones del plan y aparece en `/portal/tratamientos`. Si el plan no tiene sesiones
  disponibles, 409 `portal-plan-sin-sesiones` (mensaje: consultá con tu profesional).
- Ninguno o más de uno → reserva sin caso ni plan.
- Si la oferta exige caso (`requiereCasoClinico`) y no hay exactamente uno compatible, la oferta
  **no aparece** en `/portal/ofertas`. Hoy esa exigencia sólo se controla al iniciar la sesión;
  acá se adelanta para no dar un turno que después no se puede atender.

**Avisos.** Reservar y cancelar disparan los correos de turno existentes (con el enlace a Google
Calendar). Recepción ve el turno en la agenda con la marca de origen "Paciente".

### 5.7 Configuración del centro (staff)

`GET/PUT /api/v1/organizacion/portal` (`tenant:update`, sólo `ORG_ADMIN`): política y lista de
ofertas habilitadas. Auditado.

## 6. Frontend

### 6.1 Portal

- `features/portal`, cargado lazy bajo `/portal`, con **shell propio**: sin barra lateral de
  staff, cabecera con la marca del centro, navegación inferior de cuatro destinos — Inicio,
  Turnos, Tratamiento, Clases — y "Mi cuenta" (cerrar sesión, cambiar contraseña, instalar).
- Pensado para 375 px primero; en escritorio, columna centrada. Tokens y componentes `shared`
  existentes; claro y oscuro; WCAG AA; objetivos táctiles de 44 px.
- **Reservar** es un flujo de tres pasos en una pantalla: sede y servicio → día → horario (con
  profesional). Confirmación con resumen y "Agregar a Google Calendar".
- **Cancelar** pide confirmación y muestra hasta cuándo se podía; fuera de plazo, el botón no
  está y se muestra el teléfono del centro.
- Estados vacíos con texto útil ("Todavía no tenés turnos. Reservá el primero.").

```
┌──────────────────────────────┐
│ [logo] Centro Demo        ⚙ │
├──────────────────────────────┤
│ Hola, Ana                    │
│ ┌──────────────────────────┐ │
│ │ Próximo turno            │ │
│ │ Mar 02/12 · 10:30        │ │
│ │ Kinesiología · Lic. Paz  │ │
│ │ Sede Centro  [Cancelar]  │ │
│ └──────────────────────────┘ │
│ [ Reservar turno ]           │
│ Tratamiento  6 de 10 sesiones│
│ Clases       Pilates · 4 créd│
├──────────────────────────────┤
│ Inicio Turnos Tratam. Clases │
└──────────────────────────────┘
```

### 6.2 Aterrizaje y guardas

- `landingGuard`: si el contexto activo es una membership `PACIENTE` → `/portal`. Una cuenta que
  además es staff elige en el selector de contexto, como hoy.
- Guard nuevo en `/portal/**` (exige contexto `PACIENTE`) y su recíproco: un contexto `PACIENTE`
  que entra a una ruta de staff va a `/portal`, no a `/sin-permiso`.
- El formulario de aceptar invitación pide el documento cuando la invitación es de paciente.

### 6.3 PWA

- `@angular/service-worker`, `ngsw-config.json`, `manifest.webmanifest`, íconos (192, 512 y
  maskable) y metadatos de iOS. `start_url: /`, que el aterrizaje resuelve por rol; así también
  el staff puede instalar la app en la tablet.
- El service worker **sólo** precachea el esqueleto de la aplicación. **Ninguna respuesta de
  `/api` se guarda en caché**: son datos de salud. Sin conexión: aviso y reintento.
- Aviso de versión nueva ("Hay una actualización · Recargar").
- "Instalar la app" en Mi cuenta: usa `beforeinstallprompt` donde existe y, en iOS, muestra los
  dos pasos de "Agregar a inicio".
- El manifest es estático: la app instalada se llama "AKINE"; la marca del centro se ve adentro.
- **Presupuesto:** nada del portal ni del registro del service worker puede sumar al chunk
  inicial más de lo que hay de margen (1,5 kB). Si no entra, se mueve código existente a un chunk
  diferido antes que subir el tope.

### 6.4 Pantallas de staff

- Organización → **Portal del paciente**: interruptor, invitar al dar de alta, las cuatro reglas
  y la lista de servicios reservables.
- Ficha de la persona: bloque "Portal" con el estado (sin invitar · invitado el … · activo desde
  … · revocado) y las acciones Invitar, Reenviar, Revocar. Si falta el correo, lo dice.
- Agenda: marca de origen "Paciente" en el detalle del turno.
- Ficha de ayuda nueva en el manual para la pantalla de configuración (regla §4 de cada repo).

## 7. Restricciones

- Reglas fijadas del proyecto: fila-lock en transacción aparte, mutaciones que serializan en
  `READ_COMMITTED`, `save()` antes del flush devuelve la versión vieja, 204 con
  `produces = application/json`, excepciones del módulo en su propio advice, `operationId` sin
  duplicar, todo `problemType` nuevo declarado en el contrato (gate del frontend).
- Pisos de JaCoCo por módulo: el módulo nuevo necesita `@WebMvcTest` de sus controllers; los
  tests de integración no cuentan para el piso del controller.
- `SanitizedPayloadTest` lista las claves de los correos de forma exacta: el correo nuevo la
  cambia.
- Cobertura de ramas del frontend en 80,07 % contra 80 %: el portal tiene que traer sus specs.

## 8. Verificación mínima

Pocos tests, los que protegen lo que no puede fallar:

1. **Aislamiento:** el paciente A no ve ni cancela un turno de B (404), y con rol `PACIENTE` los
   endpoints de staff siguen en 403.
2. **Reserva:** la última plaza con dos pacientes a la vez la gana uno; tope de turnos futuros
   bajo concurrencia; nunca sobreturno.
3. **Invitación:** documento incorrecto no activa; cinco intentos cancelan; perfil desactivado
   revoca el acceso.
4. **Plan:** memberships `PACIENTE` no consumen cupo.
5. En navegador a 375 px, claro y oscuro: ingreso, reservar, cancelar, instalación.

## 9. Orden de trabajo

1. **Backend, acceso:** `V66`, módulo `portal`, invitación, aceptación con documento, revocación,
   configuración del centro, `TitularDelPortal`.
2. **Backend, lecturas y turnos:** `activity.spi`, `AutogestionDeTurnos`, los ocho endpoints,
   contrato `0.210.0`.
3. **Frontend:** cliente regenerado, shell del portal y cuatro pantallas, guardas, pantallas de
   staff, PWA.
4. Un PR por repo, misma rama, el del backend primero.

## 10. Decisiones de quien escribe, a confirmar

1. Confirmar el **documento** al aceptar la invitación.
2. Portal **apagado por defecto** y ninguna oferta reservable hasta que el centro la marque.
3. Defaults de la política: 2 h de anticipación, 24 h para cancelar, 3 turnos futuros, 30 días.
4. Una cuenta = una persona por centro (sin menores a cargo en esta versión).
5. Tratamiento como **conteos y estado**, sin contenido clínico y sin justificación de acceso.
6. Cobertura por defecto al reservar; si es ambigua, particular y corrige recepción.
7. Oferta que exige caso: sólo reservable con exactamente un caso activo compatible.
8. Clases sólo lectura.
9. PWA sobre toda la app (`start_url: /`), sin caché de API, sin push.
10. Membership `PACIENTE` a nivel organización, fuera de los topes del plan.
11. Tablas del portal en su propio módulo, sin columnas nuevas en tablas ajenas.
12. Filtro de lista blanca para el rol `PACIENTE` en vez de revisar cada endpoint de staff.
13. Personal que también es paciente de su centro: sin portal en esta versión.
14. Sin documento cargado no hay invitación.
15. El tope de turnos cuenta sólo los reservados desde el portal, en todo el centro.
16. La reserva se asocia al caso y al plan cuando hay exactamente uno que incluye ese servicio, y
    gasta sesiones del plan.
17. Origen nuevo `PORTAL` para los turnos.

Decidido por el usuario además de §4: "Invitar a los pacientes actuales" en bloque (§5.3).

## 11. Lo que queda para quien implementa

- Forma exacta de los puertos `spi` nuevos y de los DTO.
- Si la invitación de paciente necesita una columna en `colaborador_invitacion` o alcanza con
  `portal_acceso.invitacion_id` y el `role_code`.
- Cómo se marca "origen Paciente" en las vistas de agenda existentes.
- Íconos de la PWA y textos de las pantallas (voseo, sin jerga).

## 12. Registro de implementación del backend (01/12/2026)

Lo que cambió respecto de este diseño al implementarlo. El detalle de cada decisión está en el
ledger de la rama (`Ruling:`).

- **Rutas de staff:** la configuración vive en `/api/v1/organizations/{orgId}/portal` (y
  `/invitacion-en-bloque`), siguiendo la convención del resto de la API.
- **Correo:** se reusa el tipo `INVITACION_COLABORADOR` con la clave `paraPaciente`; un tipo nuevo
  obligaba a replicar el trato especial que ya tiene en tres clases de `identity`.
- **Documento:** se verifica en un paso aparte, antes de aceptar, para que el intento fallido quede
  contado aunque la aceptación no ocurra; la aceptación vuelve a mirarlo como segunda barrera.
- **Revocado con sesión abierta:** el filtro de contexto responde **404** (la membership ya no
  existe) antes de llegar al portal; el web trata 403 y 404 de `/portal` como "sin acceso".
- **Profesional:** si la reserva no lo trae y la oferta lo exige, se toma el del horario libre.
- **Fuera del portal:** ofertas grupales (las clases son de solo lectura) y casos ya cerrados en el
  tratamiento (`ContextoClinicoDeAgenda` sólo expone los activos).
- **Origen:** `TurnoResponse.origen` nuevo; `TurnoDelDia` no lo lleva.
- **Contrato 0.210.0:** 16 operaciones nuevas (498 → 514).
