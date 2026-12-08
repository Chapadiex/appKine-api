# El turno es de una práctica — plan de implementación

> **Para agentes:** sub-skill requerida: `superpowers:subagent-driven-development` (recomendada) o
> `superpowers:executing-plans`, tarea por tarea. Los pasos usan casillas (`- [ ]`).

**Objetivo:** que el turno individual sea de una práctica general, se cobre esa práctica, las
técnicas queden sólo en la atención y las actividades sólo para clases sin obra social.

**Arquitectura:** camino A del diseño. La oferta individual pasa a ser la "práctica de la sede":
`oferta_servicio_consultorio.practica_id`, una práctica y una duración. El turno, la serie y la
lista de espera copian la práctica al reservar. El cierre pasa una sola práctica (la del turno) al
cobro y al consumo de autorizaciones. El arancel sale sólo de `practica_arancel` + reglas.

**Stack:** Java 21 · Spring Boot 4.1 · PostgreSQL 18 · Flyway · springdoc / Angular 22 · Vitest.

**Spec:** [`AKINE-turno-por-practica.md`](AKINE-turno-por-practica.md).

## Restricciones globales

- Migración **`V83`**, contrato **`0.222.0`** (cambio incompatible declarado; cliente web
  regenerado en el mismo par de PRs).
- Worktrees: backend `wt-API-PRACTICA` (rama `akine-turno-por-practica`), web `wt-WEB-PRACTICA`
  (misma rama, para el CI cruzado).
- **No se corren suites locales** (preferencia del usuario): el CI corre todo. En local, sólo
  compilar y, si hace falta, el test puntual que se escribió.
- Pocos tests: reglas de negocio y lo que el Review Focus pide. Nada para el framework.
- Vocabulario de pantalla: **"práctica"** para lo individual, **"actividad"** para lo grupal. Nunca
  "oferta", "servicio" ni "prestación" para una individual.
- Las fichas de `src/main/resources/manual/` se actualizan en el mismo PR que cambia su pantalla.
- Datos: V83 **no migra datos**. Las bases locales se recrean desde V1 al final.

## Review Focus

1. **Oferta individual sin práctica, o grupal con obra social** → 400 con motivo, nunca 500 contra
   el CHECK. Test en Tarea 3.
2. **Cambiar la práctica de un turno cuya sesión ya cerró** → 409 `turno-con-atencion-cerrada`.
   Test en Tarea 4.
3. **Cerrar una sesión cuya práctica no tiene arancel** → 409 `practica-sin-arancel` (reemplaza a
   `oferta-sin-precio` en individuales), no una deuda en cero. Test en Tarea 6.
4. **Registrar como tratamiento realizado una práctica (no técnica)** → 400 `practica-no-es-tecnica`;
   y reservar una oferta cuya práctica es técnica no puede pasar (el CHECK lo impide). Test en
   Tarea 5.
5. **Dar de alta dos prácticas de la sede con la misma práctica** → 409
   `practica-ya-habilitada-en-sede`, también con dos altas simultáneas (unique, no lectura previa).
   Test en Tarea 3.

---

## Backend (`wt-API-PRACTICA`)

### Tarea 1: Migración V83

**Archivos:**
- Crear: `src/main/resources/db/migration/V83__turno_por_practica.sql`
- Modificar: vistas del asistente que lean `oferta_practica`, `oferta_duracion_profesional` o
  `servicio_id` de la oferta (buscar con `grep -l` en `V23`, `V78`, `V80`); se redefinen al final
  de V83 con `CREATE OR REPLACE VIEW`.

**Produce (esquema que usan las demás tareas):**
- `practica.tipo varchar(16) NOT NULL DEFAULT 'PRACTICA'`, CHECK `in ('PRACTICA','TECNICA')`.
- `oferta_servicio_consultorio.practica_id bigint NULL` (FK `practica`), `servicio_id` nullable;
  CHECK `ck_oferta_practica_o_servicio`: `(modalidad = 'INDIVIDUAL' and practica_id is not null and
  servicio_id is null) or (modalidad = 'GRUPAL' and practica_id is null and servicio_id is not null)`;
  CHECK `ck_oferta_grupal_sin_obra_social`: `modalidad <> 'GRUPAL' or admite_obra_social = false`;
  unique `uk_oferta_practica_sede (organization_id, consultorio_id, practica_id, deleted_key)`.
