---
id: atencion
titulo: Atención clínica
grupo: Atención
rutas: ["/atencion/turnos/:turnoId", "/atencion/sesiones/:sesionId", "/atencion/sesiones/:sesionId/enmienda", "/atencion/sesiones/:sesionId/versiones"]
permisos: [sesion:register]
servicio: KINESIOLOGIA
relacionadas: [agenda, recepcion-del-dia, atender-sin-turno, historias-clinicas, caso-clinico, practicas-de-la-sede, glosario]
palabras: [sesión, atender, guardar, quitar tratamiento, papelera, diagnóstico, crear diagnóstico, seguir con el caso, registrar sesión, evolución, dolor, cerrar atención, nota de cierre, enmienda, dictado, tratamiento aplicado, técnica, qué se cobra, se hizo, se cobra]
---

## Para qué sirve

Es donde el profesional **registra la sesión**: lo que evaluó, lo que midió, el tratamiento que
aplicó, sus notas y el cierre. Se llega desde el turno o desde las sesiones de la historia clínica.

> [!importante]
> **Turno no es sesión.** El turno es la reserva en la agenda; la **sesión** es la atención que
> realmente ocurrió, y es lo que se registra acá. Marcar al paciente como llegado en recepción no
> crea la sesión.

El turno es de una **práctica** (por ejemplo «Sesión de kinesiología») y esa práctica es lo que se
cobra. Lo que hacés en la sesión lo registrás como **técnicas** en el tratamiento aplicado: quedan
en la historia clínica y no cambian el cobro.

## Tareas

### Iniciar la atención de un turno

![El panel del turno con el botón Iniciar atención marcado](captura:atencion/iniciar-atencion)

1. En :icono[operacion]: **Agenda** o en su pestaña **Recepción**, abrí el turno del paciente.
2. Tocá **Iniciar atención** (o **Abrir la atención** si ya estaba empezada).
3. Si el paciente tiene casos clínicos activos, la pantalla pregunta **¿Seguimos con este caso?**
   (o **¿Con qué caso seguimos?** si hay varios). Cada tarjeta muestra el número del caso, la fecha
   en que se abrió y su diagnóstico: elegí con cuál seguir, **Nuevo diagnóstico** si es otro
   problema, o **Sin caso**.
4. Si no tiene ninguno, pregunta **¿Querés crear un diagnóstico?**. Tocá **Sí, crear diagnóstico**,
   buscá el diagnóstico en la lista y, si no está, elegí **Agregar «…»** para sumarlo al catálogo
   del centro. Si la atención no exige un caso, también podés tocar **Seguir sin diagnóstico**.
5. Tocá **Iniciar atención** (o **Crear diagnóstico e iniciar**).

El caso se elige al iniciar; si ya hay un caso activo de la misma práctica, podés cerrarlo y
empezar con el nuevo o mantener los dos.

Sin el permiso para escribir en la historia no se ofrece crear un diagnóstico: si no hay un caso
activo para elegir, la atención arranca directo, sin preguntar.

Iniciar la atención también registra la llegada en la recepción: si nadie la marcó en el
mostrador, queda registrada a la hora en que empezaste, y si el paciente estaba en la sala de
espera, sale de ella. Si el centro cobra antes de atender y todavía no se cobró, la atención
arranca igual y la pantalla avisa **Falta cobrar**, con el importe si se conoce: el cobro se hace
en la recepción.

La atención se ve entera en una sola pantalla: arriba la **Evaluación** y el **Tratamiento
aplicado**; abajo el **Examen físico**, las **Notas** y el **Cierre**. En la fila del título están el
caso con su diagnóstico, el selector **Sesión rápida** o **Evaluación completa**, **Guardar** y
**Cerrar ▸**.

### Cargar la evaluación

![La evaluación con el dolor, la evolución y el botón Guardar de arriba marcados](captura:atencion/evaluacion)

1. En **Evaluación**, elegí el **Dolor (EVA, escala 0 a 10)**. Tocá de nuevo el mismo número para
   dejarlo sin cargar.
2. Marcá la **Zona**, el **Lado** y la **Evolución** (**Mejor**, **Igual**, **Peor** o **Sin
   referencia**).
