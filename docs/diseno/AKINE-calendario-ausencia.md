# AKINE — Calendario: ausencia de un profesional, avisos y tope de sobreturnos

> Estado: implementado el 28/11/2026 en la rama `akine-calendario-ausencia` (api y web), sin push.
> Migración **`V56`**, contrato **0.201.0** (provisorios: `V52`–`V53` y 0.198.0 son de la tanda del
> 27/11, 0.199.0 de Google Calendar y `V55`/0.200.0 de Mercado Pago; se renumera al integrar).
> Origen: punto 4 de `AKINE/REQUERIMIENTOS-faltantes-27-11.md` (RQ-CAL-01 a RQ-CAL-06).

## 1. Qué pedía y qué había

El tutor pidió que el calendario "cierre": si un profesional falta, sus turnos se anulan o se pasan a
otro, y el paciente se entera. También, que el centro decida si admite sobreturnos.

| Requerimiento | Antes | Ahora |
|---|---|---|
| RQ-CAL-01 ausencia: ver afectados, cancelar o pasar a otro en un acto | Bloqueo con consulta de impacto y **cancelación en lote**. Pasar a otro profesional era turno por turno | **Reasignación en lote** a la misma hora |
| RQ-CAL-02 aviso al paciente y lista de avisados y sin contacto | El aviso salía; quien no tenía correo quedaba sólo en el log | Cada resultado del lote dice `ENCOLADO` o `SIN_CORREO` con el teléfono |
| RQ-CAL-03 duración y cupo por servicio | Ya existía (`oferta.duracion_minutos`, `capacidad`, duración por profesional) | Sin cambio |
| RQ-CAL-04 el centro decide cuántos sobreturnos por franja | Sólo el permiso `turno:sobreturno` y el motivo | **Política de agenda** por sede, con tope |
| RQ-CAL-05 lugares por franja y con qué profesional | La agenda da `cupoTotal` y `cupoLibre` por profesional | Resumen por franja en el buscador (web) |
| RQ-CAL-06 alcance para la defensa | — | `docs/producto/AKINE-alcance-del-calendario.md` |

## 2. Reasignación en lote

`POST /api/v1/consultorios/{c}/turnos/reasignacion-en-lote`
`{ items: [{turnoId, expectedVersion}], profesionalesDestino: [membershipId…], motivo }`

- Es una **reprogramación** de cada turno a la misma hora con otro profesional
  (`CicloDeTurnoService.reprogramar`), cada una en su transacción: mismo lock de sede, misma
  revalidación (habilitado para el servicio, atiende a esa hora, con cupo, sin otro turno ni clase),
  mismo evento `REPROGRAMACION`, misma auditoría y mismo aviso `TURNO_REPROGRAMADO`. No se copió ninguna
  regla.
- `profesionalesDestino` va en orden: cada turno queda con el primero que puede. Uno solo = "todos a
  Gómez"; varios = "repartir entre los libres".
- Resultado por turno: `REASIGNADO`, `SIN_LUGAR` (ningún destino puede a esa hora; **el turno no se
  toca**) o `RECHAZADO` (versión vieja, con atención, con recepción, sin permiso).
- Exige `turno:manage` con alcance de sede. Con alcance propio, un profesional no le pasa su turno a
  otro: cada ítem vuelve `RECHAZADO` con `forbidden` (regla que ya tenía `reprogramar`).

## 3. Aviso al paciente

Los avisos salen sólo por correo. `AvisoAlPaciente { estado: ENCOLADO | SIN_CORREO, telefono }` viaja
en cada turno `CANCELADO` del lote de cancelación y en cada `REASIGNADO`. El teléfono viaja **sólo**
cuando no hay correo, para que la recepción llame.

El registro de a quién se avisó es el que ya había: la fila de `notification_outbox` (destinatario,
tipo, clave `turno-cancelado:<id>` o `turno-reprogramado:<id>:v<n>`, instantes de alta y de envío), el
evento del turno y la auditoría. No se agregó tabla.

## 4. Tope de sobreturnos

Tabla `politica_de_agenda` (dueño: `scheduling`), una fila por sede:
`max_sobreturnos_por_franja` — `NULL` sin tope (lo que había), `0` la sede no admite, hasta 20.

- `GET /consultorios/{c}/agenda/politica` (`turno:read`) y `PUT` (`agenda:horario`, no con alcance
  propio; control optimista con `expectedVersion`; auditado `POLITICA_DE_AGENDA_CAMBIADA`).
- `RevalidadorDeSlot` cuenta, antes de aceptar un sobreturno, los sobreturnos vivos del mismo
  profesional (o de la oferta, si no lleva profesional) que se **cruzan** con el intervalo. Con el
  tope alcanzado: 409 `sobreturno-tope-alcanzado` con `tope`.
- Corre bajo el lock de `agenda_sede` que ya toma la reserva: dos sobreturnos simultáneos no pasan
  los dos.
- `ValidacionDeHorario.admiteSobreturno` ya corría los controles del sobreturno sin lock: con el tope
  alcanzado responde `false` y la pantalla no ofrece la acción.

## 5. Design challenge

1. **Ownership.** `politica_de_agenda` es de `scheduling` y nadie más la lee.
2. **Ciclos.** No hay aristas nuevas: `scheduling` ya dependía de `organization.spi`, `person.spi` y
   `platform.spi`.
3. **Tenant.** La tabla lleva `organization_id` y su unique es `(organization_id, consultorio_id)`.
4. **Reglas maestras.** Reasignar mueve un turno (reserva); no toca sesiones. Un turno con sesión
   registrada se rechaza, como en la reprogramación suelta.
5. **Baja lógica.** No se borra nada. Un turno reasignado conserva id e historial.
6. **Contrato.** Aditivo: tres operaciones, un problem type y el campo `aviso` en el resultado de la
   cancelación en lote.
7. **Ruta crítica.** Todo se apoya en piezas en `main` (bloqueos, impacto, reprogramación, avisos).
8. **El caso que rompe el diseño.** Lote de 200 turnos con 20 candidatos y la agenda llena: hasta
   4.000 reprogramaciones fallidas, cada una con lock de sede. Es el techo declarado (200 × 20) y
   cada intento fallido corta en la prevalidación o en la primera consulta de cupo. Otro: el
   candidato elegido también falta ese día; el revalidador lo rechaza (`slot-no-disponible` nombra el
   cierre) y el turno queda `SIN_LUGAR`.

## 6. Límites declarados

- El aviso es por correo. No hay SMS ni WhatsApp: sin correo, la recepción llama.
- La reasignación conserva la hora. Mover de hora sigue siendo turno por turno (o por serie).
- No se elige al "mejor" candidato (menos cargado): es el primero de la lista que puede.
- El tope de sobreturnos es por sede, no por profesional ni por servicio.
- Cargar una ausencia **no** cancela ni mueve nada sola: muestra los afectados y alguien decide.
  Si se crea el bloqueo igualmente, los turnos quedan marcados fuera de disponibilidad.
- Las clases que quedan sin instructor se informan y se resuelven desde la grilla de clases.