- `turno.practica_id`, `turno_serie.practica_id`, `lista_espera_turno.practica_id`: `bigint NULL`
  (nulo sólo para turnos de oferta grupal, si existieran), FK `practica`, índice
  `ix_turno_practica (organization_id, practica_id, inicio)`.
- `plan_item.servicio_id` nullable.
- `practica_arancel.servicio_id` y `regla_cobertura.servicio_id`: `DROP COLUMN` (con sus índices y
  FKs; revisar los uniques de V65/V76 y rehacerlos sin la columna).
- `DROP TABLE oferta_practica`, `DROP TABLE oferta_duracion_profesional`.

**Siembra:**
- Las 20 prácticas generales globales del §5.1 del spec, `tipo = 'PRACTICA'`, con códigos
  `KIN_EVAL`, `KIN_SESION`, `KIN_RESPIRAT`, `KIN_NEURO`, `KIN_PEDIATRICA`, `KIN_LINFATICO`,
  `KIN_SUELO_PELVICO`, `KIN_VESTIBULAR`, `KIN_CARDIO`, `KIN_DOMICILIO`, `KIN_HIDRO`,
  `KIN_INTERNACION`, `TO_EVAL`, `TO_SESION`, `FON_EVAL`, `FON_SESION`, `NUT_PRIMERA`,
  `NUT_CONTROL`, `PSI_PRIMERA`, `PSI_SESION`. Las que ya existen (V13) se reactivan y se renombran
  con el nombre del spec; las nuevas se insertan con la especialidad 1 (kinesiología).
- `tipo = 'TECNICA'` y reactivadas: las 79 de V38 más `FIS_ELECTRO`, `FIS_LASER`, `FIS_MAGNETO`,
  `FIS_ULTRASONIDO` de V13.
- Baja lógica (motivo `'V83: los servicios clínicos son prácticas'`) de los servicios globales
  de V38 cuya `categoria` empieza con `Kinesiología`, `Evaluaciones`, `Rehabilitación` o es
  `Servicios complementarios de rehabilitación`. Quedan las categorías de actividades.

- [ ] **Paso 1:** escribir V83 con lo de arriba.
- [ ] **Paso 2:** verificar que aplica desde cero: `./mvnw -o verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=EsquemaMultiTenantIT -Djacoco.skip=true`. Esperado: PASS (Flyway aplica V1–V83).
- [ ] **Paso 3:** commit `V83: prácticas y técnicas, oferta individual con práctica, turno con práctica`.

### Tarea 2: Práctica con tipo en el catálogo (`resource`)

**Archivos:**
- Modificar: `resource/domain/Practica.java` (campo `TipoPractica tipo`), crear
  `resource/domain/TipoPractica.java` (`PRACTICA`, `TECNICA`).
- Modificar: `resource/api/CatalogoController.java` y su DTO de alta/listado: `tipo` en la
  respuesta y filtro `?tipoPractica=PRACTICA|TECNICA` en el listado de `practicas`; el alta de una
  práctica propia acepta `tipo` (por defecto `PRACTICA`).
- Modificar: el `spi` de `resource` que lee prácticas (el que usa `contracting` y `encounter`)
  para exponer `tipo`.

**Produce:** `resource.spi` expone `TipoPractica tipo()` en la vista de práctica que ya existe.

- [ ] **Paso 1:** implementar entidad, filtro y DTO.
- [ ] **Paso 2:** compilar: `./mvnw -o -q compile`. Esperado: sin errores.
- [ ] **Paso 3:** commit `Catálogo: la práctica dice si se cobra o es una técnica`.

### Tarea 3: Práctica de la sede (`offering`)

