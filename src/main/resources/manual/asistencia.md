---
id: asistencia
titulo: Asistencia a clases
grupo: Actividades
rutas: ["/asistencia", "/asistencia/:claseId"]
permisos: [inscripcion:read]
servicio: ACTIVIDADES
relacionadas: [clases, productos-de-pack, cuenta-corriente, honorarios]
palabras: [tomar lista, presentes, ausentes, asistencia, iniciar clase, cerrar clase, llegó tarde, corregir asistencia, pase de clases]
---

## Para qué sirve

Es la lista de las clases de un día para **tomar lista**. Elegís la clase, la iniciás, marcás
quién vino y la cerrás.

Marcar a alguien presente registra que estuvo en la clase: **no abre una atención clínica**. Si
la persona tiene un pase, la asistencia le descuenta un crédito; si la actividad se cobra por
clase, genera la deuda de esa clase.

## Tareas

### Elegir la clase del día

1. Entrá a :icono[actividades]: **Actividades → Asistencia**.
2. Si no es hoy, cambiá la fecha. Va en la zona horaria de la sede.
3. Buscá la clase en la tabla (o escribí en **Buscar...**) y tocá **Tomar asistencia**.

También llegás desde el detalle de una clase, con el botón **Tomar asistencia**.

### Iniciar la clase

![La banda de la clase con sus contadores y el botón Iniciar clase marcado](captura:asistencia/iniciar-clase)

1. Abrí la clase con **Tomar asistencia**.
2. Tocá **Iniciar clase**.

La lista se toma con la clase en curso: mientras esté **Programada** no se puede marcar a nadie.
Arriba se ven los contadores de la clase: **Presentes**, **Ausentes**, **Sin resolver**,
**Lugares** y **En espera**.

### Tomar lista

![La tabla Participantes, con el botón para marcar a todos, las opciones de una fila y Guardar asistencia marcados](captura:asistencia/tomar-lista)

1. Con la clase **En curso**, mirá la tabla **Participantes**.
2. Si vino casi todo el grupo, tocá **Marcar presentes a los sin marcar**.
3. En la columna **Marcar** de cada fila, elegí **Presente**, **Llego tarde** o **Ausente**.
4. Tocá **Guardar asistencia**. Si te equivocaste antes de guardar, tocá **Descartar cambios**.

Al lado de los botones se ve cuántos cambios hay **sin guardar**. Al guardar aparece el aviso
**Asistencia guardada**. Si algo necesita que lo mires, abajo de la clase aparece **Para revisar**:
quién no se pudo guardar (queda marcado para reintentar) y las **Deudas de la clase** con algún
aviso.

### Cerrar la clase

1. Guardá o descartá los cambios pendientes.
2. Tocá **Cerrar clase**.

Al cerrar, quienes tenían lugar y nadie marcó quedan **ausentes**.

### Corregir una asistencia

1. Abrí la clase **Realizada** desde **Asistencia**.
2. Cambiá la marca de la persona.
3. Tocá **Guardar asistencia**.

La corrección queda registrada con el motivo «Corregida desde la asistencia de la clase». El
resultado anterior no se pierde: la columna **Corregida** dice cuántas veces se cambió, y el
:icono[horarios]: de esa celda abre el **Historial** de la persona con cada registro y cada
corrección (P presente, T tarde, A ausente).

## Qué significa cada estado

- **Programada**: todavía no se inició. Hay que tocar **Iniciar clase** para tomar lista.
- **En curso**: se está tomando lista.
- **Realizada**: la clase cerró. Se puede corregir una asistencia.
- **Cancelada**: la clase se suspendió y no tuvo asistentes.
- **Sin marcar**: a esa persona todavía no se le registró asistencia.
- **Sin lugar en la clase**: la inscripción está cancelada o en lista de espera; no se marca.

## Problemas comunes

- **«Faltan motivos de corrección»**: cambiar una asistencia ya registrada es una corrección y
  necesita un motivo. Volvé a guardar; si sigue, recargá la pantalla.
- **«No tiene un pase vigente con créditos para esta clase»**: la asistencia quedó registrada
  igual, pero no se consumió nada. Hay que venderle un pase desde **Pacientes**.
- **«La actividad no tiene precio vigente el día de la clase»**: no se generó deuda. La
  asistencia quedó registrada igual.
- **«La clase no tiene inscriptos»**: se inscribe desde el detalle de la clase, en **Clases**.
- **No puedo ver otra página de participantes**: guardá o descartá los cambios primero.
- **No veo Iniciar clase o no puedo marcar la asistencia**: iniciar pide el permiso para
  gestionar clases y marcar, el de registrar asistencia. Pedíselos a quien administra el centro.
- **No veo Cerrar clase**: cerrar pide permiso para gestionar la clase, la asistencia y las
  inscripciones. Pedíselo a quien administra el centro.
