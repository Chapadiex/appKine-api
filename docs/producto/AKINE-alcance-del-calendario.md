# AKINE — Alcance del calendario de turnos

> Para la defensa (RQ-CAL-06). Responde las preguntas habituales sobre cómo se gestiona el
> calendario: qué hace el sistema, qué decide una persona y qué queda fuera. Cada afirmación apunta
> al lugar del código o del diseño donde se puede comprobar. Escrito el 28/11/2026.

## 1. De dónde sale un turno disponible

Un horario se ofrece cuando coinciden cuatro cosas, y se calcula **al consultar**, nunca se guarda:

1. **La sede atiende** ese día y a esa hora (horario general, feriados y cierres de la sede).
2. **El profesional atiende** en esa franja (su horario semanal menos sus ausencias y bloqueos).
3. **El profesional está habilitado** para ese servicio.
4. **Queda lugar**: el servicio define cuánto dura el turno y cuántos pacientes atiende a la vez un
   mismo profesional.

Ejemplo: tres kinesiólogos de 9 a 12 con turnos de 60 minutos y un paciente por vez dan **tres
lugares a las 9, tres a las 10 y tres a las 11**. El cupo se cuenta por profesional, no por servicio.

Dónde: `scheduling` (`AgendaService`, `RevalidadorDeSlot`), `resource` (disponibilidad efectiva),
`offering` (duración, capacidad y habilitaciones). Diseño: `docs/diseno/AKINE-agenda-disponibilidad-central.md`.

## 2. Preguntas y respuestas

| Pregunta | Respuesta |
|---|---|
| ¿Cuánto dura un turno? | Lo define cada servicio de la sede, en minutos. Un profesional puede tener una duración propia para ese servicio. |
| ¿Dos personas pueden reservar el mismo lugar? | No. Todas las reservas de una sede se ordenan con un bloqueo y el servidor vuelve a comprobar el lugar al confirmar. La segunda recibe un rechazo con el motivo exacto: sin cupo, horario que ya no existe o profesional ocupado. |
| ¿Se admite más de un paciente a la misma hora? | Sí, si el servicio lo declara (capacidad mayor que uno, por ejemplo un gimnasio terapéutico). Es cupo normal, no sobreturno. |
| ¿Se admiten sobreturnos? | Lo decide cada sede: sin tope, un máximo por franja, o ninguno. Además exige un permiso propio y un motivo, y queda registrado quién lo autorizó. Un sobreturno sólo se superpone con turnos de la misma sede: no con una clase ni con un turno del profesional en otra sede. |
| ¿Un profesional puede atender en dos sedes? | Sí, y el sistema no lo deja estar en dos a la vez: la ocupación se mira por persona en todas las sedes. |
| ¿Qué pasa si un profesional se enferma? | Se carga la ausencia (día o rango, completa o por horas). **Antes de guardar** el sistema muestra los turnos afectados. Desde ahí se pueden cancelar en un acto, pasar en un acto a otros profesionales que atiendan a esa hora, o resolver uno por uno. |
| ¿Se cancelan solos los turnos? | No. El sistema nunca cancela un turno por su cuenta: muestra el impacto y alguien decide. Si la ausencia se guarda sin resolverlos, quedan marcados "fuera de disponibilidad" en la agenda. |
| ¿Se avisa al paciente? | Sí, por correo, al reservar, cancelar y mover (hora, sede o profesional). En las operaciones en lote la pantalla lista a quién se le mandó el correo y quién no tiene correo, con su teléfono, para llamarlo. |
| ¿Queda registro? | Cada turno guarda su historial (quién, cuándo, de qué estado a cuál, motivo). Cancelar y mover exigen motivo. Además queda en la auditoría y en la cola de notificaciones. |
| ¿Se puede borrar un turno? | No. Cancelar libera el lugar y conserva el turno con su motivo. |
| ¿Y si el paciente no viene? | Se registra la ausencia. No libera el lugar (la hora se perdió) y no afecta a sus otros turnos. |
| ¿Turnos repetidos? | Sí: series semanales con vista previa. Cada turno de la serie conserva identidad e historial; se puede cancelar o mover uno, los siguientes o todos, con confirmación. Los feriados se omiten y se informan. |
| ¿Qué pasa si cambia el horario de un profesional con turnos dados? | Antes de guardar se muestran los turnos que quedarían fuera. |
| ¿Hay lista de espera? | Sí, por servicio y profesional, con prioridad. |
| ¿Reservar es atender? | No. El turno es la reserva; la sesión es la atención y se registra aparte. Que un turno esté confirmado no prueba que el paciente vino. |

## 3. Qué decide una persona y con qué permiso

| Acción | Permiso | Quién lo tiene por defecto |
|---|---|---|
| Ver la agenda | `turno:read` | Todo el personal de la sede |
| Dar, mover y cancelar turnos | `turno:manage` | Administración y recepción; el profesional, sólo los suyos |
| Autorizar un sobreturno | `turno:sobreturno` | Administración |
| Cargar ausencias y bloqueos | `agenda:excepciones` | Administración y recepción; el profesional, los suyos |
| Horarios y política de sobreturnos | `agenda:horario` | Administración |

El servidor comprueba el permiso en cada operación; lo que la pantalla oculta es sólo comodidad.

## 4. Qué queda fuera del alcance

- **Avisos por SMS o WhatsApp.** El aviso es por correo; a quien no tiene correo se lo llama.
- **Turnos tomados por el paciente desde un portal.** Los da el personal del centro.
- **Reparto automático al "mejor" profesional.** Al pasar turnos en lote se respeta el orden que
  elige quien opera.
- **Reasignación automática al cargar una ausencia.** Es una decisión de una persona.
- **Tope de sobreturnos distinto por profesional o por servicio.** Es uno por sede.
- **Sincronización con calendarios externos**: está en desarrollo aparte y no forma parte de esta entrega.

## 5. Cómo se prueba que la concurrencia funciona

Las reglas de cupo y de solapamiento se prueban contra PostgreSQL real con peticiones simultáneas
(`TurnoConcurrenteIT`, `AgendaDescuentaReservasIT`, `BajaDeSedeContraReservaIT`), no con dobles de
prueba: de N reservas simultáneas por el mismo lugar, una gana y las demás reciben un rechazo limpio.