**Archivos:**
- Modificar: `offering/domain/OfertaServicioConsultorio.java` (`Long practicaId`, `servicioId`
  nullable), `offering/application/OfertaAltaCommand.java`, `OfertaEdicionCommand.java`,
  `OfertaService.java`, `OfertaView.java`, `offering/api/OfertaController.java` y DTOs.
- Modificar: `offering/spi/OfertaSnapshot.java` (`Long practicaId`, `Long servicioId`), y
  `OfertaDirectory` donde arma el snapshot.
- Borrar: `OfertaPractica.java`, `OfertaPracticaService.java`, `OfertaPracticaController.java`,
  `PracticasDeOfertaView.java`, `spi/PracticaDeOferta.java`, `spi/PracticasDeOfertaDirectory.java`
  y su implementación en `offering/infrastructure`, `OfertaDuracionProfesional.java` y el endpoint
  `PUT .../habilitaciones/duraciones` de `HabilitacionController` (más `duracionesPropias` en la
  respuesta y `OfertaSnapshot.duracionCon`: la duración es `duracionMinutos`, siempre).
- Modificar: `OfertaPrecioParticularService.java`: 400 si la oferta es individual (el precio es el
  arancel de la práctica).
- Modificar: `platform/spi/problem/ProblemType.java`: `PRACTICA_YA_HABILITADA_EN_SEDE("practica-ya-habilitada-en-sede")`;
  mapearlo en `OfferingProblemHandler`.
- Test: `offering/application/OfertaServiceTest.java` (existente; agregar casos).

**Reglas:**
- Alta individual: `practicaId` obligatorio y de `tipo = PRACTICA` (vía `resource.spi`), sin
  `servicioId`; `nombreComercial` por defecto = nombre de la práctica. Alta grupal: `servicioId`
  obligatorio, sin `practicaId`, `admiteObraSocial` forzado a `false` (400 si viene `true`).
- Violación del unique `uk_oferta_practica_sede` → 409 `practica-ya-habilitada-en-sede` (traducir
  la `DataIntegrityViolationException` por nombre de constraint, no por lectura previa).
- **Individual = práctica + duración, nada más** (spec §5.2, decisión del 07/12). El alta y la
  edición individual sólo aceptan `practicaId`, `duracionMinutos` y vigencia; el servidor fija
  `requiereProfesional = true`, `requiereEspacio = false`, `exigePrepago = false`,
  `requiereCasoClinico = false`, `generaRegistroClinico = true`, `capacidad = 1`,
  `admiteObraSocial = true`. `OfertaHabilitacionService` y la política de prepago responden 400
  para una oferta individual (sólo grupales).

**Produce:** `OfertaSnapshot.practicaId()` (nulo en grupales).

- [ ] **Paso 1: tests** en `OfertaServiceTest`:
  - `alta_individual_sin_practica_es_400`
  - `alta_individual_con_tecnica_es_400`
  - `alta_grupal_con_obra_social_es_400`
  - `alta_individual_toma_el_nombre_de_la_practica` (`nombreComercial` = `"Sesión de kinesiología"`)
  - `alta_individual_no_requiere_box_ni_prepago` (`requiereEspacio = false`, `exigePrepago = false`)
- [ ] **Paso 2:** implementar y borrar lo de arriba; arreglar los llamadores que no compilen
  (los de otros módulos los toman las tareas 4 a 8: dejar el método del `spi` borrado y que el
  compilador marque el camino).
- [ ] **Paso 3:** IT de concurrencia `offering/PracticaDeSedeDuplicadaIT.java`:
  `dos_altas_simultaneas_de_la_misma_practica_dan_una_y_un_409` (patrón `CarreraDirigida`).
- [ ] **Paso 4:** correr los tests de la tarea: `./mvnw -o test -Dtest="com.akine.offering.**.OfertaServiceTest" -Djacoco.skip=true`. Esperado: PASS.
- [ ] **Paso 5:** commit `Oferta individual = práctica de la sede, una práctica y una duración`.

### Tarea 4: Turno con práctica y cambio en recepción (`scheduling`)

