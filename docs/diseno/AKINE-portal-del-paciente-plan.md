# Portal del paciente — plan de implementación

> **Para agentes:** usar `superpowers:subagent-driven-development` (recomendado) o
> `superpowers:executing-plans`, tarea por tarea. Los pasos usan casillas (`- [ ]`).

**Objetivo:** el paciente con perfil vigente recibe una invitación, entra con correo y contraseña a
`/portal` (PWA instalable) y ve sus turnos, reserva y cancela, ve el avance de su tratamiento y sus
clases.

**Arquitectura:** módulo nuevo `com.akine.portal` con API propia `/api/v1/portal/**` que resuelve la
persona desde la cuenta y nunca recibe `personaId`. Lo que necesita de otros módulos entra por
puertos `spi` nuevos, implementados en el módulo dueño sin el chequeo de permisos de staff. En
`appKine-web`, rutas lazy `/portal/*` con shell propio y service worker de Angular.

**Stack:** Java 21 · Spring Boot 4.1 · PostgreSQL 18 · Flyway · springdoc · ArchUnit ·
Angular 22 (zoneless, OnPush, signals) · `@angular/service-worker` · Vitest · Playwright.

**Diseño:** `docs/diseno/AKINE-portal-del-paciente.md` (aprobado el 30/11/2026). Ejecutor: leer los
dos.

## Restricciones globales

- Rama `akine-portal-paciente` en los dos repos. Backend en `wt-API-PORTAL`, frontend en
  `wt-WEB-PORTAL` (crearlo al llegar a la tarea W1; `node_modules` como enlace: ver el aviso de
  `worktree remove` en `AKINE/CLAUDE.md`).
- Migración **`V66`**, contrato **`0.209.0`**. `main` está en `V64`/`0.207.0` y
  `akine-coberturas-reglas` tiene `V65`/`0.208.0`. Al rebasear, confirmar los dos números.
- Versión del contrato en tres lugares: `pom.xml:43`, `application.yml:183`,
  `openapi/akine-api.yaml:11`. En el web: `src/environments/environment.ts` `contractVersion`.
- `portal` no importa `application` de ningún otro módulo (`ModuleArchitectureTest`): sólo `spi`.
- Toda tabla nueva lleva `organization_id NOT NULL`, constraints con el nombre de la tabla adelante
  y `COMMENT ON` con "Propietario: modulo portal".
- Cada `problemType` nuevo va en `platform/spi/problem/ProblemType.java` y en
  `appKine-web/src/app/core/models/problemas-del-contrato.ts`.
- 204 sin cuerpo con `produces` que incluya `application/json`. Excepciones de `portal` en
  `PortalProblemHandler`, nunca en `GlobalExceptionHandler`.
- Sin TDD (preferencia del usuario): código primero, después el test de la regla. Localmente se
  corre **sólo** el test de la tarea; la suite es del CI (`CLAUDE.md` §4 de cada repo).
- Web: sin hex fuera de `design-system.css`, claro y oscuro, AA, 375 px sin desborde, objetivos
  táctiles de 44 px, sin `localStorage`/`sessionStorage`, sin imports entre features.
- **Bundle inicial ≤ 460 kB** (hoy 458,43). Nada del portal en el chunk inicial.
- Textos en voseo, sin jerga ("Reservá", "Tu próximo turno").

## Foco de revisión

Lo que el diseño implica y ninguna prueba "natural" de la tarea cubre:

1. **Id ajeno:** el paciente A manda el `turnoId` de B a cancelar → 404, y B sigue igual.
   *(Test en B10.)*
2. **Rol `PACIENTE` contra endpoints de staff que autorizan sólo por pertenencia**
   (`GET .../ofertas`, habilitaciones, precios) → 403. *(Test en B7.)*
3. **Última plaza y tope bajo concurrencia:** dos pacientes por el último lugar → uno 201, otro
   409; un paciente con dos reservas simultáneas y tope 1 en la misma sede → una sola; el portal
   nunca crea sobreturno. *(ITs en B8 y B10.)*
4. **Perfil dado de baja o acceso revocado con la sesión abierta** → el próximo pedido a
   `/portal/**` da 403 `portal-sin-acceso` y el web vuelve al ingreso con aviso. *(Test en B7, spec
   en W1.)*
5. **Horas de corte en la zona de la sede:** turno a las 00:30 del día siguiente, plazo de
   cancelación de 24 h y reserva a 2 h se calculan sobre `Instant`; la pantalla muestra la hora de
   la sede del turno, no la del teléfono. *(Test en B10, spec en W2.)*

---

## Parte B — backend (`wt-API-PORTAL`)

### Tarea B1: tablas y dominio del portal

**Archivos:**
- Crear: `src/main/resources/db/migration/V66__portal_del_paciente.sql`
- Crear: `portal/domain/{PortalAcceso,EstadoDeAcceso,PortalPolitica,PortalOferta}.java`
- Crear: `portal/domain/port/PortalRepositoryPorts.java`
- Crear: `portal/infrastructure/{PortalAccesoRepository,PortalPoliticaRepository,PortalOfertaRepository}.java`
- Test: `src/test/java/com/akine/portal/infrastructure/PortalMigracionIT.java`

**Interfaces producidas:**
- `enum EstadoDeAcceso { INVITADO, ACTIVO, REVOCADO }`
- `PortalAcceso`: `invitar(orgId, personaId, email, invitacionId, actorId, ahora)` (constructor
  estático), `reinvitar(invitacionId, ahora)`, `activar(accountId, membershipId, ahora)`,
  `revocar(actorId, motivo, ahora)`, `registrarIntentoFallido()` → `int`, getters.
- `PortalPolitica.porDefecto(orgId)` con `habilitado=false, invitarAlActivar=true,
  anticipacionMinimaHoras=2, cancelacionHastaHoras=24, maxTurnosFuturos=3, diasHaciaAdelante=30`.
