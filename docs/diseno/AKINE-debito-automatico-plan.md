# Débito automático de la suscripción — plan de implementación

> **Para agentes:** ejecutar tarea por tarea con `superpowers:subagent-driven-development` o
> `superpowers:executing-plans`. Los pasos usan casillas (`- [ ]`).

**Objetivo:** el centro activa una vez el débito mensual de su suscripción con Mercado Pago, cada cobro extiende
`pagado_hasta` un mes y el monto sigue solo al tipo de cambio, los precios y la contratación.

**Arquitectura:** todo vive en el módulo `organization`. Se agrega una suscripción de Mercado Pago (`/preapproval`)
por centro, guardada en `debito_automatico`. Cada cobro se registra como un `intento_de_pago` con `debito_id` y
pasa por `CobroDeSuscripcionService.registrarPorPago`, el mismo camino de hoy. Un worker horario recotiza los montos
y hace `PUT /preapproval/{id}`. Los avisos de "por vencer" se silencian en `identity.AvisosDeCobro` leyendo un campo
nuevo del spi.

**Stack:** Java 21, Spring Boot 4.1, PostgreSQL 18, Flyway, RestClient y Angular 21 en la web.

**Diseño:** `docs/diseno/AKINE-debito-automatico.md` (aprobado el 01/12/2026). Se lee junto con este plan.

## Restricciones globales

- Migración **`V68`**, contrato **`0.211.0`** (`pom.xml` `akine.contract.version` y `info.version` del YAML).
  Si la tanda `akine-api-tanda-01-12` todavía no entró al abrir el PR, se mantienen. Si entró, se rebasea encima
  sin renumerar.
- Interruptor `akine.pago.debito.enabled`, default `false`, que exige además `akine.pago.mercadopago.enabled`.
  Apagado frena el alta y el recálculo, pero **no** el procesamiento de cobros ni la cancelación de débitos ya
  existentes (diseño §6.5).