**Archivos:**
- Modificar: `scheduling/domain/Turno.java`, `TurnoSerie.java`, `EntradaDeListaDeEspera.java`
  (`Long practicaId`); `TurnoService.reservar`, alta de serie y de lista de espera: copiar
  `OfertaSnapshot.practicaId()`.
- Modificar: `scheduling/spi/TurnoSnapshot.java`, `TurnoDelPaciente.java`,
  `TurnoDelCasoSnapshot.java`: `Long practicaId`; DTOs de turno, turno del día y serie:
  `practicaId` y `practicaNombre`.
- Modificar: `scheduling/application/CicloDeRecepcionService.java` (cobro previo y cuenta de la
  atención): usar `turno.practicaId` en lugar de `practicasDeOferta.practicaPrincipal(...)`.
- Crear: operación `cambiarPracticaDeTurno`, `PUT /consultorios/{consultorioId}/turnos/{turnoId}/practica`,
  cuerpo `{ ofertaId: long, expectedVersion: long }`, permiso `turno:manage`. Cambia `ofertaId` y
  `practicaId` juntos; la oferta nueva tiene que ser individual, vigente y de la misma sede (400 si
  no). Evento `PRACTICA_CAMBIADA` en `turno_evento` y auditoría.
- **Motor de agenda sin habilitaciones en individuales** (spec §5.2): para una oferta individual,
  los profesionales candidatos son **todos** los profesionales con disponibilidad en la sede (la
  misma fuente que ya usa `resource.spi.DisponibilidadDirectory`), no `OfertaProfesionalHabilitado`;
  y no se elige box. Ubicar el punto donde el motor (y `RevalidadorDeSlot`) pide las habilitaciones
  de la oferta y ramificar por `OfertaSnapshot.grupal()`.
- Modificar: `ProblemType`: `TURNO_CON_ATENCION_CERRADA("turno-con-atencion-cerrada")`, usando
  `AtencionProbe` para saber si la sesión del turno está cerrada.
- Test: `scheduling/application/CambioDePracticaDelTurnoTest.java`.

**Produce:** `TurnoSnapshot.practicaId()`, `TurnoSnapshot.ofertaId()` (ya existe).

- [ ] **Paso 1: tests**:
  - `reservar_copia_la_practica_de_la_oferta`
  - `cambiar_practica_cambia_oferta_y_practica_juntas`
  - `cambiar_practica_con_sesion_cerrada_es_409` (`turno-con-atencion-cerrada`)
  - `cambiar_a_una_oferta_de_otra_sede_es_400`
  - en el test del motor de slots: `practica_individual_ofrece_a_todos_los_profesionales_de_la_sede_sin_box`
- [ ] **Paso 2:** implementar.
- [ ] **Paso 3:** correr `./mvnw -o test -Dtest="com.akine.scheduling.**.CambioDePracticaDelTurnoTest" -Djacoco.skip=true`. Esperado: PASS.
- [ ] **Paso 4:** commit `El turno guarda la práctica y recepción la puede cambiar antes del cierre`.

### Tarea 5: Atención: técnicas realizadas y práctica que se cobra (`encounter`)

**Archivos:**
- Modificar: `encounter/spi/SesionCerrada.java`: reemplazar `Set<Long> practicasRealizadas` por
  `Long practicaId` (la que se cobra). Actualizar el javadoc (ya no es DP-11).
- Modificar: `encounter/application/SesionService.java` (cierre, ~línea 1196): si la sesión tiene
  turno, `ofertaId` y `practicaId` salen del `TurnoSnapshot` (y se actualiza `sesion.ofertaId` si
  difiere); si no, del `OfertaSnapshot` de la sesión.
- Modificar: `encounter/application/TratamientoService.java`: la práctica de un tratamiento tiene
  que ser `TECNICA` → si no, 400 `practica-no-es-tecnica` (nuevo en `ProblemType`). Quitar la
  comparación de conjuntos de la enmienda.