- Puertos: `Optional<PortalAcceso> vivoDeLaPersona(long org, long personaId)`,
  `Optional<PortalAcceso> activoDeLaCuenta(long org, long accountId)`,
  `Optional<PortalAcceso> porInvitacion(long org, long invitacionId)`, `save`;
  `Optional<PortalPolitica> de(long org)`, `save`;
  `Set<Long> ofertasReservables(long org)`, `reemplazarOfertas(long org, Set<Long> ofertaIds)`.

**Esquema `V66`:**
- `portal_acceso(id, organization_id, persona_id, email_normalizado varchar(320), estado
  varchar(16), invitacion_id, account_id, membership_id, intentos_fallidos int default 0,
  invitado_por_account_id, revocado_por_account_id, revocado_motivo varchar(280), version,
  created_at, updated_at)`.
  - `vivo_key bigint GENERATED ALWAYS AS (CASE WHEN estado <> 'REVOCADO' THEN persona_id END) STORED`
    y `UNIQUE (organization_id, vivo_key)`.
  - `cuenta_activa_key bigint GENERATED ALWAYS AS (CASE WHEN estado = 'ACTIVO' THEN account_id END) STORED`
    y `UNIQUE (organization_id, cuenta_activa_key)`.
  - `CHECK (estado in ('INVITADO','ACTIVO','REVOCADO'))`,
    `CHECK (estado <> 'ACTIVO' or (account_id is not null and membership_id is not null))`,
    `CHECK (estado <> 'REVOCADO' or revocado_motivo is not null)`.
- `portal_politica(organization_id PK, habilitado, invitar_al_activar,
  anticipacion_minima_horas int, cancelacion_hasta_horas int, max_turnos_futuros int,
  dias_hacia_adelante int, version, created_at, updated_at)` con `CHECK` de rangos: 0–168, 0–168,
  1–20, 1–180.
- `portal_oferta(organization_id, oferta_id, created_at)`, PK compuesta.

- [ ] Escribir la migración y las entidades, puertos y repositorios.
- [ ] Escribir `PortalMigracionIT`: los dos únicos parciales (segunda fila viva de la misma persona
      → violación; persona revocada → se puede volver a insertar) y el CHECK de `ACTIVO` sin cuenta.
- [ ] Correr: `./mvnw -o verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=PortalMigracionIT -Djacoco.skip=true` → PASS.
- [ ] Commit: `Portal del paciente: tablas y dominio (V66)`.

### Tarea B2: configuración del centro

**Archivos:**
- Crear: `portal/application/{ConfiguracionDelPortalService,ConfiguracionDelPortalView,OperatingActor,AuditEvents}.java`
- Crear: `portal/api/{ConfiguracionDelPortalController,PortalApiActor,PortalProblemHandler}.java`
- Crear: `portal/api/dto/{ConfiguracionDelPortalResponse,UpdateConfiguracionDelPortalRequest}.java`
- Test: `src/test/java/com/akine/portal/api/ConfiguracionDelPortalControllerTest.java` (`@WebMvcTest`)

**Interfaces producidas:**
- `record OperatingActor(long accountId, boolean platformAdmin, Long contextOrganizationId, Long consultorioId, String roleCode)`
  (copia del de `scheduling`, leído de `TenantContextHolder` por `PortalApiActor.current()`).
- `ConfiguracionDelPortalView leer(OperatingActor)`;
  `ConfiguracionDelPortalView actualizar(OperatingActor, ActualizacionDePolitica, long expectedVersion)`
  con `record ActualizacionDePolitica(boolean habilitado, boolean invitarAlActivar, int anticipacionMinimaHoras, int cancelacionHastaHoras, int maxTurnosFuturos, int diasHaciaAdelante, Set<Long> ofertasReservables)`.
- `GET/PUT /api/v1/organizacion/portal`, `operationId` `getConfiguracionDelPortal` /
  `updateConfiguracionDelPortal`. Permiso `tenant:update` con `PermissionGuard`. Sin fila →
  devuelve `porDefecto`. Auditoría `PORTAL_CONFIGURACION_ACTUALIZADA` con los valores viejos y nuevos.
- Valida que cada oferta reservable exista y sea de la organización (iterando sedes vía
  `OfertaDirectory.find`); si no, 400 `validation-error`.

- [ ] Implementar servicio, controller, DTOs, actor y handler.
- [ ] Test del controller: sin `tenant:update` → 403; versión vieja → 409 `concurrent-modification`;
      `maxTurnosFuturos: 0` → 400.
- [ ] Correr: `./mvnw -o test -Dtest="com.akine.portal.**.*Test" -Djacoco.skip=true` → PASS.
- [ ] Commit: `Portal del paciente: configuración del centro`.

### Tarea B3: invitación de paciente en `identity`

**Archivos:**
- Crear: `identity/spi/{InvitacionAlPortal,VerificacionDeIdentidadDelPaciente,AceptacionDeInvitacionDePaciente}.java`
- Modificar: `identity/application/ColaboradorInvitacionService.java` (implementa
  `InvitacionAlPortal`; en `aceptar`, rama `PACIENTE`)
- Modificar: `identity/api/InvitacionPublicaController.java`, `identity/api/dto/AcceptInvitacionRequest.java`
  (campo `numeroDocumento` opcional ≤32), `InvitacionPreviewResponse` (para `PACIENTE`, `email`
  y `perfil` nulos)
- Modificar: `identity/domain/port/NotificationOutboxPort.java` (`INVITACION_AL_PORTAL`),
  `identity/infrastructure/OutboxNotificationBridge.java`, `notification/spi/NotificationType.java`
  (`INVITACION_AL_PORTAL(true)`), `notification/domain/EmailTemplates.java`
- Test: `identity/application/InvitacionDePacienteTest.java`, `notification/domain/EmailTemplatesTest.java`

