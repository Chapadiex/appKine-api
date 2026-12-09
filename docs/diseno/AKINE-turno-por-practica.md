# AKINE — El turno es de una práctica

> Pedido del usuario del 07/12/2026. Diseño acordado en conversación; camino **A** elegido por el
> usuario. Rama `akine-turno-por-practica` en los dos repos. Migración reservada **`V83`**, contrato
> **`0.222.0`** (`main` está en `V82` / `0.221.0`, api #269).

## 1. Por qué

Hoy no se entiende **qué trabajo se hizo y qué se cobra**:

- El turno se reserva por **actividad** (oferta: "Rehabilitación deportiva · 60 min").
- En la atención el profesional carga tratamientos realizados, cada uno una **práctica** del catálogo.
- Al cerrar, `CotizadorDeAtencion.candidatas` (DP-11) toma la primera práctica realizada con
  cobertura —o la principal de la actividad si no hubo realizadas— y genera **una** obligación con
  ella. La elección no se ve en ninguna pantalla: se hizo A y B, se cobró A, y nadie lo dijo.
- La relación actividad ↔ prácticas tiene pantalla (`/servicios/ofertas/:id/practicas`), pero su
  enlace se quitó en web #231 y sólo se llega escribiendo la URL.
- El catálogo de prácticas mezcla prácticas que se cobran con técnicas que se aplican: V77 dejó diez
  "de las más usadas", cuatro generales y seis técnicas. Las 79 de V38 son todas técnicas.

## 2. Qué queremos (palabras del usuario)

- "El turno es Kinesiología general": **prácticas grandes y generales**, sin entrar en técnicas.
- **Cobrar esa práctica de manera directa.**
- Las **actividades** quedan para clases y grupales ("ese tipo de cosas para cobrar").
- Los datos cargados hoy no importan: se borran y se vuelve a sembrar.

## 3. Objetivos, no objetivos, anti-objetivos

**Objetivos**

1. Un turno individual = **una práctica general** = **un cobro** de esa práctica.
2. Lo **realizado** (técnicas) se registra en la atención y **no toca el cobro**.
3. En pantalla, al reservar, en recepción y al cerrar se ve **qué práctica se cobra** y cuánto paga
   cada parte.
4. Un solo modelo de aranceles: arancel por práctica + reglas de cobertura (V65–V66). Sin respaldo
   al convenio por actividad.
5. Catálogo global curado: prácticas generales por un lado, técnicas por otro.

**No objetivos**

- Clases, inscripciones, packs y abonos (actividades grupales) no cambian en su circuito, salvo que
  **dejan de cobrarse a obras sociales** (decisión del usuario, §5.2).
- Cobrar varias prácticas por sesión. Si un día hace falta, es otra etapa.
- Reemplazar la oferta por una tabla nueva (`practica_sede`): es el camino B, descartado.
- ~~Migrar datos existentes: se recrean las bases.~~ Desde #282 la V83 sí migra datos: ver §10.

**Anti-objetivos (sería fracaso aunque funcione)**

- Que el sistema elija en silencio qué cobrar.
- Que el usuario vea las palabras "oferta" o "servicio" para algo que es una práctica.
- Que haya dos lugares donde se carga el precio de una práctica.

## 4. Caminos considerados

| | A. La oferta individual es "práctica de la sede" (**elegido**) | B. Turno → práctica directa |
|---|---|---|
| Modelo | La oferta individual apunta a **una** práctica; turno y obligación guardan `practica_id` | Tabla nueva `practica_sede`; turno pasa de `oferta_id` a `practica_id`; oferta sólo para clases |
| Conserva | Duración, profesionales, box, portal, series, lista de espera, honorarios, plan de tratamiento | Nada: todo se muda |
| Costo | Un PR mediano por repo | ~300 archivos que leen `ofertaId`; semanas, riesgo alto sobre la vertical que anda |
| Contra | Queda un objeto intermedio (la oferta) que la pantalla no nombra | — |

Elegido A por el usuario: logra el objetivo con una fracción del riesgo. Borrar los datos abarata la
migración en los dos caminos, no el código.

## 5. Diseño

### 5.1 Catálogo: prácticas y técnicas

`practica` gana una columna **`tipo`**: `PRACTICA` (se reserva y se cobra) o `TECNICA` (se registra
en la atención). *Llamada del diseño:* columna y no tabla nueva, porque el catálogo clínico, la
búsqueda, las prácticas propias del centro y `tratamiento_realizado.practica_id` ya funcionan sobre
`practica`.

**Prácticas generales globales** (V83 las siembra; criterio: *una práctica aparte sólo si se cobra
distinto*):

| # | Kinesiología y fisioterapia |
|---|---|
| 1 | Evaluación kinésica |
| 2 | Sesión de kinesiología (fisiokinesioterapia ambulatoria: traumatológica, deportiva, postural) |
| 3 | Kinesiología respiratoria |
| 4 | Rehabilitación neurológica |
| 5 | Kinesiología pediátrica / estimulación temprana |
| 6 | Drenaje linfático / dermatofuncional |
| 7 | Rehabilitación de suelo pélvico |
| 8 | Rehabilitación vestibular |
| 9 | Rehabilitación cardiovascular |
| 10 | Kinesiología a domicilio |
| 11 | Hidrokinesioterapia |
| 12 | Kinesiología en internación |

| # | Otras disciplinas (vuelven de V13) |
|---|---|
| 13–14 | Terapia ocupacional: evaluación, sesión |
| 15–16 | Fonoaudiología: evaluación, sesión |
| 17–18 | Nutrición: consulta inicial, control |
| 19–20 | Psicología: primera entrevista, sesión |

**Técnicas globales**: las 79 de V38 más electroterapia, láser, magnetoterapia y ultrasonido de V13,
reactivadas con `tipo = TECNICA`. Masoterapia, TENS, etc. quedan como técnica.

Cada centro puede sumar prácticas y técnicas propias (ya existe).

### 5.2 La práctica de la sede (oferta individual)

- `oferta_servicio_consultorio.practica_id` (nuevo). Regla: **`modalidad = INDIVIDUAL` ⇔
  `practica_id` no nulo**; `servicio_id` pasa a nullable y es nulo en las individuales.
- El nombre visible de una oferta individual es el de su práctica (`nombre_comercial` se completa
  con él; la sede puede renombrarla).
- **`oferta_practica` se deja de usar** (individuales y grupales): la oferta individual tiene una sola práctica, en
  su propia columna. Se borra la pantalla `practicas-de-la-oferta` y sus endpoints
  (`reemplazarPracticasDeOferta` y la lectura) salen del contrato.
- Las ofertas grupales siguen con `servicio_id` como hoy, pero **se cobran sólo como particular, pack
  o abono, nunca a la obra social** (decisión del usuario del 07/12): `admite_obra_social = false`
  obligatorio en grupales, y la atención clínica de un participante (08.05) devenga particular.
- **La práctica de la sede es sólo práctica + duración** (decisión del usuario del 07/12, "bien
  simple"). En individuales:
  - **Sin habilitaciones de profesionales ni de boxes:** cualquier profesional de la sede atiende
    cualquier práctica de la sede. El motor de agenda toma a todos los profesionales con
    disponibilidad en la sede en lugar de las habilitaciones de la oferta. `requiere_profesional =
    true`, `requiere_espacio = false`: el turno no ocupa box.
  - **Sin prepago por práctica:** rige el cobro previo del centro (Organización → Recepción, V60).
    `exige_prepago` queda `false` y no se edita en individuales.
  - **Portal:** todas las prácticas de la sede son reservables por el paciente.
  - Caso obligatorio y registro clínico toman los valores por defecto (sin caso obligatorio, genera
    registro clínico); no se editan en pantalla.
- Las ofertas grupales (clases) conservan profesionales, box, cupo, prepago y honorarios como hoy.
- **Precio particular** = arancel de la práctica (`practica_arancel`). Para individuales, `precio_base`
  y los precios particulares por vigencia (B-3) dejan de usarse y salen de pantalla.

### 5.3 Turno y obligación

- `turno.practica_id` (nuevo, no nulo en turnos de oferta individual), copiado de la oferta al
  reservar. Igual en `turno_serie` y `lista_espera_turno`.
- **Recepción puede cambiar la práctica que se cobra** (p. ej. se reservó sesión y resultó
  evaluación), eligiendo entre las prácticas de la misma sede. Queda auditado.
  **Sólo antes del cierre de la sesión** (decisión del usuario del 07/12): cerrada, la práctica queda
  fija; para corregir se anula la deuda y se rehace con el circuito de anulación que ya existe.
- `obligacion.practica_id` = la del turno. `CotizadorDeAtencion` recibe la práctica; se borra
  `candidatas` y la regla DP-11. Una sesión sin turno (atención sin turno, DP-43) toma la práctica de
  la oferta elegida al abrirla.
- La cuenta de la atención en recepción (api #269) y el cobro previo leen la práctica del turno.
- *Llamada del diseño:* **cambiar la práctica en recepción es cambiar la práctica de la sede**
  (`turno.oferta_id` y `turno.practica_id` juntos), para que el invariante oferta ↔ práctica no se
  rompa. El horario del turno no se revalida (el paciente ya está ahí).
- *Llamada del diseño:* **una sede tiene a lo sumo una práctica de la sede por práctica del
  catálogo** (unique `organization_id, consultorio_id, practica_id` en individuales vigentes), con
  **una sola duración igual para todos los profesionales** (decisión del usuario del 07/12): la
  duración por profesional (`oferta_duracion_profesional`) deja de usarse en individuales y sale de
  pantalla. El arancel es uno por práctica.
- **Autorizaciones:** `SesionCerrada` lleva la práctica del turno y `ConsumoDeAutorizacionEnCierre`
  elige la autorización por **esa** práctica, no por las realizadas (que ahora son técnicas).
- **Plan de tratamiento:** `plan_item` sigue contando por `oferta_id` (la práctica de la sede);
  `plan_item.servicio_id` pasa a nullable. No se reabre 04.04.
- **Tratamientos realizados** (`tratamiento_realizado`, `sesion_version_tratamiento`) sólo admiten
  `tipo = TECNICA`. Ya no influyen en el cobro: se quita el 409 `enmienda-cambia-practicas`.

### 5.4 Aranceles y coberturas

- `practica_arancel` y `regla_cobertura`: se quita `servicio_id` (V76 ya lo hizo opcional).
- `ContractingArancelDirectory`: se borra el respaldo al convenio (`convenio_arancel`) para
  prácticas sin arancel propio. Práctica sin arancel = particular sin precio → la recepción avisa
  "Cargá el arancel en Coberturas".
- El convenio sigue aportando requisitos (orden, autorización, credencial) y tope mensual.
- Se borra la pantalla "Aranceles del convenio" del web.
- Autorizaciones: ya son por práctica; sin cambios.

### 5.5 Pantallas (web)

| Pantalla | Cambio |
|---|---|
| Nuevo turno | "Práctica" en vez de "Prestación"; lista `Sesión de kinesiología · 45 min`; sin grupales |
| Detalle de turno, agenda, recepción | Muestran la práctica; recepción permite cambiarla (§5.3) |
| Cierre de la atención | Bloque **Se hizo** (técnicas) y bloque **Se cobra** (práctica, arancel, obra social, coseguro) |
| Menú Servicios | Se parte en **Prácticas de la sede** (individuales: sólo práctica del catálogo y duración) y **Actividades** (grupales, como hoy) |
| Catálogo clínico | Pestañas Prácticas / Técnicas |
| Coberturas | Sin servicio; lista sólo `tipo = PRACTICA` |
| Portal del paciente | Reserva prácticas de la sede |
| Borradas | Prácticas de la actividad, Aranceles del convenio, precios particulares de ofertas individuales |

Vocabulario: nunca "oferta" ni "servicio" para una individual.

### 5.6 Datos y siembra

- V83 reescribe catálogo y esquema y, desde #282, **migra los datos existentes** (§10). Bases locales y del CI se
  recrean desde V1.
- Se borran los servicios globales clínicos de V38 (categorías de kinesiología y evaluaciones); quedan
  los de actividades (Pilates, Yoga, gimnasia, talleres, adultos mayores, acuáticas, recreativas,
  infantiles, embarazo, entrenamiento, preparación física, flexibilidad).
- `npm run demo:sembrar` (Centro Demo) se rehace: prácticas de la sede, aranceles, reglas de dos
  obras sociales, turnos con técnicas realizadas, clases.
- Vistas del asistente SQL (V78) que lean `oferta_practica` o la práctica de la oferta se ajustan.
- Fichas del manual afectadas se actualizan.

## 6. Restricciones

- Contrato: cambio **incompatible** (salen endpoints de prácticas de la oferta; cambian DTOs de
  turno, oferta y tratamiento). Se publica 0.222.0 y el cliente web se regenera en el mismo par de
  PRs; no hay consumidores externos.
- Una sesión por worktree (`wt-API-PRACTICA`, `wt-WEB-PRACTICA`); migración y contrato reservados.
- CI corre la suite; localmente sólo lo que toca el cambio.

## 7. Design challenge

1. **Ownership.** `practica.tipo` es de `catalog`; `oferta.practica_id` de `offering`;
   `turno.practica_id` de `scheduling`; `obligacion.practica_id` ya es de `billing`. Nadie escribe
   tablas ajenas: `scheduling` copia la práctica leyendo `offering.spi`.
2. **Ciclos.** `scheduling → offering.spi` y `billing → offering.spi` ya existen. No hay arista
   nueva; `billing` deja de necesitar `PracticasDeOfertaDirectory` para elegir candidatas.
3. **Tenant.** No hay tablas nuevas. Las columnas nuevas van en tablas con `organization_id`; los
   índices nuevos (`turno` por práctica) lo llevan primero.
4. **Reglas maestras.** Turno ≠ Sesión se mantiene: el turno dice qué se **reservó y se cobra**, la
   sesión qué se **hizo**. Obligación ≠ Cobro ≠ Caja no cambia.
5. **Baja lógica.** Los servicios clínicos globales y las técnicas se dan de baja lógica o cambian
   de `tipo`; no hay `DELETE` de historia (igual no hay datos que preservar).
6. **Contrato.** Incompatible, declarado (§6). Sin consumidores externos: minor 0.222.0 con cliente
   regenerado en el mismo par de PRs, como en cambios previos.
7. **Ruta crítica.** Prácticas, aranceles, reglas, ofertas, turnos y obligación existen.
8. **El caso que rompe el diseño.** Se reservó "Sesión de kinesiología" y el profesional terminó
   haciendo una evaluación, que la obra social paga distinto. Lo resuelve el cambio de práctica en
   recepción (§5.3), auditado, **antes del cierre**. Si se cerró con la práctica equivocada, se anula
   la deuda por el circuito existente; no hay recotización automática.

## 8. Lo que queda al constructor

- Nombres finales de columnas, DTOs y operaciones.
- Cómo reescribir V83 sobre una base con datos de prueba del CI (si algún IT siembra ofertas con
  `servicio_id` en individuales, se corrige el IT).
- Qué tests se borran con DP-11 y `enmienda-cambia-practicas`, y cuáles se agregan (los que
  cubren: oferta individual sin práctica rechazada, turno copia la práctica, cobro = práctica del
  turno, técnica no cobrable, cambio de práctica en recepción).
- Orden de los PR: backend primero, web después con el cliente 0.222.0.

## 9. Práctica del centro (V86, 0.225.0)

Después de V83 el usuario pidió que la práctica sea **del centro y no de la sede**. Cambia lo de §5
que decía "una práctica va una vez por sede":

- La oferta INDIVIDUAL (práctica) tiene `consultorio_id` NULL: se carga una vez para toda la
  organización, con una sola duración, y se reserva en cualquier sede. La atiende cualquier
  profesional de la sede del turno (las habilitaciones ya eran por membership; lista vacía = todos).
- La GRUPAL (clase) sigue siendo de una sede. Un CHECK nuevo lo exige: INDIVIDUAL ⇒ sin sede,
  GRUPAL ⇒ con sede.
- `uk_oferta_practica_sede` se reemplaza por los uniques parciales `uk_oferta_practica_centro` y
  `uk_oferta_centro_nombre_vigente` (`WHERE consultorio_id IS NULL`). El 409 sigue siendo
  `practica-ya-habilitada-en-sede`, con texto "ya está en el centro".
- Crear, editar y dar de baja una práctica exige `consultorio:manage` **de toda la organización**,
  además del de la sede desde la que se opera.
- La sede del turno sale del pedido, no de la oferta. El portal lista la práctica una vez por sede
  activa y pide `consultorioId` en disponibilidad y reserva (opcional si hay una sola sede).

Decisiones, migración de datos y riesgos: `AKINE-practica-del-centro.md`.

## 10. Backfill de datos existentes (#282, 08/12/2026)

La primera V83 no migraba datos: sobre una base con ofertas individuales el CHECK
`ck_oferta_practica_o_servicio` fallaba y ninguna migración posterior llegaba a correr (base de
prueba del servidor: 16 ofertas en 5 organizaciones). El arreglo va **dentro** de la V83.

**Mapeo por oferta, no por servicio ni por código** (decisión del coordinador, no clínica):

1. Práctica general de la V83 cuyo nombre coincide con el nombre comercial de la oferta o, si no,
   con el de su servicio. La comparación ignora mayúsculas, tildes y espacios, y suma unos alias
   fijos: «Kinesiología general», «Kinesiología» y «Fisiokinesioterapia» → `KIN_SESION`; «Evaluación
   kinesiológica» → `KIN_EVAL`; «Rehabilitación respiratoria» → `KIN_RESPIRAT`; «Estimulación
   temprana» → `KIN_PEDIATRICA`; «Drenaje linfático manual» y «Kinesiología dermatofuncional» →
   `KIN_LINFATICO`; «Kinesiología domiciliaria» → `KIN_DOMICILIO`; «Hidroterapia» → `KIN_HIDRO`.
2. Si no coincide, o si otra oferta de la misma sede ya ocupa esa práctica
   (`uk_oferta_practica_sede`; gana la coincidencia por nombre de oferta y, a igualdad, la más vieja),
   **práctica propia de la organización** (`tipo = PRACTICA`) con el nombre de la oferta: la vigente
   que ya tenga ese nombre o una nueva con código `V83_OFERTA_<id>`. Las sedes con una oferta del
   mismo nombre comparten la práctica. Su especialidad sale de la práctica principal vieja
   (`oferta_practica`), o Kinesiología.
3. Si algo queda sin práctica, o dos ofertas de una sede quedan con la misma, `RAISE EXCEPTION` con la
   oferta y la organización: nada se borra en silencio.

**Lo que depende de la oferta:**

| Tabla | Qué hace la V83 |
|---|---|
| `oferta_servicio_consultorio` | Individual: `practica_id` del mapeo, `servicio_id` NULL, sin box (`requiere_espacio = false`, `requiere_profesional = true`). Precio base, precios particulares y prepago histórico no se tocan. Grupal con obra social: `admite_obra_social = false` (aviso en el log). |
| `turno`, `turno_serie`, `lista_espera_turno` | `practica_id` = la de su oferta; las de clases, NULL. |
| `practica_arancel` | Cada práctica del mapeo sin arancel toma lo que su oferta cobraba: precio particular vigente, precio base o, sin precio, el arancel de su práctica principal vieja. Si varias ofertas van a la misma, decide la vigente más vieja (la que conserva V86). Un arancel existente no se pisa. |
| `regla_cobertura` | Una regla de un servicio sin práctica ("todas las prácticas del servicio") se reescribe sobre las prácticas a las que fueron sus ofertas individuales; sin servicio valdría para todo. Si el servicio no tenía individuales (solo clases, que ya no se cobran a obra social), se borra con aviso en el log. Las reglas con práctica o sin servicio no cambian. |
| `plan_item`, `obligacion` | Sin cambios: el plan cuenta por oferta y la obligación ya guarda su práctica. |

Después, V86 deja una práctica del centro por práctica: si dos sedes iban a la misma, la más nueva
queda de baja lógica y sus turnos la siguen referenciando.

**Checksum.** El cambio altera el checksum de la V83: donde la versión anterior ya se aplicó hace
falta `flyway repair`. No cambia el esquema: en una base que ya pasó la V83 el backfill no corre.

Prueba: `MigracionV83ConDatosIT` (base hasta V82 con tres ofertas individuales sobre el mismo
servicio, una que choca en la sede, otra sede y una clase; y el caso de base vacía).