- Borrar: `EnmiendaCambiaPracticasException`, su handler y `ENMIENDA_CAMBIA_PRACTICAS` de
  `ProblemType`.
- Modificar: `encounter/infrastructure/ConsumoDeAutorizacionEnCierre.java`: pasar
  `Set.of(practicaId)` (o vacío si es nulo) como `practicasRealizadas` de `ConsumoPorSesion`.
- Test: `encounter/application/TratamientoServiceTest.java` (agregar caso).

**Consume:** `TurnoSnapshot.practicaId()` (T4), `OfertaSnapshot.practicaId()` (T3).
**Produce:** `SesionCerrada.practicaId()`.

- [ ] **Paso 1: test** `registrar_una_practica_como_tratamiento_es_400`.
- [ ] **Paso 2:** implementar.
- [ ] **Paso 3:** correr `./mvnw -o test -Dtest="com.akine.encounter.**.TratamientoServiceTest" -Djacoco.skip=true`. Esperado: PASS.
- [ ] **Paso 4:** commit `Atención: se registran técnicas; el cierre informa la práctica del turno`.

### Tarea 6: Cobro de la práctica (`billing`, `contracting`)

**Archivos:**
- Modificar: `billing/application/CotizadorDeAtencion.java`: `resolver(...)` y el cálculo del
  particular reciben `long practicaId` en lugar de `Set<Long> practicasRealizadas`; borrar
  `candidatas` y la dependencia de `PracticasDeOfertaDirectory`; `alertaPracticaNoHabilitada`
  siempre `false` (quitarlo si no lo lee nadie más que el contrato).
- Modificar: `billing/infrastructure/ObligacionDevengador.java`: usa `SesionCerrada.practicaId()`.
  Sesión de participante de clase (grupal) → siempre particular. Individual sin arancel de la
  práctica → 409 `practica-sin-arancel` (nuevo; reemplaza `oferta-sin-precio` para individuales).
  El precio particular es el arancel de la práctica (`practica_arancel.importe`), no el de la oferta.
- Modificar: `contracting/infrastructure/ContractingArancelDirectory.java`: borrar el respaldo a
  `convenio_arancel` (la rama `orElseGet` con `ResolutorDeArancel.resolver`); sin arancel propio →
  vacío.
- Modificar: `contracting/domain/PracticaArancel.java`, `ReglaCobertura.java`, sus servicios, DTOs y
  `ResolutorDeCobertura`: sin `servicioId`. `resolverCoberturaDePracticas` lista sólo
  `tipo = PRACTICA`.
- Borrar: los endpoints de aranceles de convenio (`ArancelService`, `ImportacionArancelesService`,
  `AsociacionDeOferta` y sus controllers/DTOs), `ConvenioArancel` y su repositorio si nada más los
  usa. El convenio conserva requisitos y tope.
- Test: `billing/application/CotizadorDeAtencionTest.java` (reescribir los casos de candidatas).

**Consume:** `SesionCerrada.practicaId()` (T5).

- [ ] **Paso 1: tests** en `CotizadorDeAtencionTest`:
  - `cobra_la_practica_recibida_con_la_regla_de_la_obra_social` (arancel 20000, regla PORCENTAJE
    80 → obra social 16000.00, coseguro 4000.00)
  - `practica_sin_arancel_no_tiene_cubierta`
  - en `ObligacionDevengadorTest`: `individual_sin_arancel_es_409_practica_sin_arancel` y
    `sesion_de_clase_devenga_particular`.
- [ ] **Paso 2:** implementar y borrar.
- [ ] **Paso 3:** correr `./mvnw -o test -Dtest="com.akine.billing.**.*Test" -Djacoco.skip=true`. Esperado: PASS.
- [ ] **Paso 4:** commit `Cobro: se cobra la práctica del turno con arancel y reglas; sin convenio de respaldo`.

### Tarea 7: Resto de los consumidores y autorizaciones

