---
id: agenda
titulo: Agenda
grupo: Agenda
rutas: ["/agenda", "/agenda/turnos/:turnoId"]
permisos: []
relacionadas: [buscar-disponibilidad, recepcion-del-dia, series-de-turnos, lista-de-espera, horarios-de-profesionales, practicas-de-la-sede, atencion]
palabras: [dar turno, reservar turno, agenda del día, calendario de turnos, sobreturno, reprogramar turno, cancelar turno, bloquear agenda, turnos de la semana, grilla]
---

## Para qué sirve

Es la agenda de **la sede en la que estás**: los turnos del día, la semana o el mes, en columnas
por profesional o por box. Desde acá das turnos, los movés, los cancelás y bloqueás horarios.

> [!importante]
> Un **turno** es la reserva del horario. La **sesión** es la atención clínica, y se registra
> aparte, en la pantalla de atención. Que un turno diga **Confirmado** no quiere decir que el
> paciente vino ni que pagó.

Cada turno individual es de una **práctica** de la sede, por ejemplo «Sesión de kinesiología · 45
min», y esa práctica es lo que se cobra. Las clases grupales se programan aparte, en
**Actividades → Clases**.

## Tareas

### Moverte por la agenda

![La barra de la agenda, con el período, el navegador de fecha y el botón Filtros marcados](captura:agenda/barra-de-la-agenda)

1. Entrá a :icono[operacion]: **Agenda**. Elegí cómo verla: **Día**, **Semana** o
   **Mes**.
2. Usá :icono[chevron-izquierda]: y :icono[chevron-derecha]: para ir para atrás o para adelante,
   **Hoy** para volver al día de hoy, o tocá la fecha :icono[calendario]: para elegir un día.
3. Tocá :icono[filtro]: **Filtros** para ver solo un **Profesional**, una **Práctica** o un
   **Estado**. **Limpiar** los saca todos.

En la vista **Día** podés elegir columnas por profesional (:icono[pacientes]:) o por box
(:icono[edificio]:). En **Mes** cada día muestra cuántos turnos tiene; tocalo para abrir ese día.
Para encontrar a alguien, escribí su nombre o DNI en **Buscar paciente o DNI**.

Arriba de la agenda están las pestañas de la sección: **Recepción**, **Agenda**, **Disponibilidad**
y **Series**. Son la única entrada a esas pantallas: no están en el menú. Sin permiso para ver los
turnos del día, solo aparecen **Agenda** y **Disponibilidad**.

### Dar un turno a un paciente

![El panel Nuevo turno, con el paciente, la práctica, los horarios disponibles y el botón Confirmar turno marcados](captura:agenda/nuevo-turno)

1. Tocá un horario libre de la grilla (al pasar el mouse dice **Dar turno**), o tocá
   :icono[agregar]: **Nuevo turno** arriba a la derecha.
2. Buscá y elegí al paciente.
3. Elegí la **Práctica** (la lista muestra cada una con su duración, por ejemplo «Sesión de
   kinesiología · 45 min») y, si hace falta, el **Profesional** (o dejá **Cualquier
   profesional**). Cualquier profesional con horario en la sede atiende cualquier práctica de la
   sede. Si aparece **Caso / Plan**, elegilo o dejá **Sin caso ni plan (primera consulta o turno
   suelto)**.
4. Elegí un horario en **Horarios disponibles**, o tocá **Primer disponible**. Si tocaste una
   celda, el horario ya viene cargado.
5. Tocá **Confirmar turno**.

En **Más opciones** podés anotar la cobertura con la que se piensa atender y **Observaciones**.
Las observaciones se ven en la agenda: no escribas información clínica.

> [!consejo]
> Si el paciente necesita varias sesiones iguales por semana, tocá **Programar varias sesiones**
> dentro del mismo panel: se arma una serie de turnos de una vez.

### Dar un sobreturno