**Interfaces producidas (en `identity.spi`):**
```java
public interface InvitacionAlPortal {
    long emitir(long organizationId, String email, long actorAccountId);   // devuelve invitacionId
    void reenviar(long organizationId, long invitacionId, long actorAccountId);
    void cancelar(long organizationId, long invitacionId, long actorAccountId, String motivo);
}
public interface VerificacionDeIdentidadDelPaciente {   // la implementa portal
    void verificar(long organizationId, long invitacionId, String numeroDocumento); // lanza si no coincide
}
public interface AceptacionDeInvitacionDePaciente {     // la implementa portal
    void aceptada(long organizationId, long invitacionId, long accountId, long membershipId);
}
```
- `emitir`: sin chequeo de `colaborador:manage` (lo hace portal), `role_code = PACIENTE`,
  `consultorio_id` nulo, mismo control de "ya es miembro" (`ColaboradorYaVinculadoException`) y de
  pendiente duplicada; encola `INVITACION_AL_PORTAL` con `datos = {organizacionNombre}`.
- `aceptar` con invitación `PACIENTE`: el **controller** llama a
  `verificacion.verificar(...)` antes de `service.aceptar` (transacción propia, no anidada); dentro
  de `aceptar`, **una sola** membership de organización (`consultorioId` nulo, sin el bucle por
  sedes), y después `aceptacion.aceptada(...)` en la misma transacción. Sin `numeroDocumento` → 400.
- Correo: asunto "Tu acceso a {organizacionNombre}", cuerpo con el enlace y "Vas a necesitar tu
  número de documento". `SanitizedPayload.CLAVES_PERMITIDAS` no cambia (reusa
  `organizacionNombre`).

- [ ] Implementar.
- [ ] Tests: aceptar `PACIENTE` sin documento → 400 y sin membership; con documento verificado → una
      membership con `consultorioId` nulo y `aceptada` invocado una vez; la vista previa de
      `PACIENTE` no trae email. Plantilla nueva en `EmailTemplatesTest`.
- [ ] Correr: `./mvnw -o test -Dtest="com.akine.identity.**.*Test,com.akine.notification.**.*Test" -Djacoco.skip=true` → PASS.
- [ ] Commit: `Invitación de paciente al portal en identity`.

### Tarea B4: memberships de paciente fuera de topes y listados

**Archivos:**
- Modificar: `organization/application/MembershipService.java:378-445` (`createFromInvitation`
  saltea `exigirCupoDeMiembros` si el rol es `PACIENTE`), `:191`, `:230` (listados sin `PACIENTE`)
- Modificar: `organization/application/TenantUsageCounter.java:61`,
  `organization/infrastructure/MembershipRepository.java:79` (query nueva
  `contarMiembrosActivosSinPacientes`), `domain/port/MembershipRepositoryPort.java:104`
  (`findAllByOrganizationIdAndRoleCodeNot`)
- Crear: `organization/spi/RevocacionDeAccesoDePaciente.java` (implementa `MembershipService`)
- Test: `organization/application/MembershipDePacienteTest.java` + `@WebMvcTest` si baja el piso de
  `organization` (0,97)

**Interfaces producidas:**
- `void revocar(long organizationId, long membershipId, long actorAccountId, String motivo)`:
  sólo para memberships `PACIENTE` (otra → `IllegalStateException`), sin chequeo de permisos,
  idempotente, audita `MEMBERSHIP_REVOKED`.

- [ ] Implementar.
- [ ] Tests: con el tope de miembros lleno, aceptar una invitación `PACIENTE` pasa; el conteo de
      `MAX_MIEMBROS_ACTIVOS` no incluye pacientes; el listado de colaboradores no los trae;
      `revocar` sobre un `PROFESIONAL` falla.
- [ ] Correr: `./mvnw -o test -Dtest="com.akine.organization.**.*Test" -Djacoco.skip=true` → PASS.
- [ ] Commit: `Memberships de paciente fuera de topes y listados`.

### Tarea B5: acceso individual, revocación y disparo al activar

**Archivos:**
- Crear: `person/spi/{PerfilDePacienteObserver,IdentidadDelPaciente}.java`
- Modificar: `person/application/PerfilPacienteService.java` (`activar` y `desactivar` llaman a
  los observadores), `person/application/PersonaService.java:314-321` (la baja también)
- Crear: `person/infrastructure/PersonIdentidadDelPaciente.java`
- Crear: `portal/application/{AccesoAlPortalService,AccesoAlPortalView}.java`,
  `portal/infrastructure/{VerificacionPorDocumento,ActivacionDelAcceso,InvitacionAlActivarPerfil}.java`
- Crear: `portal/api/AccesoAlPortalController.java` + DTOs
- Test: `portal/application/AccesoAlPortalServiceTest.java`, `portal/AccesoAlPortalIT.java`

**Interfaces:**
- Consume: `InvitacionAlPortal`, `RevocacionDeAccesoDePaciente`, `PacienteDirectory`,
  `ContactoDirectory`.
- Produce (en `person.spi`):
  ```java
  public interface PerfilDePacienteObserver {
      void activado(long organizationId, long personaId, long actorAccountId);
      void desactivado(long organizationId, long personaId, long actorAccountId, String motivo);
  }
  public interface IdentidadDelPaciente {
      boolean documentoCoincide(long organizationId, long personaId, String numeroDocumento); // por documento_clave
      boolean tieneDocumento(long organizationId, long personaId);
  }
  ```
- `AccesoAlPortalService`:
  - `AccesoAlPortalView estado(OperatingActor, long personaId)`
  - `AccesoAlPortalView invitar(OperatingActor, long personaId)`
  - `AccesoAlPortalView reenviar(OperatingActor, long personaId)`
  - `AccesoAlPortalView revocar(OperatingActor, long personaId, String motivo)`
  - `Optional<ResultadoDeInvitacion> invitarSiCorresponde(long org, long personaId, long actorId)` —
    la usan el observador y la tarea B6.
  - `AccesoAlPortalView` = `(EstadoParaLaFicha estado, String email, Instant invitadoEn, Instant activoDesde, Instant revocadoEn, String motivoSinInvitar)`;
    `EstadoParaLaFicha { SIN_INVITAR, INVITADO, ACTIVO, REVOCADO }`;
    `motivoSinInvitar ∈ {SIN_EMAIL, SIN_DOCUMENTO, YA_ES_COLABORADOR, PORTAL_APAGADO, SIN_PERFIL}` o nulo.
