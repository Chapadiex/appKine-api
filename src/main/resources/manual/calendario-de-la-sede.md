---
id: calendario-de-la-sede
titulo: Calendario de la sede
grupo: Espacios y horarios
rutas: ["/horarios/calendario", "/horarios/calendario/horario", "/horarios/calendario/feriados", "/horarios/calendario/cierres", "/horarios/excepciones"]
permisos: [colaborador:read]
relacionadas: [horarios-de-profesionales, agenda, sedes, recepcion-del-dia]
palabras: [horario general, horario de la sede, feriados, política de feriados, sede cerrada, sobreturnos]
---

## Para qué sirve

Define cuándo **está abierta la sede** y sus excepciones. Tiene tres pestañas:

- **Resumen y política**: el horario configurado, si la sede cierra los feriados y cuántos
  sobreturnos admite.
- **Horario general**: los días y horas en que la sede abre.
- **Feriados**: los feriados del calendario nacional que caen en un período.

> [!importante]
> El **horario general limita la agenda**: no se ofrece ni se reserva ningún turno fuera de él,
> aunque el profesional tenga horario cargado. Sin horario general no se limita nada.

## Tareas

### Configurar el horario general de la sede

![La sección Horario general de la sede, con los modelos de horario y el botón Guardar el horario marcados](captura:calendario-de-la-sede/horario-general)

1. Entrá a :icono[horarios]: **Espacios y horarios → Calendario de la sede** y abrí la pestaña
   **Horario general**. Si todavía no hay horario, en **Resumen y política** también está
   **Configurar el horario**.
2. En **Empezá desde un modelo**, elegí uno o marcá día por día cuáles abren. Podés sumar **+ Corte
   al mediodía** o **+ Otra franja**, y **Copiar el lunes a los días abiertos**.
3. Tocá **Guardar el horario**.

Guardar reemplaza el horario entero. Si cerrás todos los días y guardás, el horario se borra.

Si algún profesional queda con franjas afuera, aparece un aviso antes de guardar. Elegí
**Recortarlas al nuevo horario**, **Guardar sin recortar y ajustar a mano** o **Cancelar**. Si el
cambio deja turnos afuera, el aviso trae **Ir a la agenda** para revisarlos.

### Decidir si la sede cierra los feriados

1. En la pestaña **Resumen y política**, buscá **Política de la sede**.
2. Marcá o desmarcá **La sede cierra los feriados de su calendario**.
3. Tocá **Guardar la politica**.

Con la casilla marcada, los feriados se descuentan del horario de todos los profesionales. Vale
para todos los feriados del calendario, también los que ya pasaron.

### Decidir cuántos sobreturnos admite la sede

1. En la pestaña **Resumen y política**, buscá **Sobreturnos**.
2. En **Cuántos sobreturnos admite un mismo horario**, elegí **Sin tope**, **Hasta una cantidad por
   horario** (y completá la **Cantidad por horario**) o **No admitir sobreturnos**.
3. Tocá **Guardar**.

Vale para los sobreturnos nuevos; los que ya están dados no cambian. Cuando un horario llega al
tope, la agenda deja de ofrecer **Crear sobreturno** para ese horario.

### Ver los feriados de un período

1. Abrí la pestaña **Feriados**.
2. Completá **Desde** y **Hasta (exclusivo)** y tocá **Consultar**.

Si la sede no cierra los feriados, la lista es sólo informativa.

## Problemas comunes

- **«La sede no declaro horario general.»**: no significa que esté cerrada; significa que la
  agenda no tiene límite de sede. Configuralo en **Horario general**.
- **No aparecen turnos en un horario que el profesional tiene cargado**: puede estar fuera del
  horario general de la sede o en un feriado que la sede cierra. Revisá el horario general y la
  política de feriados.
- **El feriado no aparece en la lista**: un feriado que cae justo en la fecha **Hasta** no se
  incluye.
- **No veo los botones para guardar**: para el horario general y los feriados hace falta el permiso
  para administrar sedes. Para los sobreturnos, el permiso para cargar horarios de toda la sede (el
  que sirve solo para tu agenda no alcanza).
