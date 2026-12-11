---
id: recepcion-del-dia
titulo: Recepción del día
grupo: Agenda
rutas: ["/agenda/recepcion"]
permisos: [turno:read]
relacionadas: [agenda, atender-sin-turno, atencion, caja-diaria, ficha-de-la-persona, clases, practicas-de-la-sede]
palabras: [check-in, llegada, mostrador, sala de espera, quién viene hoy, registrar llegada, validar cobertura, llamar paciente, particular, prepago, cobrar antes de atender, coseguro, orden médica, documento de la obra social, bono, foto de la orden, cambiar la práctica, práctica que se cobra, era una evaluación]
---

## Para qué sirve

Es la lista del mostrador: quién viene hoy a **la sede en la que estás** y en qué punto está.
Llegó, se validó cómo se atiende, espera en la sala o ya lo llamaron.

> [!importante]
> Ninguno de estos pasos registra la atención. La recepción sigue la llegada al mostrador; la
> **sesión** clínica la abre el profesional desde la pantalla de atención.

La lista **incluye los turnos cancelados**: si alguien se presenta con un turno cancelado, ves el
motivo y se lo podés explicar.

## Tareas

### Seguir la llegada de un paciente

![La tabla de turnos del día, con la acción de la fila y el menú de más acciones marcados](captura:recepcion-del-dia/acciones-de-la-fila)

1. Entrá a :icono[operacion]: **Agenda**, tocá la pestaña **Recepción** y buscá al paciente en
   la tabla.
2. Tocá el botón de la fila. Muestra el paso que sigue, en este orden: **Registrar la llegada**,
   **Validar cobertura**, **Pasar a espera** y **Llamar**.
3. Las demás acciones están en el menú **⋯** de la fila.

La hora de llegada la pone el sistema. Tocar dos veces **Registrar la llegada** no duplica nada.

### Encontrar un turno en la lista

![La barra de la recepción, con la búsqueda, los filtros por estado y el botón Actualizar la lista marcados](captura:recepcion-del-dia/barra-de-la-recepcion)

1. Escribí el nombre o el documento en **Buscar paciente o documento**.
2. Filtrá por estado de la recepción: **Todos**, **Sin llegar**, **En mostrador**, **En espera**,
   **Llamados** o **Retirados o cerrados**. Cada uno muestra cuántos hay.
3. Tocá **Actualizar la lista** para traer los últimos cambios. La lista también se actualiza sola
   cada minuto.

Para ver otro día, usá :icono[chevron-izquierda]:, :icono[chevron-derecha]: o **Hoy**. En
:icono[filtro]: **Filtros** podés elegir una **Práctica**.

### Dar un turno desde la recepción

1. Tocá **Nuevo turno**, arriba a la derecha.
2. Se abre el alta del turno sobre esta pantalla, con el día que estás mirando. Completalo como en
   la **Agenda**.

Si el paciente viene sin turno y lo atienden igual, tocá **Atender sin turno**, al lado.

### Ver las clases del día

Debajo de la lista de turnos está **Clases grupales del día**, con el horario, el estado y los
lugares ocupados de cada clase. **Ver clase** abre su detalle. La tarjeta aparece si tenés el
permiso para ver las clases.

### Atender a alguien como Particular

La opción aparece cuando la recepción está en **Llegó** u **Observada**, o en **En espera** si
todavía no se atiende como Particular.

1. En el menú **⋯** de la fila, tocá **Atender como Particular**.
2. Escribí el **Motivo (obligatorio)**.
3. Tocá **Atender como Particular**.

Queda escrito en la recepción. No cambia la cobertura de la ficha del paciente.

### Cambiar la práctica del turno

Cada turno es de una práctica y esa práctica es la que se cobra. Si el paciente tenía turno para
una sesión y en realidad corresponde una evaluación (u otra práctica que se cobra distinto),
cambiala antes de que se cierre la atención.

1. En el menú **⋯** de la fila, tocá **Cambiar la práctica**.
2. Elegí la práctica nueva. Sólo aparecen las prácticas habilitadas en esta sede.
3. Tocá **Cambiar la práctica**.

El importe a cobrar se recalcula con el arancel de la práctica nueva y la cobertura del paciente.
El horario del turno no cambia, y el cambio queda en el historial del turno.

> [!importante]
> Con la atención **cerrada**, la práctica ya no se puede cambiar. Si se cerró con la práctica
> equivocada, hay que anular la deuda desde **Pagos y saldos** del paciente y registrarla de nuevo.

### Registrar que se fue sin ser atendido

1. En el menú **⋯** de la fila, tocá **Se retiro sin ser atendido**.
2. Escribí el **Motivo (obligatorio)** y tocá **Registrar el retiro**.

La llegada queda registrada. El turno ya no se puede marcar ausente ni mover, pero la atención se
puede abrir igual.

### Corregir una llegada cargada por error

1. En el menú **⋯** de la fila, tocá **Anular la llegada**.
2. Escribí un motivo si querés y tocá **Anular la llegada**.