3. Si querés, escribí el **Objetivo de esta sesión**.
4. Tocá **Guardar**, arriba a la derecha: guarda la evaluación y las notas.

Ningún campo es obligatorio: un seguimiento normal se carga con el dolor y la evolución. **Sesión
rápida** y **Evaluación completa** sólo cambian cuánto ves; pasar de una a otra no borra nada.
«Sin referencia» es para la primera sesión, cuando no hay con qué comparar.

### Dictar la evaluación por voz

1. En **Evaluación**, tocá el micrófono rojo :icono[microfono]: a la derecha del título.
2. Decí el dolor, la zona, el lado, la evolución o el objetivo.
3. Tocá de nuevo el micrófono :icono[detener]: para terminar (Escape descarta).
4. Revisá lo dictado, dejá tildado lo que querés usar y tocá **Aplicar a la evaluación**.
5. Tocá **Guardar**.

Aplicar sólo completa los campos: no guarda nada hasta que tocás **Guardar**. El micrófono aparece
si tenés el permiso para dictar, elegiste la sede y tu navegador puede grabar audio. Si el dictado
está apagado, deja de ofrecerse. Para repartir lo dictado en los campos usa el servicio de
inteligencia artificial del plan del centro: si no está disponible, avisá a quien administra el
centro.

### Registrar mediciones y técnicas aplicadas

1. En **Examen físico**, elegí la **Medida**, el **Lado** (sin lado, izquierda o derecha) y el
   valor, y tocá :icono[agregar]: (o Enter en el valor). Al lado ves lo que dio **La vez pasada**.
2. En **Tratamiento aplicado**, elegí la **Técnica** (masoterapia, TENS, ultrasonido…), la zona,
   el lado y los minutos, y tocá :icono[agregar]:. **Más datos** suma espacio, parámetros
   (**Agregar un parámetro**) y una observación. Podés cargar todas las técnicas que hiciste.
3. Para sacar una medición o una técnica cargada por error, tocá :icono[papelera]: en su fila.

Las tablas muestran tres filas; si hay más, se desplazan por dentro.

> [!importante]
> Las técnicas **no se cobran**: cargar una, dos o cinco no cambia lo que paga el paciente ni la
> obra social. Se cobra la práctica del turno.

Registrar un tratamiento no mueve el plan de tratamiento: lo planificado no es lo realizado.

### Cerrar la atención

![El cierre debajo de las notas, con la asistencia y el botón Cerrar la atención marcados](captura:atencion/cerrar-atencion)

1. Tocá **Cerrar ▸** o bajá hasta el **Cierre**, debajo de las notas.
2. En **Asistencia**, elegí **Vino a la sesión** o **No vino**.
3. Si vino, las **Notas** son la nota de cierre: tienen que decir qué se hizo en la sesión.
4. Tocá :icono[candado]: **Cerrar la atención**.
5. Si vino, se abre el panel **Cerrar la atención** con lo opcional: **Tolerancia**, **Próxima
   conducta**, **Respuesta al tratamiento** e **Indicaciones**. Podés tocar el micrófono de
   **Dictar el cierre** para cargarlos de viva voz.
6. Revisá los dos bloques del panel: **Se hizo** lista las técnicas que registraste, y **Se
   cobra** muestra la práctica del turno con su arancel, lo que paga la obra social y el coseguro.
7. Tocá **Confirmar el cierre**. **Volver** te deja seguir con la atención.

Si la práctica que se cobra no es la que corresponde (se reservó una sesión y se hizo una
evaluación), pedile a la recepción que la cambie **antes** de cerrar: con la atención cerrada, la
práctica ya no se cambia.

Las **Notas** se guardan solas después de un momento sin escribir, o con **Guardar**.

> [!importante]
> Cerrar le da a la sesión su número dentro de la historia clínica y la deja sin poder editarse. Una
> sesión cerrada sólo se corrige con una enmienda. **Cerrar no cobra nada**: genera la deuda de la
> práctica del turno, y el cobro se registra aparte.

### Adjuntar el documento de la obra social