**Archivos:**
- Modificar: `person/application/ConsumoDeAutorizacionService.java` y `person/spi/ConsumoPorSesion.java`:
  con un solo id, elegir la autorización de esa práctica; borrar la rama "sin prácticas → la que
  vence antes" si queda muerta (una sesión individual siempre trae práctica).
- Modificar: `person/application/CoberturaParaOfertaService.java`, `portal/application/TurnosDelPortalService.java`,
  `encounter/infrastructure/AtencionPorElAsistente.java`, `billing/infrastructure/ArancelEnElAsistente.java`:
  usar `OfertaSnapshot.practicaId()` en vez de la práctica principal.
- Modificar: `clinical` (`plan_item`): `servicioId` nullable en la entidad; al agregar un ítem de
  una oferta individual se guarda nulo.
- Modificar: `activity` (derivación clínica / atención grupal): no pide práctica de la oferta.
- Ejecutar ArchUnit: `./mvnw -o test -Dtest="ModuleArchitectureTest" -Djacoco.skip=true`. Esperado: PASS.
- [ ] **Paso 1:** arreglar los llamadores hasta que `./mvnw -o -q test-compile` compile.
- [ ] **Paso 2:** ArchUnit en verde.
- [ ] **Paso 3:** commit `Autorizaciones, portal, asistente y plan con la práctica de la sede`.

### Tarea 8: Contrato, manual y PR del backend

**Archivos:**
- Modificar: `pom.xml` / `application.yml` / `info.version` → `0.222.0`; regenerar
  `openapi/akine-api.yaml` con `./mvnw verify -Dakine.contract.update=true -Dtest=none -Dit.test=OpenApiContractIT -Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true`.
- Modificar fichas de `src/main/resources/manual/`: `actividades-de-la-sede.md` (sólo grupales),
  nueva `practicas-de-la-sede.md`, `catalogo-clinico.md` (prácticas y técnicas), `coberturas.md`
  (sin servicio), `atencion.md` (técnicas y "Se cobra"), `recepcion-del-dia.md` (cambiar práctica),
  `agenda.md`, `glosario.md` (práctica, técnica, actividad), borrar las referencias a aranceles de
  convenio en `financiadores.md`.
- Modificar: `CLAUDE.md` raíz de AKINE, bloque de estado (migración siguiente `V84`, contrato
  `0.223.0`).
- [ ] **Paso 1:** contrato regenerado; verificar `grep -c "operationId:" openapi/akine-api.yaml` y
  que no hay `operationId` repetido.
- [ ] **Paso 2:** fichas; `./mvnw -o test -Dtest=CargadorDelManualTest -Djacoco.skip=true`. Esperado: PASS.
- [ ] **Paso 3:** `/simplify` sobre el diff.
- [ ] **Paso 4:** commit, push y PR "El turno es de una práctica (V83, 0.222.0)"; el CI corre todo.

---

## Web (`wt-WEB-PRACTICA`, rama `akine-turno-por-practica`)

### Tarea 9: Cliente 0.222.0

- [ ] **Paso 1:** regenerar el cliente desde el contrato de la rama del backend (`npm run api:generate` o el script del repo) y fijar `0.222.0`.
- [ ] **Paso 2:** `npm run build` y arreglar lo que no compile borrando: `features/offering/pages/practicas-de-la-oferta/`, `precios-particulares-de-la-oferta/` (para individuales: si la página sólo sirve a individuales, borrarla), las duraciones por profesional de `habilitaciones-de-la-oferta` (que queda sólo para clases), y en `features/contracting/pages/` las carpetas `aranceles-del-convenio/`, `carga-de-aranceles/`, `importar-aranceles/` con sus rutas y entradas de menú.
- [ ] **Paso 3:** commit `Cliente 0.222.0 y pantallas que dejan de existir`.

### Tarea 10: Prácticas de la sede y actividades

**Archivos:** `features/offering/pages/ofertas-de-la-sede/*`, `offering.routes.ts`, menú lateral.

