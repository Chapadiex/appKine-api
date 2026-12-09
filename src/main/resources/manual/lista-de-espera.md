---
id: lista-de-espera
titulo: Lista de espera
grupo: Agenda
rutas: ["/agenda/lista-de-espera"]
permisos: [turno:read]
relacionadas: [agenda, buscar-disponibilidad, recepcion-del-dia]
palabras: [espera, horarios liberados, turno cancelado, hueco, anotar paciente, sin lugar, avisar cuando se libere, turno liberado, prioridad, cancelación, lista de pendientes]
---

## Para qué sirve

Reúne a quienes esperan lugar para una práctica en **la sede en la que estás**. Se ordena por
prioridad y, a igual prioridad, por quién espera hace más tiempo.

Estar en la lista **no ocupa la agenda**. Asignar crea un turno común, con los mismos controles
que cualquier reserva.

Se abre desde la pestaña **Lista de espera** de :icono[operacion]: **Agenda**. El número al lado
de la pestaña cuenta los horarios cancelados que todavía están libres y le sirven a alguien que
espera. Se anota gente desde **Nuevo turno** o desde la pestaña **Disponibilidad**.

## Tareas

### Anotar a un paciente

![El panel Agregar a la lista de espera, con la práctica, las fechas, la prioridad y el botón Agregar a la lista marcados](captura:lista-de-espera/agregar)

1. En **Nuevo turno** o en la pestaña **Disponibilidad** de la agenda, cuando no hay lugar, tocá
   **Agregar a lista de espera**. Dentro de la lista, tocá :icono[agregar]: **Agregar a la lista**.
   Se abre el panel **Agregar a la lista de espera**: elegí al paciente si no viene elegido.
2. Elegí la **Práctica** y, si quiere, un **Profesional preferido**.
3. Completá **Fecha desde**, **Fecha hasta**, **Hora desde** y **Hora hasta**, y marcá los **Días
   posibles** (sin marcar, sirve cualquiera).
4. Elegí la **Prioridad**: **Normal**, **Alta** o **Urgente**. Si querés, agregá **Notas**, sin
   información clínica.
5. Tocá **Agregar a la lista**.

> [!consejo]
> Desde **Nuevo turno** o **Disponibilidad**, los datos ya cargados pasan solos al panel.

### Darle un turno a alguien de la lista

1. En la fila, tocá **Asignar**. Con **Práctica** y **Estado**, arriba, filtrás la lista.
2. En **Próximos horarios compatibles**, elegí uno.

El turno queda reservado y la entrada pasa a **Asignadas**. Si el horario ya no está, la persona
sigue en la lista.

### Ofrecer un turno que se canceló

Toda cancelación libera el horario, venga de la agenda, del portal del paciente, de una serie o de
**Bloquear agenda**. Una cancelación no genera ningún cobro ni devolución: la atención no se hizo.

1. En la lista de espera, arriba, **Horarios liberados para ofrecer** muestra los turnos cancelados
   de los próximos 30 días que siguen libres y le sirven a alguien, con cuántas personas esperan
   cada uno.
2. Tocá **Ver quiénes** en el horario. Se muestra **Compatibles con el horario que se liberó**,
   con el teléfono para llamar.
3. Tocá **Asignar** en la persona elegida. **Dejar de mostrar** vuelve a la lista.

Cuando cancelás desde el detalle del turno, el aviso **Ver lista de espera** lleva directo al paso 2.
Un horario que alguien volvió a reservar sale solo de la lista.

### Sacar a alguien de la lista

1. En el menú **⋯** de la fila, tocá **Descartar**.
2. Escribí un **Motivo (opcional)** y tocá **Descartar**.

Sale de la lista sin turno. No se borra: queda en las descartadas, con su motivo.

## Qué significa cada estado

- **Activas**: esperan lugar.
- **Asignadas**: ya recibieron un turno. **Ver turno** lo abre.
- **Descartadas**: salieron de la lista sin turno, con su motivo.

## Problemas comunes

- **«Ya pasó el último día que le servía»**: las fechas de la entrada vencieron. Anotalo de nuevo
  con otras fechas o descartalo.
- **«No hay horarios libres que le sirvan»**: debajo se explica hasta qué fecha se buscó. Probá
  más tarde o ampliá lo que le sirve anotándolo de nuevo.
- **«Esta persona todavía no es paciente»**: tocá **Activar como paciente** y seguí.
- **No veo Agregar a la lista ni Asignar**: hace falta el permiso para gestionar turnos en esta
  sede.