- Endpoints (`paciente:manage`, sede del contexto): `GET/POST /api/v1/personas/{personaId}/portal`
  (`getAccesoAlPortal`, `invitarAlPortal`), `POST .../portal/reenvio` (`reenviarInvitacionAlPortal`),
  `POST .../portal/revocacion` con `{motivo}` (`revocarAccesoAlPortal`).
- Problemas nuevos (409): `portal-apagado`, `portal-sin-email`, `portal-sin-documento`,
  `portal-ya-es-colaborador`, `portal-acceso-existente`.
- `InvitacionAlActivarPerfil.activado`: política habilitada + `invitarAlActivar` → llama a
  `invitarSiCorresponde`; **atrapa** toda excepción de negocio y la loguea (no hace fallar el
  alta). `desactivado` → revoca con motivo "Perfil de paciente desactivado".
- `VerificacionPorDocumento.verificar`: no coincide → `intentos_fallidos + 1`; al llegar a 5, cancela
  la invitación y deja el acceso `REVOCADO` con motivo "Demasiados intentos"; lanza
  `DocumentoNoCoincideException` → 400 `portal-documento-no-coincide`. Corre en su propia
  transacción **y commitea antes de lanzar** (el contador no se pierde con el rollback).
- `ActivacionDelAcceso.aceptada` → `acceso.activar(accountId, membershipId)`.

- [ ] Implementar `person.spi`, observadores y `portal`.
- [ ] Tests: activar perfil con portal apagado no invita; con email y documento invita una vez;
      sin documento → estado `SIN_INVITAR/SIN_DOCUMENTO`; activar perfil cuando el correo es de un
      colaborador → el alta del perfil **no** falla; cinco documentos errados → acceso revocado;
      dar de baja a la persona revoca el acceso y la membership.
- [ ] Correr el unitario y `AccesoAlPortalIT` → PASS.
- [ ] Commit: `Acceso al portal: invitación, verificación y revocación`.

### Tarea B6: invitación en bloque

**Archivos:**
- Crear: `portal/application/InvitacionEnBloqueService.java`,
  `portal/infrastructure/InvitacionEnBloqueJob.java`
- Modificar: `V66` (tabla `portal_invitacion_en_bloque(id, organization_id, estado, total,
  invitados, salteados_sin_email, salteados_sin_documento, salteados_otros, pedido_por_account_id,
  iniciado_en, terminado_en, version, created_at, updated_at)`), `ConfiguracionDelPortalController`
- Crear: `person/spi/PacientesVigentesDirectory.java` (`List<Long> personasConPerfilVigente(long org, long despuesDeId, int limite)`)
- Test: `portal/InvitacionEnBloqueIT.java`

**Interfaces producidas:**
- `POST /api/v1/organizacion/portal/invitacion-en-bloque` → 202 con el pedido
  (`iniciarInvitacionEnBloque`); `GET .../invitacion-en-bloque` → el último
  (`getInvitacionEnBloque`). `tenant:update`. Con un pedido `EN_CURSO` → 409
  `portal-invitacion-en-bloque-en-curso`. Portal apagado → 409 `portal-apagado`.
- El job (`@Scheduled`, cada 30 s) toma un pedido `EN_CURSO` con `FOR UPDATE SKIP LOCKED`,
  procesa tandas de **50** personas por `invitarSiCorresponde` en una transacción por tanda, y
  guarda el cursor (`ultimo_persona_id`, agregar la columna).

- [ ] Implementar.
- [ ] IT: 120 pacientes (7 sin email, 3 sin documento, 10 ya invitados) → 100 invitados, contadores
      correctos; correrlo dos veces no reinvita.
- [ ] Correr el IT → PASS.
- [ ] Commit: `Portal: invitar a los pacientes actuales en bloque`.

### Tarea B7: titular del portal y lista blanca del rol

**Archivos:**
- Crear: `portal/application/TitularDelPortal.java` (+ `record Titular(long organizationId, long accountId, long personaId, PortalPolitica politica)`)
- Crear: `portal/infrastructure/{SoloPortalParaPacientesInterceptor,PortalWebConfig}.java`
- Test: `portal/infrastructure/SoloPortalParaPacientesInterceptorTest.java`, `portal/AislamientoDelPortalIT.java`

**Interfaces producidas:**
- `Titular TitularDelPortal.exigir(OperatingActor)`: rol `PACIENTE` + acceso `ACTIVO` de la cuenta +
  política habilitada + `PacienteDirectory.find(...).esPacienteVigente()`. Si falla →
  `PortalSinAccesoException` → 403 `portal-sin-acceso`.
- Interceptor (patrón de `TerminosPendientesInterceptor`, registrado en `/api/**`, con
  `ObjectProvider`): si `TenantContextHolder.current().roleCode()` es `PACIENTE` y la ruta no
  empieza con ninguna de `/api/v1/portal/`, `/api/v1/me`, `/api/v1/auth/`, `/api/v1/terms`,
  `/api/v1/version`, ni es `GET /api/v1/organizations/{orgId}/marca` (y su logo) → 403 `forbidden`.

- [ ] Implementar.
- [ ] IT con una cuenta `PACIENTE` real: `GET .../consultorios/{c}/ofertas` → 403 (hoy 200);
      `GET /api/v1/portal/inicio` → 200; revocar el acceso y repetir → 403 `portal-sin-acceso`;
      `GET` de la marca → 200.
- [ ] Correr los dos tests → PASS.
- [ ] Commit: `Portal: titular y lista blanca del rol paciente`.

### Tarea B8: autogestión de turnos en `scheduling`