- Nueva página **Prácticas de la sede** (`/servicios/practicas`): tabla con **práctica y
  duración, nada más**; alta y edición en panel lateral con dos campos: práctica del catálogo
  (sólo `tipoPractica=PRACTICA`) y duración en minutos. Acciones de fila: Editar y Dar de baja.
  Sin "Configurar", sin profesionales, box, portal ni prepago. 409
  `practica-ya-habilitada-en-sede` → "Esta práctica ya está en la sede".
- **Actividades de la sede** queda sólo con grupales; el alta no ofrece obra social.
- [ ] **Paso 1:** implementar; spec del alta: `muestra_el_aviso_si_la_practica_ya_esta_en_la_sede`.
- [ ] **Paso 2:** `npm run build`. Esperado: sin errores.
- [ ] **Paso 3:** commit `Prácticas de la sede separadas de las actividades`.

### Tarea 11: Turnos y recepción

**Archivos:** `features/scheduling/flujo/nuevo-turno-panel.*`, `detalle-de-turno-panel.*`,
`lista-de-espera-panel.*`, `programacion-multiple-panel.*`, `pages/agenda/*`,
`pages/buscador-de-agenda/*`, `pages/lista-de-espera/*`, `pages/recepcion-del-dia/*`.

- "Prestación" → **"Práctica"** en todos (rótulos y textos de error); opciones
  `Sesión de kinesiología · 45 min`, sin grupales.
- Detalle del turno y recepción muestran la práctica; recepción ofrece **Cambiar práctica**
  (selector de las prácticas de la misma sede) mientras la atención no esté
  cerrada; 409 `turno-con-atencion-cerrada` → "La atención ya se cerró: anulá la deuda para
  corregirla".
- [ ] **Paso 1:** implementar; spec: `recepcion_cambia_la_practica_y_refresca_la_cuenta`.
- [ ] **Paso 2:** `npm run build`.
- [ ] **Paso 3:** commit `Turnos por práctica y cambio de práctica en recepción`.

### Tarea 12: Atención, catálogo y coberturas

**Archivos:** `features/clinical/pages/atencion/*` (y `atencion-grupal`, `enmienda`),
`features/catalog/pages/catalogos/*`, `features/contracting/pages/coberturas/*`.

- Atención: el selector de tratamientos lista sólo técnicas; el cierre muestra **Se hizo**
  (técnicas) y **Se cobra** (práctica, arancel, obra social, coseguro; leído de la cotización que
  ya expone la recepción, api #269). 409 `practica-sin-arancel` → "Cargá el arancel de la práctica
  en Coberturas".
- Catálogo clínico: pestañas **Prácticas** y **Técnicas** (filtro `tipoPractica`).
- Coberturas: sin columna ni filtro de servicio.
- [ ] **Paso 1:** implementar.
- [ ] **Paso 2:** `npm run build`; `npm run lint`.
- [ ] **Paso 3:** commit `Atención con técnicas y bloque Se cobra; catálogo y coberturas por práctica`.

### Tarea 13: Portal, Centro Demo y PR web

- Portal del paciente: reserva prácticas de la sede (textos "práctica").
- `e2e/demo/` (`npm run demo:sembrar`): sembrar prácticas de la sede (sesión, evaluación,
  respiratoria), aranceles, reglas de dos obras sociales, turnos con técnicas realizadas, y clases
  de Pilates y Yoga como actividades.
- [ ] **Paso 1:** implementar.
- [ ] **Paso 2:** `/simplify`; commit, push y PR web (mismo nombre de rama que el backend).

### Tarea 14: Recrear bases locales y verificar en navegador

- [ ] **Paso 1:** con los dos PR verdes, recrear `akine_main` desde V1 (base vacía), levantar la pila
  y correr `npm run demo:sembrar`.
- [ ] **Paso 2:** en navegador: reservar "Sesión de kinesiología", cambiarla a "Evaluación" en
  recepción, cerrar la atención con láser y TENS, y ver en el cierre **Se cobra: Evaluación** con
  obra social y coseguro. Tema oscuro y 375 px en Prácticas de la sede.
- [ ] **Paso 3:** mergear (squash) backend y luego web; limpiar worktrees y ramas.