1. Abrí el turno que ocupa el horario y tocá **Agregar sobreturno** (aparece si ese turno todavía no
   empezó). También podés tocar **Crear sobreturno** en **Nuevo turno**, cuando el horario elegido
   está ocupado y lo admite.
2. Elegí al paciente y escribí el **Motivo del sobreturno**. Es obligatorio y se ve en la agenda: no
   escribas información clínica.
3. Tocá **Crear sobreturno**.

Hace falta el permiso para dar sobreturnos.

### Ver un turno y registrar lo que pasó

![El panel de un turno, con las secciones Seguimiento y Gestión y el botón Cancelar turno marcados](captura:agenda/detalle-de-turno)

1. Tocá el turno en la grilla. Se abre su panel con el cuándo, la práctica, quién atiende y dónde.
2. En **Seguimiento** están las acciones del momento: **Confirmar** (solo si el turno está
   reservado), **Paciente presente**, **Iniciar atención** (dice **Abrir la atención** si ya está en
   curso) o **Marcar ausente**. En un turno atendido aparecen **Ver la atención** y **Programar
   próxima sesión**.
3. En **Gestión** podés **Reprogramar**, **Cambiar de sede**, **Ver historial**, **Ver paciente** y,
   si tiene, **Ver caso**, **Ver plan** o **Ver la serie**. Cuando el paciente llegó o ya se atendió,
   también está **Cobrar**, si tenés el permiso para registrar cobros.
4. Para cancelarlo, tocá **Cancelar turno**, elegí **Quién cancela** y el **Motivo**, y confirmá con
   **Cancelar turno**. Si el motivo es **Otro**, la **Observación** es obligatoria.

Cancelar libera el lugar, que vuelve a la agenda. El turno no se borra: queda con su motivo y su
historial. Si alguien de la lista de espera puede usar ese horario, aparece un aviso con **Ver
lista de espera**.

### Que el paciente agende el turno en su Google Calendar

Si el paciente tiene correo cargado, el aviso del turno que le llega al reservar o reprogramar trae
el enlace **Agregalo a tu Google Calendar**: lo abre con su cuenta y el turno le queda agendado.

Si no tiene correo, o lo pide por otro medio, abrí el turno y, bajo el cuándo, tocá **Copiar enlace**
y mandáselo por el medio que uses. **Google Calendar** abre el mismo enlace en otra pestaña. Los
dos aparecen mientras el turno está reservado o confirmado.

### Reprogramar un turno

1. Abrí el turno y tocá **Reprogramar**.
2. Elegí desde qué fecha buscar y, si querés, otro **Profesional**. **¿Quién está libre a esta
   hora?** muestra quién más puede atender en el mismo horario.
3. Elegí el horario nuevo, el **Motivo** y, si hace falta, una **Observación**. Si el motivo es
   **Otro**, la observación es obligatoria.
4. Tocá **Reprogramar**.

Es el mismo turno: conserva paciente, caso, plan e historial. Si estaba confirmado, vuelve a quedar
**Reservado**. En la agenda queda marcado con ↻.

### Marcar que el paciente no vino

1. Abrí el turno y tocá **Marcar ausente**.
2. Si el turno es de un plan, elegí si **esta ausencia consume una sesión del plan**.
3. Escribí un motivo si querés y tocá **Registrar la ausencia**.

> [!importante]
> La ausencia no libera el lugar: la hora se consumió igual.

### Bloquear la agenda

1. Tocá :icono[candado]: **Bloquear** arriba a la derecha (hace falta el permiso para bloquear la
   agenda).
2. Elegí **A quién afecta** (un profesional o **Toda la sede**) y el **Tipo**: **Licencia**,
   **Vacaciones**, **Capacitación**, **Personal**, **Institucional** u **Otro**.
3. Completá **Fecha desde** y **Fecha hasta**, y las horas o **Todo el día**.
4. Tocá **Revisar**. Si hay turnos en ese período, se listan.
5. Elegí qué hacer con ellos: **Reprogramar turnos**, marcarlos y resolverlos todos juntos (ver
   abajo), o **Crear bloqueo igualmente**.