**Archivos:**
- Crear: `scheduling/spi/{AutogestionDeTurnos,TurnoDelPaciente,HorarioLibre,ReservaDelPaciente}.java`
- Crear: `scheduling/application/AutogestionDeTurnosService.java` (mismo paquete que
  `TurnoService` para reusar `SesionesDelPlan`, `RevalidadorDeSlot`, `BloqueoDeAgenda`)
- Modificar: `scheduling/domain/OrigenDeTurno.java` (`PORTAL`), `TurnoService.java` (extraer el
  cuerpo de la reserva después de `exigirGestion` a un método de paquete que reciban los dos),
  `CicloDeTurnoService.java` (idem con `aplicarCancelacion`)
- Modificar: `scheduling/domain/port/SchedulingRepositoryPorts.java:177` +
  repositorio: `findDeLaPersonaEnOrganizacion(long org, long personaId, Instant desde, Instant hasta)`,
  `contarFuturosDeLaPersonaPorOrigen(long org, long personaId, OrigenDeTurno origen, Instant ahora)`
- Modificar: `scheduling/api/dto/{TurnoResponse,TurnoDelDiaResponse}` — campo `origen`
- Test: `scheduling/application/AutogestionDeTurnosServiceTest.java`, `scheduling/AutogestionConcurrenteIT.java`

**Interfaces producidas (en `scheduling.spi`):**
```java
public interface AutogestionDeTurnos {
    List<TurnoDelPaciente> turnosDe(long organizationId, long personaId, Instant desde, Instant hasta);
    List<HorarioLibre> horariosLibres(long organizationId, long consultorioId, long ofertaId,
                                      Long profesionalId, LocalDate desde, LocalDate hasta);
    TurnoDelPaciente reservar(ReservaDelPaciente reserva);
    TurnoDelPaciente cancelar(long organizationId, long personaId, long turnoId, long accountId);
}
public record ReservaDelPaciente(long organizationId, long consultorioId, long ofertaId, long personaId,
        long accountId, Instant inicio, Long profesionalId, Long coberturaId, Long casoId, Long planId,
        int maxTurnosFuturos, String idempotencyKey) {}
public record TurnoDelPaciente(long id, long consultorioId, String consultorioNombre, String direccion,
        String timezone, long ofertaId, String ofertaNombre, String profesionalNombre,
        Instant inicio, Instant fin, String estado, String origen, Long casoId) {}
public record HorarioLibre(Instant desde, Instant hasta, Long profesionalId, String profesionalNombre) {}
```
- `reservar`: misma transacción `READ_COMMITTED` y lock de `agenda_sede` que la reserva de staff,
  **nunca** sobreturno, `origen = PORTAL`, actor = la cuenta. Después del lock cuenta
  `contarFuturosDeLaPersonaPorOrigen(..., PORTAL, ahora)`; si `>= maxTurnosFuturos` → 409
  `portal-tope-de-turnos`. Con plan: `SesionesDelPlan.exigirDisponibles` → 409 `plan-sin-sesiones`
  (el portal lo traduce, ver B10). Misma `Idempotency-Key` → mismo turno.
- `cancelar`: turno de otra persona → `TurnoNoEncontradoException` (404); `OrigenDeCancelacion.PACIENTE`;
  manda el aviso de siempre. El plazo lo valida portal (B10), no `scheduling`.
- `horariosLibres`: el motor de `DisponibilidadDeTurnosService` sin `TURNO_READ`, limitado a 60
  horarios.

- [ ] Extraer los cuerpos sin cambiar el comportamiento de staff (los tests de `TurnoService`
      existentes no se tocan).
- [ ] Implementar `AutogestionDeTurnosService` y las consultas.
- [ ] Tests unitarios: cancelar turno ajeno → 404; reservar con tope alcanzado → 409; turnos de
      recepción no cuentan para el tope.
- [ ] `AutogestionConcurrenteIT`: dos personas por el último cupo → uno solo; misma persona, dos
      reservas simultáneas en la misma sede con tope 1 → una sola.
- [ ] Correr: unitarios de `scheduling` y el IT → PASS.
- [ ] Commit: `Autogestión de turnos para el portal en scheduling`.

### Tarea B9: lecturas de clases por persona

**Archivos:**
- Crear: `activity/spi/{ActividadDePersona,InscripcionDePersona,AsistenciaDePersona,PaseDePersona}.java`
- Crear: `activity/infrastructure/ActivityActividadDePersona.java`
- Modificar: `activity/domain/port/ActivityRepositoryPorts.java` y repositorios: inscripciones
  vivas de la persona con clase futura (join `clase_programada`), asistencias de la persona en
  `[desde, hasta)`.

**Interfaces producidas:**
```java
public interface ActividadDePersona {
    List<InscripcionDePersona> inscripcionesVigentes(long organizationId, long personaId, Instant ahora);
    List<AsistenciaDePersona> asistencias(long organizationId, long personaId, Instant desde, Instant hasta);
    List<PaseDePersona> pases(long organizationId, long personaId, LocalDate hoy);
}
public record InscripcionDePersona(long claseId, String titulo, long consultorioId, Instant inicio, Instant fin, String estado, Integer posicionEspera) {}
public record AsistenciaDePersona(long claseId, String titulo, Instant inicio, String resultado) {}
public record PaseDePersona(long id, String nombre, String tipo, int creditosDisponibles, LocalDate vigenciaHasta, String estado, boolean vigente) {}
```
- `pases` usa `findDePersona` (todas las sedes) y la regla de `PaseView.de` para `vigente`; sólo
  devuelve `ACTIVO` y los terminados en los últimos 90 días.

- [ ] Implementar.
- [ ] Test de repositorio (IT chico) para las dos consultas nuevas.
- [ ] Commit: `Lecturas de clases por persona para el portal`.

### Tarea B10: endpoints del paciente — inicio y turnos