Si el paciente te entrega la orden, la autorización, un bono o la planilla de asistencia, la
podés adjuntar sin salir de la atención.

1. Al final de la pantalla, debajo de las notas y del cierre, buscá **Documento de la obra social**.
2. Elegí el tipo y tocá **Elegir archivo** o **Sacar foto**.
3. Tocá **Adjuntar**.

Queda pegado a esta sesión y aparece también en los documentos del paciente. No forma parte de
la historia clínica.

### Corregir una atención cerrada (enmienda)

1. Abrí la atención cerrada y tocá :icono[documento]: (**Enmendar**) en la fila del título. Al
   pasar el mouse dice hasta cuándo se puede enmendar.
   Tenés 30 días desde el cierre, salvo que la organización haya cambiado el plazo en **Política de
   enmienda**.
2. En el panel **Enmendar la atención**, escribí el **Motivo de la enmienda** y corregí la
   evaluación, la nota o lo opcional del cierre.
3. Tocá **Guardar la enmienda**.

Las técnicas y las mediciones no cambian con una enmienda, ni la asistencia, los números de
sesión, la práctica, el profesional o las fechas. Cada enmienda crea una versión nueva y ninguna anterior se
borra: las ves con :icono[capas]: (**Versiones**), en la misma fila. Enmendar no vuelve a cobrar ni
consume autorizaciones.

### Programar la próxima sesión

1. En la atención cerrada, tocá :icono[calendario]: (**Programar próxima sesión**) en la fila del
   título.
2. Se abre **Nuevo turno** con el paciente y la práctica ya cargados: elegí el horario y tocá
   **Confirmar turno**.

El botón sólo aparece si tenés el permiso para gestionar turnos.

### Atender a los participantes de una clase

1. En el detalle de la clase, tocá **Atención clínica**. Aparece si podés registrar sesiones y ver
   las inscripciones.
2. Se atiende a quien estuvo: primero hay que tomar lista.
3. Para derivar a alguien, abrí el menú :icono[mas]: de su fila y tocá **Derivar a un caso**. Elegí el
   **Caso clínico destino** y tocá **Derivar al caso**.
4. Tocá **Iniciar atención** en su fila, o **Iniciar para todos** para abrir las que faltan.

Cada participante tiene su propia atención, que se carga y se cierra por separado. Derivar no es
atender. Para derivar hace falta el permiso para escribir en la historia, y que la persona sea
paciente y tenga un caso activo.

## Qué significa cada estado

- **En curso** (o **Borrador**): la atención está abierta y se puede escribir.
- **Cerrada**: terminó, tiene su número de sesión y ya no se edita; sólo se enmienda.
- **Primera sesión**: no hay una sesión anterior del paciente con qué comparar.

## Problemas comunes

- **«Otra pestaña guardó antes que vos»**: la misma atención se guardó desde otro lado. Tu texto
  sigue en pantalla: tocá **Releer y comparar**, copiá lo que falte y tocá **Ya lo revisé**.
- **«La atención ya estaba cerrada»**: alguien la cerró antes. Para corregirla, enmendala.
- **Pide un caso y no hay ninguno**: tocá **Sí, crear diagnóstico** y cargalo ahí mismo; la
  atención empieza dentro del caso nuevo.
- **El diagnóstico que busco no está en la lista**: escribilo y elegí **Agregar «…»**. Queda en el
  catálogo del centro para la próxima vez.
- **No deja cerrar porque falta el precio**: la práctica del turno no tiene arancel. Se carga en
  **Coberturas → Aranceles y coseguro**; pedíselo a quien administra las coberturas.
- **Busco una técnica en el tratamiento aplicado y no está**: si el centro la usa y no figura,
  se da de alta como técnica propia en el catálogo clínico, pestaña **Técnicas**.
- **No puedo escribir en esta atención**: es de otro profesional; sólo quien la atiende y el
  administrador del centro pueden escribir en ella. Si la carga el administrador, la atención
  sigue a nombre del profesional del turno.
- **No deja cerrar con el paciente presente**: las **Notas** están vacías. Escribí qué se hizo en
  la sesión: es lo que queda como nota de cierre.