Si creás el bloqueo con turnos adentro, esos turnos **no se cancelan**: quedan marcados **A
reubicar** hasta que los muevas o los canceles.

En la grilla, el bloqueo se ve con :icono[candado]:. Para revisarlo o sacarlo, tocá **Ver o quitar**
sobre el bloqueo.

### Resolver los turnos de un profesional que falta

1. Cargá la ausencia con :icono[candado]: **Bloquear** y tocá **Revisar**: se listan los turnos
   afectados.
2. Marcá los turnos (o la casilla de arriba para marcarlos todos).
3. En **Qué hacer con los elegidos** elegí **Pasar a otro profesional** o **Cancelar**.
4. Si los pasás, elegí en **A quién** un profesional o **Cualquiera con lugar**. Cada turno conserva
   su hora y su práctica, y queda con alguien de la sede que está libre.
5. Elegí el **Motivo** y tocá **Pasar en lote** o **Cancelar en lote**.

Cada fila muestra lo que pasó con su turno. Los que quedaron sin lugar no muestran nada en la fila:
el resumen de arriba dice cuántos son **sin lugar**. Quiere decir que nadie más puede a esa hora:
esos turnos no se tocaron y hay que moverlos de hora o cancelarlos.

> [!importante]
> El aviso al paciente sale por correo. La columna **Aviso** dice **Correo enviado** o **Sin
> correo**, con el teléfono de la ficha: a esos pacientes hay que llamarlos.

## Qué significa cada estado

- **Reservado**: el lugar está tomado, falta confirmarlo.
- **Confirmado**: la reserva quedó confirmada. No dice que vino ni que pagó.
- **Paciente presente**: llegó al centro y está en la recepción.
- **En atención**: el profesional abrió la atención clínica.
- **Atendido**: la atención clínica se registró.
- **Se retiró**: llegó, pero se fue sin ser atendido. Ya no se puede marcar ausente ni mover.
- **Ausente**: no vino y la hora se consumió igual.
- **Cancelado**: el lugar se liberó y volvió a la agenda.
- **A reubicar**: el turno quedó fuera del horario del profesional, por ejemplo por un bloqueo, o
  choca con una clase.
- **Sobreturno**: no es un estado, es una marca que se suma al estado. Es un turno dado encima de
  otro, con motivo registrado.

## Problemas comunes

- **«No hay turnos para este día»**: si además dice que no hay horarios de atención cargados, el
  profesional no tiene horario ese día. Se carga en **Cargar horarios**. **Próximo día con
  turnos** salta al siguiente día con reservas, y **Nuevo turno** abre el alta.
- **No veo Bloquear o Cargar horarios**: **Bloquear** necesita el permiso para bloquear la agenda,
  y **Cargar horarios**, el permiso para cargar horarios.
- **«Ese horario ya no está disponible»** o **«Este horario acaba de ser reservado»**: alguien lo
  tomó mientras elegías. Elegí otra de las **Opciones disponibles**, o tocá **Agregar a lista de
  espera**.
- **«Esta persona todavía no es paciente»**: tocá **Activar como paciente** y seguí con el turno.
- **No veo el botón Nuevo turno**: hace falta el permiso para gestionar turnos en esta sede.
  Pedíselo a quien administra el centro.
- **«Este turno es de otro profesional»**: podés verlo, pero solo operás los turnos que atendés.
- **No puedo crear un sobreturno**: hace falta un permiso propio. Una clase no admite sobreturno.
- **La práctica que busco no aparece en Nuevo turno**: no está habilitada en esta sede. Se
  habilita en **Actividades y prácticas → Prácticas de la sede**.
- **El turno se dio con la práctica equivocada**: cambiala desde la recepción, antes de que se
  cierre la atención.