**Archivos:**
- Crear: `portal/application/{TurnosDelPortalService,InicioDelPortalService,ReglasDelPortal,CasoParaReservar}.java`
- Crear: `portal/api/{PortalTurnosController,PortalInicioController}.java` + DTOs con prefijo
  `Portal` (evita choques en `SchemaNameCollisionTest`)
- Crear: `offering/spi` — método `List<OfertaSnapshot> activasDeLaOrganizacion(long org)` en
  `OfertaDirectory` (hoy sólo por sede) y `organization/spi/ConsultorioDirectory.activasDe(long org)`
- Test: `portal/application/ReglasDelPortalTest.java`, `portal/PortalTurnosIT.java`

**Interfaces:**
- Consume: `TitularDelPortal.exigir`, `AutogestionDeTurnos`, `OfertaDirectory`,
  `PracticasDeOfertaDirectory.practicaPrincipal`, `CoberturasAplicablesDirectory`,
  `ContextoClinicoDeAgenda.casosActivosDe`, `ConsultorioDirectory`, `OrganizationDirectory`.
- Endpoints (`operationId` entre paréntesis):
  - `GET /api/v1/portal/inicio` (`getInicioDelPortal`) → nombre, organización, próximo turno,
    resumen de tratamiento (casos activos con realizadas/planificadas totales), resumen de clases
    (próxima clase, créditos vigentes), política (sólo los cuatro números).
  - `GET /api/v1/portal/turnos?cuando=PROXIMOS|PASADOS` (`listarTurnosDelPortal`) → próximos:
    `[ahora, ahora + 365 d)` ascendente; pasados: últimos 180 días descendente, máx. 50. Cada uno con
    `cancelable` y `cancelableHasta`.
  - `GET /api/v1/portal/ofertas` (`listarOfertasDelPortal`) → `portal_oferta` ∩ activas, agrupadas
    por sede, **sin** las que exigen caso sin exactamente un caso compatible.
  - `POST /api/v1/portal/disponibilidad` (`buscarDisponibilidadDelPortal`) `{ofertaId, desde, hasta, profesionalId?}`:
    recorta `[desde, hasta]` a `[ahora + anticipación, hoy + diasHaciaAdelante]`.
  - `POST /api/v1/portal/turnos` (`reservarTurnoDelPortal`) `{ofertaId, inicio, profesionalId?}`,
    header `Idempotency-Key` obligatorio → 201.
  - `POST /api/v1/portal/turnos/{turnoId}/cancelacion` (`cancelarTurnoDelPortal`) → 204.
- `ReglasDelPortal` (pura, testeable):
  - `void exigirVentana(Instant inicio, Instant ahora, PortalPolitica p)` → 409 `portal-fuera-de-ventana`.
  - `boolean cancelable(Instant inicio, Instant ahora, PortalPolitica p)` = `ahora.isBefore(inicio.minus(cancelacionHastaHoras))`.
  - `Optional<CasoParaReservar> casoCompatible(List<CasoAgendable> casos, long ofertaId)` = el único
    caso activo con plan vigente cuyo ítem tenga ese `ofertaId`; vacío si cero o más de uno.
- Reserva: oferta no reservable → 409 `portal-oferta-no-reservable`; cobertura = primera de
  `CoberturasAplicablesDirectory` para la práctica principal, o nula; `plan-sin-sesiones` →
  409 `portal-plan-sin-sesiones`. Cancelación fuera de plazo → 409
  `portal-cancelacion-fuera-de-plazo`.

- [ ] Implementar los `spi` de lectura por organización, los servicios y los controllers.
- [ ] `ReglasDelPortalTest`: turno a las 00:30 del día siguiente con 24 h de plazo; borde exacto de
      la anticipación; dos casos compatibles → vacío.
- [ ] `PortalTurnosIT`: paciente A cancela el turno de B → 404; reserva fuera de ventana → 409;
      reserva válida aparece en `listar` con `origen = PORTAL` y en la agenda de staff.
- [ ] Correr los dos → PASS.
- [ ] Commit: `Portal: inicio y turnos del paciente`.

### Tarea B11: endpoints del paciente — tratamiento y clases

**Archivos:**
- Crear: `portal/application/{TratamientoDelPortalService,ClasesDelPortalService}.java`,
  `portal/api/{PortalTratamientoController,PortalClasesController}.java` + DTOs
- Test: `portal/application/TratamientoDelPortalServiceTest.java`

**Interfaces:**
- `GET /api/v1/portal/tratamientos` (`listarTratamientosDelPortal`): por caso activo o cerrado en
  los últimos 90 días: `numeroCaso`, `estado`, por ítem del plan vigente `ofertaNombre`,
  `realizadas`, `planificadas`, y el próximo turno del caso (de `AutogestionDeTurnos.turnosDe`
  filtrado por `casoId`). **Nunca** `diagnosticoPresuntivo`, `objetivoTerapeutico` ni `objetivos`.
  Audita `PORTAL_TRATAMIENTO_CONSULTADO` (actor = cuenta del paciente, entidad = persona).
- `GET /api/v1/portal/clases` (`listarClasesDelPortal`): `inscripciones`, `asistencias` (90 días),
  `pases` de `ActividadDePersona`.

- [ ] Implementar.
- [ ] Test: la respuesta serializada de tratamientos no contiene las claves clínicas (assert sobre
      el JSON).
- [ ] Commit: `Portal: tratamiento y clases del paciente`.

### Tarea B12: contrato, manual y PR del backend

**Archivos:**
- Modificar: versión `0.209.0` en los tres lugares; `openapi/akine-api.yaml` regenerado.
- Crear: `src/main/resources/manual/portal-del-paciente.md` (`rutas: ["/organizacion/portal"]`,
  `permisos: [tenant:update]`, grupo Configuración); agregar el bloque "Portal" a la ficha de
  pacientes.
- Modificar: `docs/diseno/AKINE-portal-del-paciente.md` (§ "Registro" con lo que cambió al
  implementar).

- [ ] `./mvnw verify -Dakine.contract.update=true` (o sólo `OpenApiContractIT` con la bandera) →
      contrato regenerado, sin `operationId` repetido (`grep -cE '^\s+operationId:'` sube en 14).