- Montos en `BigDecimal` con escala 2 y `HALF_UP`, ARS. Nunca `double`.
- Lo que se procesa sale de consultar la API de Mercado Pago, nunca del cuerpo de la notificación.
- Toda relectura después de un choque con un unique va en `READ_COMMITTED`, como `ProcesadorDePago`.
- Las constraints se nombran con la tabla adelante (`fk_debito_automatico_org`, …).
- Pocos tests (preferencia del usuario): reglas de negocio, concurrencia y un `@WebMvcTest` por controller nuevo
  para el piso de JaCoCo de `organization` (0,95 tras api #242). No se corre la suite completa en local: la corre
  el CI.
- Commits y PR en prosa normal, en castellano, con `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- La ficha del manual que muestra Suscripción (`src/main/resources/manual/organizacion.md`) se actualiza en el
  mismo PR. `CargadorDelManualTest` la valida.

## Foco de revisión

1. **Dos notificaciones del mismo cobro autorizado a la vez:** se tiene que registrar un solo cobro y un solo mes
   (Tarea 4, `DebitoAutomaticoConcurrenteIT`).
2. **Cobro con el monto anterior justo después de un cambio de monto:** se tiene que aceptar, porque está en el
   historial (Tarea 4, `ProcesadorDeDebitoTest.acepta_monto_anterior_del_historial`).
3. **Cobro aprobado de un débito ya cancelado en AKINE:** se tiene que registrar igual (Tarea 4,
   `registra_cobro_de_debito_cancelado`).
4. **Mercado Pago caído durante el recálculo:** el monto queda pendiente y se reintenta, sin excepción que apague
   el worker (Tarea 5, `RecalculoDeMontosTest.deja_pendiente_si_mercado_pago_falla`).
5. **Activar con un pago manual en curso:** tiene que dar 409 `pago-en-curso` (Tarea 3,
   `DebitoAutomaticoServiceTest.activar_con_intento_abierto_da_409`).

---

## Backend (`wt-API-DEBITO`, rama `akine-debito-automatico`)

### Tarea 1: esquema y dominio

**Archivos**
- Crear: `src/main/resources/db/migration/V68__debito_automatico.sql`
- Crear en `organization/domain/`: `DebitoAutomatico.java` (entidad JPA, `@Version`, `@DynamicUpdate`),
  `EstadoDeDebito.java`, `DebitoAutomaticoMonto.java`.
- Crear: `organization/domain/port/DebitoAutomaticoRepositoryPort.java` y
  `organization/infrastructure/DebitoAutomaticoRepository.java`.
- Modificar: `OrigenDeCobro.java` (suma `DEBITO_AUTOMATICO`), `IntentoDePago.java` (suma `debitoId` Long,
  nullable) y el CHECK de origen de `subscription_cobro`, si existe, en la migración.

**Interfaces que produce**
- `enum EstadoDeDebito { PENDIENTE, AUTORIZADO, PAUSADO, CANCELADO }` con `boolean vivo()` (los tres primeros).
- `DebitoAutomatico`: `getReferencia(): UUID`, `getEstado()`, `getPreapprovalId()`, `getMontoArs()`,
  `getMontoPendienteArs()`, `isCancelacionPendiente()`. Transiciones: `autorizar(Instant)`, `pausar()`,
  `cancelar(String motivo, Long porCuenta, Instant)`, `fijarMonto(BigDecimal ars, BigDecimal usd, Long tipoDeCambioId)`,
  `marcarMontoPendiente(BigDecimal)`, `marcarCancelacionPendiente()`.
- Puerto: `Optional<DebitoAutomatico> findVivo(long orgId)`, `findVivoForUpdate(long orgId)`,
  `Optional<DebitoAutomatico> findByReferencia(UUID)`, `findByPreapprovalId(String)`,
  `List<DebitoAutomatico> paraRecalcular(int limite)` (estado AUTORIZADO o PAUSADO, o `cancelacion_pendiente`),
  `List<DebitoAutomatico> pendientesVencidos(Instant antesDe)`, `save`,
  `void guardarMonto(DebitoAutomaticoMonto)`, `boolean montoFijado(long debitoId, BigDecimal ars)`.

- [ ] **Paso 1:** escribir `V68` con las tablas del diseño §4.1 y §4.2, más `cancelacion_pendiente boolean NOT NULL
  DEFAULT false`. Incluye `intento_de_pago.debito_id` (FK) y el unique parcial
  `ux_debito_automatico_vivo (organization_id) WHERE estado IN ('PENDIENTE','AUTORIZADO','PAUSADO')`.
- [ ] **Paso 2:** escribir la entidad, el enum, el puerto y el repositorio. Las transiciones inválidas (por
  ejemplo, autorizar un cancelado) se ignoran y devuelven `false`: las notificaciones llegan desordenadas.
- [ ] **Paso 3:** compilar con `./mvnw -o -q compile -Djacoco.skip=true` y esperar BUILD SUCCESS. Correr
  `ArquitecturaTest` (ArchUnit) en verde.
- [ ] **Paso 4:** commit "Débito automático: tabla, historial de montos y origen de cobro (V68)".

### Tarea 2: la pasarela habla `/preapproval` y `/authorized_payments`

**Archivos**
- Modificar: `organization/application/PasarelaDePago.java`,
  `infrastructure/mercadopago/MercadoPagoPasarela.java`, `PasarelaApagada.java`.
- Modificar: `AKINE/.claude/mp-falso.mjs`, que está fuera del repo y solo se usa para probar en local.

**Interfaces que produce** (records anidados en `PasarelaDePago`, como los de hoy)
- `SuscripcionCreada crearSuscripcion(SolicitudDeSuscripcion s)`, con
  `record SolicitudDeSuscripcion(UUID referencia, String titulo, BigDecimal montoArs, String emailPagador, Instant inicio)`
  y `record SuscripcionCreada(String preapprovalId, String initPoint)`.
- `Optional<SuscripcionInformada> consultarSuscripcion(String preapprovalId)`, con
  `record SuscripcionInformada(String preapprovalId, String status, UUID referenciaExterna, BigDecimal montoArs, Instant proximoCobro)`.
- `void cambiarMonto(String preapprovalId, BigDecimal montoArs)` y `void cancelarSuscripcion(String preapprovalId)`.
- `Optional<CobroAutorizado> consultarCobroAutorizado(String id)`, con
  `record CobroAutorizado(String id, String preapprovalId, BigDecimal monto, String moneda, String pagoId, String estadoPago)`.
- Toda falla de comunicación lanza `PagoNoDisponibleException`, igual que hoy.

- [ ] **Paso 1:** implementar en `MercadoPagoPasarela` con el `RestClient` existente. `crearSuscripcion` manda
  `reason`, `external_reference`, `payer_email`, `back_url` (Suscripción con `?debito=<referencia>`),
  `status: "pending"` y `auto_recurring {frequency:1, frequency_type:"months", transaction_amount, currency_id:"ARS",
  start_date}`. `start_date` va en ISO-8601 con milisegundos y `Z`, y solo se envía si es futura.
- [ ] **Paso 2:** en `PasarelaApagada`, todas las operaciones lanzan como sus pares actuales.
- [ ] **Paso 3:** extender `mp-falso.mjs` con `POST/GET/PUT /preapproval[/:id]` y `GET /authorized_payments/:id`,
  más un endpoint de prueba que dispare la notificación de un cobro.
- [ ] **Paso 4:** test `MercadoPagoPasarelaTest` con `MockRestServiceServer`: `crea_suscripcion_con_auto_recurring`
  (verifica el cuerpo JSON) y `cambiar_monto_hace_put_con_transaction_amount`.
- [ ] **Paso 5:** correr
  `./mvnw -o test -Dtest="com.akine.organization.infrastructure.mercadopago.*Test" -Djacoco.skip=true` y esperar
  PASS. Commit "Pasarela de Mercado Pago: suscripciones y cobros autorizados".

### Tarea 3: activar, ver y cancelar

**Archivos**
- Crear: `organization/application/DebitoAutomaticoService.java`, `DebitoAutomaticoView.java`.
- Crear en `organization/domain/exception/`: `DebitoAutomaticoYaActivoException`,
  `DebitoAutomaticoActivoException`, `PagoEnCursoException`. Se mapean en `OrganizationProblemHandler`.
- Modificar: `PagoService.crear` (409 con débito `AUTORIZADO`; cancela uno `PENDIENTE`), `SubscriptionService`
  (al guardar SUSPENDIDA o CANCELADA llama `cancelarPorEstadoDelCentro`) y `AuditEvents` (los eventos del diseño).

**Interfaces**
- Consume: Tarea 1 (puerto) y Tarea 2 (pasarela), `PrecioService.cotizarContratacion(org, 1)` y
  `IntentoDePagoRepositoryPort` para detectar intentos `CREADO` o `PENDIENTE`.
- Produce:
  - `DebitoIniciado activar(long orgId, String emailPagador, long actorId, String idempotencyKey)`, con
    `record DebitoIniciado(UUID referencia, String initPoint)`.
  - `Optional<DebitoAutomaticoView> ver(long orgId)`: refresca contra Mercado Pago si está `PENDIENTE`.
  - `void cancelarPorCentro(long orgId, long actorId)`, `void cancelarPorPlataforma(long orgId, long actorId)`,
    `void cancelarPorEstadoDelCentro(long orgId)`.
  - `Instant inicioDelDebito(SubscriptionView s, Instant ahora)`, estático y puro, con la regla del diseño §5.2.
  - `boolean autorizado(long orgId)`.

- [ ] **Paso 1:** escribir `DebitoAutomaticoServiceTest` con estos casos:
  - `inicio_es_pagado_hasta_si_esta_vigente`, `inicio_es_fin_de_prueba_en_prueba_vigente` e
    `inicio_es_ahora_si_vencida`;
  - `activar_con_debito_vivo_da_409`, `activar_con_intento_abierto_da_409` y
    `cancelar_con_mercado_pago_caido_da_503_sin_cambios`;
  - `suspender_con_mercado_pago_caido_marca_cancelacion_pendiente`.
- [ ] **Paso 2:** implementar. La llamada a Mercado Pago va **fuera** de la transacción que guarda: primero se
  guarda `PENDIENTE` sin `preapproval_id`, después se llama, y después se completa. Si la llamada falla, el
  débito queda `CANCELADO` con motivo "no se pudo crear" y se responde 503. La idempotencia sigue el patrón de
  `PagoService.crear`.
- [ ] **Paso 3:** correr `DebitoAutomaticoServiceTest` y `PagoServiceTest` y esperar PASS. Commit "Débito
  automático: activar, ver y cancelar".

### Tarea 4: procesar las notificaciones de suscripción y de cobro

**Archivos**
- Crear: `organization/application/ProcesadorDeDebito.java`.
- Modificar: `api/NotificacionMercadoPagoController.java`, que deriva los tipos `subscription_preapproval` y
  `subscription_authorized_payment`. Esos ids no son numéricos: validar con `[A-Za-z0-9-]{1,64}`.
- Crear test: `ProcesadorDeDebitoTest`, e IT `src/test/java/com/akine/organization/DebitoAutomaticoConcurrenteIT.java`.

**Interfaces**
- Produce: `void procesarSuscripcion(SuscripcionInformada s)` y `void procesarCobro(CobroAutorizado c)`.
- Consume: `CobroDeSuscripcionService.registrarPorPago(org, 1, monto, montoUsd, intentoId, actorSistema)`. Para
  el actor, el mismo que usa hoy `ProcesadorDePago`.

- [ ] **Paso 1:** escribir `ProcesadorDeDebitoTest` con estos casos:
  - `authorized_pasa_a_autorizado_y_guarda_primer_monto` y `cancelled_por_mercado_pago_avisa_a_admins`;
  - `cobro_aprobado_crea_intento_y_registra_un_mes`, `acepta_monto_anterior_del_historial` y
    `monto_desconocido_queda_a_revisar`;
  - `cobro_rechazado_avisa_una_sola_vez`, `registra_cobro_de_debito_cancelado` y
    `cobro_repetido_no_registra_dos_veces`.
- [ ] **Paso 2:** implementar. La regla de monto válido es `montoFijado(debito, monto)` o igual a
  `montoPendienteArs`.
  - Rechazado: correo `DEBITO_AUTOMATICO_RECHAZADO`, nuevo `NotificationType` con su plantilla en
    `EmailTemplates`. La clave del outbox es el id del cobro autorizado.
  - Cancelado por Mercado Pago: correo `DEBITO_AUTOMATICO_CANCELADO`.
- [ ] **Paso 3:** escribir `DebitoAutomaticoConcurrenteIT.dos_notificaciones_del_mismo_cobro_registran_un_mes`
  con `CarreraDirigida`. Assert: un solo `subscription_cobro` con origen `DEBITO_AUTOMATICO`, y `pagado_hasta`
  avanzó un mes.
- [ ] **Paso 4:** correr
  `./mvnw -o verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=DebitoAutomaticoConcurrenteIT -Djacoco.skip=true`
  más el unitario, y esperar PASS. Commit "Débito automático: registrar cada cobro mensual".

### Tarea 5: monto que se actualiza solo y mantenimiento

**Archivos**
- Crear: `organization/application/RecalculoDeMontos.java` y
  `organization/infrastructure/RecalculoDeMontosWorker.java` (patrón `VencimientoDePasesWorker`: `@Scheduled`
  con `fixedDelayString = "${akine.pago.debito.recalculo.fixed-delay-ms:3600000}"`, nunca propaga, observado con
  `ObservacionDeJobs`, que suma la constante `RECALCULO_DE_DEBITOS`).
- Modificar: `TipoDeCambioService.cargar`, `PrecioService.cargar` y `ContratacionService` (al cambiar la
  contratación). Publican `MontoDeDebitoDesactualizado(Long orgId)`, con `orgId` nulo para todos. Lo escucha un
  `@TransactionalEventListener(AFTER_COMMIT)` que llama `RecalculoDeMontos`.

**Interfaces**
- Produce: `int recalcular(int lote, Instant ahora)` y `void recalcularCentro(long orgId, Instant ahora)`.
- Cada vuelta hace, en orden:
  1. reintenta las cancelaciones pendientes;
  2. vence los `PENDIENTE` con más de 24 h, cancelándolos también en Mercado Pago;
  3. recotiza los `AUTORIZADO` y `PAUSADO` y, si el monto difiere, hace `cambiarMonto`.
- Con el interruptor apagado no hace nada: solo corre si `akine.pago.debito.enabled`.

- [ ] **Paso 1:** escribir `RecalculoDeMontosTest` con `cambia_monto_y_guarda_historial`,
  `sin_cambio_no_llama_a_mercado_pago`, `deja_pendiente_si_mercado_pago_falla`,
  `sin_precio_vigente_no_toca_el_monto` y `vence_pendiente_de_mas_de_24h`.
- [ ] **Paso 2:** implementar. Cada débito va en su propia transacción corta, y la llamada a Mercado Pago queda
  fuera de ella.
- [ ] **Paso 3:** correr el test y esperar PASS. Commit "Débito automático: el monto sigue al tipo de cambio y a
  los precios".

### Tarea 6: silenciar los avisos de "por vencer"

**Archivos**
- Modificar: `organization/spi/PruebasGratis.java`, cuyo `PagoQueVence` suma `boolean debitoAutorizado`. También
  su implementación en `organization`, que lo calcula con un `EXISTS` sobre `debito_automatico`.
- Modificar: `identity/application/AvisosDeCobro.java`. Si `debitoAutorizado` y el aviso es `SUSCRIPCION_POR_VENCER`,
  no encola.

- [ ] **Paso 1:** sumar a `AvisosDeCobroTest` los casos `con_debito_autorizado_no_avisa_por_vencer` y
  `con_debito_autorizado_si_avisa_vencida`.
- [ ] **Paso 2:** implementar, correr `AvisosDeCobroTest` y esperar PASS. Commit "Avisos: sin 'por vencer' con
  débito automático".

### Tarea 7: API, contrato y manual

**Archivos**
- Crear: `organization/api/DebitoAutomaticoController.java` con:
  - `GET`, `POST` (con `Idempotency-Key`) y `DELETE` en `/api/v1/organizations/{orgId}/suscripcion/debito-automatico`,
    para `ORG_ADMIN` (la misma guarda que `PagoController`);
  - `POST /api/v1/platform/organizations/{orgId}/debito-automatico/cancelacion`.
- Crear en `api/dto/`: `DebitoAutomaticoResponse` (estado, montoArs, montoUsd, montoPendienteArs, emailPagador,
  proximoCobro, ultimosCobros), `ActivarDebitoRequest(@Email @NotBlank String emailPagador)` y
  `DebitoIniciadoResponse(UUID referencia, String initPoint)`.
- Modificar: `ContratacionResponse` (suma `debitoAutomatico`: `NINGUNO|PENDIENTE|AUTORIZADO|PAUSADO`) y
  `PlatformOrganizationResponse` (suma `debitoAutomatico` y `debitoConProblema`).
- Modificar: `openapi/akine-api.yaml` (regenerado), `pom.xml` (0.211.0) y `src/main/resources/manual/organizacion.md`
  (sección de Suscripción: activar, qué se cobra, por qué no aparece el pago por período, cancelar).
- Test: `DebitoAutomaticoControllerTest` (`@WebMvcTest`).

- [ ] **Paso 1:** controller y DTOs. Todos los `operationId` son nuevos: `verDebitoAutomatico`,
  `activarDebitoAutomatico`, `cancelarDebitoAutomatico` y `cancelarDebitoAutomaticoDePlataforma`. El 204 del
  `DELETE` declara `application/json` en `produces` (regla 15 del `CLAUDE.md` de AKINE).
- [ ] **Paso 2:** `DebitoAutomaticoControllerTest` con `activar_responde_init_point`, `ver_sin_debito_da_404`,
  `activar_sin_email_da_400` y `cancelar_responde_204`.
- [ ] **Paso 3:** regenerar el contrato con
  `./mvnw verify -Dakine.contract.update=true -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=OpenApiContractIT`.
  Verificar 0.211.0 y que `grep -c operationId` sumó 4.
- [ ] **Paso 4:** escribir la ficha del manual y correr `CargadorDelManualTest` en verde.
- [ ] **Paso 5:** commit "Débito automático: API, contrato 0.211.0 y ficha del manual". Push y PR a `main`.

## Web (`wt-WEB-DEBITO`, rama espejo `akine-debito-automatico`)

### Tarea 8: cliente y pantallas

**Archivos**
- Regenerar: `src/app/api/generated/` contra 0.211.0. Se usa el script del repo y la rama espejo, para el CI
  cruzado.
- Modificar: `features/organization/components/pago-de-suscripcion/pago-de-suscripcion.{ts,html,css}`. Suma la
  tarjeta "Pago automático" del diseño §8 y esconde el pago por período con débito `AUTORIZADO`. Reusa
  `shared/utils/init-point-de-mercado-pago.ts` para redirigir y lee `?debito=` al volver.
- Modificar: `layout/franja-de-prueba/franja-de-prueba.ts` y `core/services/contratacion.store.ts`. Con
  `debitoAutomatico === 'AUTORIZADO'` no muestra `POR_VENCER`.
- Modificar: `features/platform/pages/suscripcion-de-centro/suscripcion-de-centro-page.ts` (estado y "Cancelar
  débito") y el listado de centros (insignia "Débito", y "Débito con problema" cuando `debitoConProblema`).

- [ ] **Paso 1:** `npm ci` si falta, y regenerar el cliente con el script `api:generate` contra el YAML de la
  rama del backend. `npm run api:check` en verde.
- [ ] **Paso 2:** tarjeta y estados. Textos (copia fija):
  - "Activar pago automático";
  - "≈ $ X por mes. Se ajusta con el tipo de cambio y los precios vigentes.";
  - "Usá el correo de tu cuenta de Mercado Pago.";
  - "Esperando la autorización en Mercado Pago";
  - "Con el pago automático activo no hace falta pagar por período.";
  - "Cancelar pago automático".
- [ ] **Paso 3:** specs solo de lo que cambia de rama (piso de ramas 78 %):
  `pago-de-suscripcion.spec.ts` (esconde el pago por período con AUTORIZADO, muestra el activar sin débito) y
  `franja-de-prueba.spec.ts` (sin franja POR_VENCER con AUTORIZADO).
- [ ] **Paso 4:** `npm run lint` y `npx vitest run` sobre esos dos specs, en verde. Verificar en navegador con la
  pila local (`mp-falso`) en claro, oscuro y 375 px, y sacar captura.
- [ ] **Paso 5:** commit y PR a `main`. Se mergea después del backend.

### Tarea 9: integrar

- [ ] Leer el CI de los dos PR. Mergear el backend y después la web (squash, `--auto`).
- [ ] Limpiar los worktrees, las ramas locales y remotas y las configs de `launch.json`, si se crearon.
- [ ] Actualizar `AKINE/CLAUDE.md` (bloque de estado) y la memoria.
- [ ] Pendiente del usuario: probar de punta a punta en el sandbox de Mercado Pago, con una cuenta compradora de
  prueba, antes de prender el interruptor en producción.