> [!importante]
> Anular dice que el check-in fue un error y la llegada no vale. Queda en el historial y no se
> puede anular dos veces.

### Cobrar antes de atender

La fila muestra lo que le toca pagar al paciente por la práctica del turno: **Particular** con el
arancel de la práctica, o **Coseguro** cuando la llegada se validó con cobertura. El coseguro es
el arancel menos lo que paga la obra social. Aunque el centro no cobre antes de atender, el importe aparece igual
cuando el paciente llega, con la aclaración de que no se exige.

1. Tocá **Cobrar** en la fila; antes de validar la llegada está en el menú **⋯**. Se abre un panel
   al costado con la cuenta: el costo de la práctica, lo que paga la cobertura y lo que paga el
   paciente, con el importe ya cargado.
2. Elegí el **Medio de pago**, tocá **Cobrar** y confirmá. El panel se cierra y la fila dice
   **Cobrado** con el importe.

Se puede cobrar antes de que llegue el paciente. Si al cerrar la sesión el importe resulta otro,
la diferencia queda como saldo a favor o como deuda del paciente.

Qué pasa si no se cobra lo decide el centro en **Configuración → Organización**, pestaña
**Recepción**:

- **No**: la fila muestra el importe con «A cobrar; el centro no lo exige antes de atender» y
  ofrece **Cobrar**, pero nada lo pide.
- **Avisar**: la fila lo muestra y deja seguir.
- **Obligatorio**: al tocar **Pasar a espera** aparece **Falta cobrar antes de pasar a la sala de
  espera**. Tocá **Cobrar ahora**, o **Pasar sin cobrar** si administrás la sede: pide un motivo
  y queda en el historial.

### Adjuntar el documento de la obra social

Es el papel que trae el paciente: la orden médica, la autorización, un bono o la planilla de
asistencia.

1. En el menú **⋯** de la fila, tocá **Documento de la obra social**.
2. Elegí el tipo y tocá **Elegir archivo** o **Sacar foto**. Se acepta cualquier documento o foto (Word, Excel, PDF, fotos del celular) de hasta 25 MB.
3. Tocá **Adjuntar**.

Queda pegado a esa prestación y también aparece en los documentos del paciente: es el mismo
archivo, no una copia. El profesional puede adjuntarlo desde la pantalla de atención.

> [!importante]
> Que falte el documento avisa, pero no impide atender ni presentar a la obra social.

Cancelar, reprogramar o ver el historial se hace desde **Ver el turno**, en el menú **⋯**.

## Qué significa cada estado

La columna **Turno** es la reserva; la columna **Recepción** es el paso en el mostrador.

- **Llegó**: falta validar cómo se atiende.
- **Validada**: ya se sabe cómo se atiende (con cobertura o Particular).
- **Observada**: la validación encontró algo, por ejemplo una orden que falta. Advierte, pero no
  impide pasar a espera.
- **En espera**: llegó y aguarda ser llamado.
- **Llamada**: lo llamaron desde la sala. La atención es otro registro.
- **Se retiró**: se fue sin ser atendido. La llegada consta.
- **Anulada**: el check-in fue un error y la llegada no vale.
- **Cerrada**: el turno se canceló con la persona presente.
- **Pasó a atención**: el profesional inició la atención. Si nadie había marcado la llegada, la
  registró la atención a esa hora; esas llegadas no cuentan para la espera ni la puntualidad. Si
  la cobertura quedó sin validar, todavía podés validarla o atenderlo como Particular.
- **Sin recepción** / **Todavía no llegó**: el paciente aún no pasó por el mostrador.

## Problemas comunes

- **«Solo podés mirar la lista»**: registrar llegadas necesita el permiso para gestionar turnos en
  esta sede. Pedíselo a quien administra el centro.
- **No veo un paciente que dice tener turno**: revisá el día y que no tengas un filtro activo.
  **Limpiar filtros** los saca.
- **Las horas dicen «UTC»**: no se pudo averiguar la zona horaria de la sede. Avisá a quien
  administra el centro.
- **«Falta cobrar antes de pasar a la sala de espera»**: el centro tiene el cobro como
  obligatorio. Cobrá, o pedile a quien administra la sede que autorice el paso sin cobro.
- **El coseguro no es el que esperaba**: sale del arancel de la práctica del turno y de lo que
  paga el plan del paciente. Revisá que la práctica sea la correcta (si no, cambiala) y, en
  **Coberturas → Aranceles y coseguro**, el arancel de la práctica y la regla de ese plan.
- **«Cargá el arancel en Coberturas»**: la práctica del turno no tiene arancel. Pedile a quien
  administra las coberturas que lo cargue en **Coberturas → Aranceles y coseguro**.
- **No aparece Cambiar la práctica**: la atención ya está cerrada, o el turno es de una clase.
  Las clases no tienen práctica.
- **Un paciente viene sin turno**: tocá **Atender sin turno** arriba a la derecha.