- [ ] `./mvnw -o test -Dtest=CargadorDelManualTest,ModuleArchitectureTest,CodingConventionsTest,SchemaNameCollisionTest -Djacoco.skip=true` → PASS.
- [ ] `/simplify` y `/code-review` sobre la rama.
- [ ] Push y PR `akine-portal-paciente` → `main`. Leer el CI; si cae un piso de JaCoCo, agregar el
      `@WebMvcTest` que falta (patrón conocido).

---

## Parte W — frontend (`wt-WEB-PORTAL`)

> El CI del web toma el contrato de `appKine-api` en `main`: el PR web queda verde recién cuando
> entra el del backend. Localmente, `api:generate` lee `../appKine-api/openapi/akine-api.yaml`:
> generar con el YAML de `wt-API-PORTAL` copiado ahí temporalmente, o apuntar el comando a la
> ruta del worktree sin commitear el cambio del script.

### Tarea W1: cliente, rol de la sesión y rutas

**Archivos:**
- Regenerar: `src/app/api/generated`; `environment.ts` `contractVersion: '0.209.0'`;
  `core/models/problemas-del-contrato.ts` con los 12 problemas nuevos.
- Modificar: `core/services/session.service.ts` — signal `rolDelContexto: Signal<string | null>`,
  asignado en `aplicarToken` desde `AccessTokenResponse.roleCode` (login, selección y refresh).
- Crear: `core/guards/paciente.guard.ts` (`pacienteGuard`: rol `PACIENTE` o vuelve a `RUTA_INICIO`),
  y en `context.guard.ts` el recíproco: contexto `PACIENTE` en ruta de staff → `/portal`.
- Modificar: `core/guards/landing.guard.ts` y
  `features/organization/pages/context-selector/context-selector-page.ts` (`irAlDestino`):
  `PACIENTE` → `/portal`.
- Modificar: `app.routes.ts` (ruta `portal` con `[authGuard, contextGuard, pacienteGuard]`,
  `loadComponent` del shell y `children: rutasPortal`; agregar `'portal'` a `SIN_PRIMEROS_PASOS`),
  `app.ts` (computed `esPortal` que apaga barra superior, lateral, asistente, manual y franjas).
- Crear: `features/portal/portal.routes.ts`, `features/portal/models/portal-errors.ts` (+ spec).
- Modificar: `core/interceptors/error.interceptor.ts` — un 403 `portal-sin-acceso` cierra sesión y
  manda a `RUTA_LOGIN` con aviso "Tu acceso al portal ya no está activo".

- [ ] Implementar.
- [ ] Specs: `landing.guard` con rol `PACIENTE` → `/portal`; `contextGuard` con `PACIENTE` en
      `/agenda` → `/portal`; `portal-errors` traduce los 12 tipos; 403 `portal-sin-acceso` →
      logout.
- [ ] Correr: `npx ng test --watch=false --no-coverage --include "src/app/core/**/*.spec.ts" --include "src/app/features/portal/**/*.spec.ts"` → PASS.
- [ ] `npm run build` → inicial ≤ 460 kB. Commit: `Portal: cliente 0.209.0, rol de la sesión y rutas`.

### Tarea W2: shell, inicio y mis turnos

**Archivos:**
- Crear: `features/portal/shell/portal-shell.{ts,html,css}` (cabecera con logo y nombre del centro
  desde `MarcaStore`, `<router-outlet>`, navegación inferior fija: Inicio, Turnos, Tratamiento,
  Clases; "Mi cuenta" en el menú de la cabecera).
- Crear: `features/portal/pages/inicio/inicio-page.*`, `features/portal/pages/turnos/turnos-page.*`,
  `features/portal/components/tarjeta-de-turno/tarjeta-de-turno.*`.
- Crear: `features/portal/pages/mi-cuenta/mi-cuenta-page.*` (cerrar sesión, cambiar contraseña
  reusando la ruta de `cuenta`, "Instalar la app" — ver W6).

**Comportamiento:**
- Turnos: pestañas Próximos / Pasados (`app-pestanas-internas`); tarjeta con día y hora **en la
  zona de la sede** (`timezone` del turno), servicio, profesional, sede con dirección y
  `enlaceVerEnGoogleMaps`, `enlaceAgregarAGoogleCalendar`, y "Cancelar" si `cancelable`; si no,
  "Para cancelar, llamá al centro" con el teléfono de la marca.
- Cancelar: `app-confirmacion-con-motivo` sin motivo obligatorio → `AvisosStore.exito("Turno cancelado")`.
- Estados vacíos con `app-estado-vacio` y la acción "Reservar turno".

- [ ] Implementar.
- [ ] Specs: la hora se muestra en la zona del turno aunque el navegador esté en otra; sin
      `cancelable` no hay botón.
- [ ] Commit: `Portal: shell, inicio y turnos`.

### Tarea W3: reservar

**Archivos:**
- Crear: `features/portal/pages/reservar/reservar-page.*`

**Comportamiento:** una pantalla, tres pasos con `app-asistente-de-pasos`:
1. Servicio (agrupado por sede, `app-opciones-en-tarjetas`).
2. Día: `app-navegador-de-fecha` acotado a la ventana; los días sin horarios se ven deshabilitados.
3. Horario: lista de horarios con el profesional; "Confirmar" muestra el resumen.
- `Idempotency-Key` generada una vez por intento de confirmación (`crypto.randomUUID()`), reusada en
  el reintento.
- 409 `slot-no-disponible` → aviso "Ese horario se acaba de ocupar" y recarga los horarios del día.
- Al confirmar: pantalla de éxito con "Agregar a Google Calendar" y "Ver mis turnos".

- [ ] Implementar.
- [ ] Spec: doble clic en Confirmar manda un solo pedido; 409 recarga los horarios.
- [ ] Commit: `Portal: reservar turno`.

### Tarea W4: tratamiento y clases

**Archivos:**
- Crear: `features/portal/pages/tratamiento/tratamiento-page.*`,
  `features/portal/pages/clases/clases-page.*`

**Comportamiento:**
- Tratamiento: por caso, "Caso N · En curso", barra de progreso por servicio (`realizadas` de
  `planificadas`, con el número en texto) y próximo turno del caso.
- Clases: próximas inscripciones (con "En lista de espera, puesto N" si corresponde), asistencias
  de los últimos 90 días (Presente / Tarde / Ausente con texto e ícono) y pases con créditos y
  vencimiento.

- [ ] Implementar. Commit: `Portal: tratamiento y clases`.

### Tarea W5: pantallas de staff y aceptación

**Archivos:**
- Crear: `features/organization/pages/portal/portal-page.*` (ruta `organizacion/portal`,
  `permissionGuard(PERMISO_TENANT_UPDATE)`); agregar `PORTAL` en
  `core/models/pestanas-de-organizacion.ts`.
  Contenido: interruptor, "Invitar al dar de alta", los cuatro números, servicios reservables
  (checkbox por oferta agrupadas por sede), "Invitar a los pacientes actuales" con el progreso del
  último pedido (refresca cada 5 s mientras `EN_CURSO`).
- Crear: `features/person/components/acceso-al-portal/acceso-al-portal.*` y montarlo en
  `ficha-de-persona-page.html` antes de "Documentación administrativa" (~l.283): estado, fechas,
  Invitar / Reenviar / Revocar (con motivo), y el `motivoSinInvitar` en texto.
- Modificar: `features/scheduling/flujo/detalle-de-turno-panel.html` (~l.173): "Reservado por el
  paciente desde el portal" cuando `origen === 'PORTAL'`.
- Modificar: `features/auth/pages/invitacion/invitacion-page.*`: si `roleCode === 'PACIENTE'`,
  oculta los campos profesionales, pide nombre y número de documento (obligatorio) y contraseña;
  traduce `portal-documento-no-coincide` ("El documento no coincide con el que tiene cargado el
  centro").

- [ ] Implementar.
- [ ] Specs: invitación de paciente exige documento; la ficha muestra "Sin correo: cargalo para
      invitar" con `SIN_EMAIL`.
- [ ] Commit: `Portal: configuración, ficha, agenda y aceptación de la invitación`.

### Tarea W6: PWA

**Archivos:**
- `npm i @angular/service-worker@^22.3.0`.
- Crear: `ngsw-config.json` — `assetGroups`: `app` (prefetch: `/index.html`, `/*.css`, `/*.js`,
  `/manifest.webmanifest`) y `iconos` (lazy: `/iconos/**`). **Sin `dataGroups`**: ninguna respuesta
  de `/api` se cachea. `navigationUrls` excluye `/api/**`.
- Crear: `public/manifest.webmanifest` (`name: "AKINE"`, `short_name: "AKINE"`, `start_url: "/"`,
  `display: "standalone"`, `background_color` y `theme_color` = los de `index.html` claro,
  íconos `iconos/icono-192.png`, `iconos/icono-512.png`, `iconos/icono-mascara-512.png` con
  `purpose: "maskable"`). Nombres elegidos para no caer en la regex de 8 caracteres de nginx.
- Modificar: `src/index.html` (`<link rel="manifest">`, `apple-touch-icon`,
  `apple-mobile-web-app-capable`, `apple-mobile-web-app-title`), `angular.json`
  (`serviceWorker: "ngsw-config.json"` en producción).
- Modificar: `app.config.ts` — `provideServiceWorker('ngsw-worker.js', { enabled: !isDevMode(), registrationStrategy: 'registerWhenStable:30000' })`.
  Si el build pasa el tope, registrar con `import()` diferido en `afterNextRender` del `App`.
- Crear: `core/services/actualizacion-de-la-app.ts` — escucha `SwUpdate.versionUpdates`
  (`VERSION_READY`) y muestra el aviso "Hay una actualización · Recargar"; se crea diferido.
- Crear: `features/portal/components/instalar-app/instalar-app.*` — guarda el evento
  `beforeinstallprompt` en memoria; en iOS (sin el evento) muestra los dos pasos de "Compartir →
  Agregar a inicio"; si ya está en `display-mode: standalone`, no se muestra.
- Modificar: `docker/nginx/default.conf.template` — `location = /ngsw.json` y
  `location = /ngsw-worker.js` con `Cache-Control: no-cache` y `try_files $uri =404`; `types {
  application/manifest+json webmanifest; }`.

- [ ] Implementar.
- [ ] `npm run build` → inicial ≤ 460 kB; `dist/akine-web/browser/ngsw.json` existe y no lista
      ninguna URL de `/api`.
- [ ] Commit: `PWA: manifest, service worker y aviso de actualización`.

### Tarea W7: accesibilidad, verificación y PR del web

- [ ] Agregar a `e2e/movil.spec.ts` (`PANTALLAS`) las cinco pantallas del portal y a
      `e2e/support/movil.ts` sus stubs; a `e2e/contraste.spec.ts` inicio y reservar en los dos
      temas. Correr `npx playwright test e2e/movil.spec.ts --project=movil` (si falta Chromium:
      `npx playwright install chromium`).
- [ ] Pila local: backend de `wt-API-PORTAL` contra una base copia de `akine_main` migrada a `V66`
      y el web en otro puerto (configs `akine-api-portal` / `akine-web-portal` en
      `AKINE/.claude/launch.json`). Con el Centro Demo: habilitar el portal y una oferta, invitar a
      un paciente, abrir el enlace de Mailpit, aceptar con el documento, reservar, cancelar, ver
      tratamiento y clases, a 375 px en claro y oscuro; en escritorio, instalar la app desde
      Chrome. Capturas como prueba.
- [ ] `npm run manual:verificar` con la ficha nueva.
- [ ] `/simplify` y `/code-review`. Push y PR (después de que entre el del backend).
