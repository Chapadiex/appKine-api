---
id: asistente-de-datos
titulo: Asistente de datos
grupo: Inteligencia artificial
rutas: ["/asistente"]
permisos: [asistente:use]
funcionIa: ASISTENTE
relacionadas: [reportes, recepcion-del-dia, asistencia, consultar-biblioteca]
palabras: [preguntar datos, chat, preguntar por los libros, bibliografía en el asistente, quién viene hoy, cuánto se facturó, vino el paciente, turnos cancelados, consulta en lenguaje natural, inteligencia artificial, registrar pago, cargar asistencia, dar turno, agendar turno, cómo lo resolví, telegram, bot, audio, vincular telegram, cargar por telegram]
---

## Para qué sirve

Es una charla para preguntar en tus palabras sobre los datos disponibles en la sede en la que
estás: si una persona vino o tiene la sesión cargada, quiénes vienen un día, qué cobertura tiene un
paciente, cuánto se facturó, cómo se usa una pantalla, qué dice la bibliografía del centro sobre un tema, o una
pregunta abierta que cruce varios datos.
También podés contarle algo que pasó, como «Juan pagó 15.000 en efectivo», y te prepara el registro.

> [!importante]
> Responde con tus permisos: lo que no ves en pantalla, no lo ves acá. **En la charla no graba nada
> sin que confirmes**: antes te muestra una tarjeta con lo que entendió. Por Telegram es distinto:
> carga directo (ver **Cargar por Telegram**). La charla no se guarda: se pierde al salir o al
> cambiar de sede.

Para consultar otra sede, primero elegila en el selector de contexto y hacé la pregunta allí.
El sistema verifica tus permisos en esa sede. Pedir otra sede en el texto del chat no cambia
el contexto ni amplía el acceso.

Para responderte, el asistente le manda los datos que lee a un servicio de inteligencia artificial
externo, el que eligió tu centro.

## Tareas

### Hacer una pregunta

![El asistente de datos, con las preguntas de ejemplo, el campo de la pregunta y el botón Preguntar marcados](captura:asistente-de-datos/preguntar)

1. Entrá a :icono[chispa]: **Inteligencia artificial → Asistente de datos**. Si no sabés por dónde
   empezar, tocá una pregunta de ejemplo, como **¿Quiénes vienen hoy?**
2. O escribí la tuya en el campo de abajo.
3. Apretá Enter o tocá :icono[flecha-derecha]: (**Enviar pregunta**).

Si tu centro tiene el dictado activado, tocá :icono[microfono]: para dictar la pregunta y
:icono[detener]: para terminar. El micrófono aparece si además tenés el permiso para dictar, hay
una sede elegida y el navegador puede grabar (el sitio abierto con HTTPS).

### Preguntar desde cualquier pantalla

1. Tocá el botón redondo **Asistente**, abajo a la izquierda. Se abre la misma charla en un panel,
   sin salir de lo que estabas haciendo.
2. Preguntá como en la pantalla del asistente. Si cerrás el panel con **Cerrar**, la charla queda;
   **+ Nueva charla** empieza otra.

El botón se puede arrastrar a cualquier lugar. Cuando llega una respuesta con el panel cerrado, el
borde late. Para esconderlo, tocá la **×** chica que tiene al lado; vuelve con :icono[chispa]:
**Asistente**, al pie del menú, que lo muestra y lo oculta. La elección queda en ese navegador.

### Preguntar por la bibliografía del centro

Si tu centro tiene la bibliografía prendida y tenés el permiso para consultarla, el asistente
también busca en los libros cargados.

1. Escribí la pregunta como siempre, por ejemplo «¿Qué dice la bibliografía sobre la lumbalgia
   crónica?» o «Juan tiene lumbalgia, ¿qué ejercicios describen los libros?».
2. La respuesta sale **solo** de los libros del centro y nombra el libro y las páginas. Debajo,
   **Fuentes (N)** muestra cada pasaje usado. Podés pedirle que lo resuma o que lo explique.
3. Si los libros no lo tratan, te dice **«No encontré eso en la bibliografía del centro, así que no
   te lo puedo responder.»** y no completa con lo que sabe por su cuenta. Si el centro todavía no
   cargó libros, también lo avisa.

> [!importante]
> Lo que dicen los libros es orientativo y no es una indicación para un paciente: eso lo decide el
> profesional.

### Revisar la respuesta

- Si hay varias personas con ese nombre, elegí la correcta en los botones que aparecen.
- **Ver cómo lo resolví** muestra qué datos buscó el asistente para armar la respuesta.
- **Ver los datos** despliega la tabla con la que se armó la respuesta.
- **Ver la consulta** aparece cuando la respuesta salió de una consulta a los datos y la muestra.
- Los botones del pie de la respuesta dicen adónde llevan, por ejemplo **Abrir la ficha del
  paciente** o **Abrir la caja**. Si preguntaste cómo se usa una pantalla, **Leer la ficha
  completa** abre la ayuda de esa pantalla.

Para empezar otra conversación, tocá **Nueva charla** arriba a la derecha.

### Registrar algo con el asistente

1. Contale lo que pasó o lo que querés cargar, por ejemplo «vinieron todos menos María», «Juan
   pagó 15.000 en efectivo» o «agendale a Juan kinesiología el martes a las 10 con Laura».
2. Revisá la tarjeta que aparece y completá lo que falte. Según lo que cargues, pide por ejemplo
   **Clase** y quién estuvo **Presente** o **Ausente**; **Monto** y **Medio de pago**;
   **Servicio**, **Profesional**, **Día** y **Hora** de un turno nuevo, donde la hora solo ofrece
   los horarios libres; o **Turno**, **Servicio (atención sin turno)**, **Caso clínico** y **Nota
   de cierre**. En una atención, si dejás marcado **Cerrar la atención al confirmar**, la atención
   se cierra al grabar.
3. Tocá **Confirmar** para grabarlo, o **Descartar** si no es lo que querías. Hasta que confirmás,
   no queda nada registrado.

### Cargar por Telegram

Si el centro conectó un bot de Telegram, arriba de la charla aparece la franja **Telegram**.

1. Tocá **Vincular mi Telegram**. Aparece un código como `/vincular 482913`.
2. Abrí el bot del centro en Telegram (el enlace de la franja) y mandale ese mensaje tal cual. El
   código dura 15 minutos y sirve una sola vez.
3. La franja pasa a **Vinculado**. Desde ahí, mandale al bot un audio o un mensaje contando lo que
   hiciste, por ejemplo «Juan Strudel: movilidad de hombro, dolor 4 de 10».

> [!importante]
> Por Telegram **no hay tarjeta para revisar**: si el asistente entiende de quién se trata y no hay
> nada que lo bloquee ni para elegir, lo carga con tu cuenta en la sede vinculada y te contesta
> qué cargó, con el enlace. Si hay dudas sobre el paciente, te pregunta con botones; si hay algo
> que no puede decidir solo, te lo dice y no carga nada.

Para dejar de cargar desde ese Telegram, tocá **Desvincular**.

## Problemas comunes

- **«No encontré eso en la bibliografía del centro, así que no te lo puedo responder.»**: los libros
  cargados no lo tratan. Probá con otras palabras o pedí que se cargue bibliografía.
- **Pregunté por un tema de los libros y no los buscó**: la bibliografía puede estar apagada en el
  centro o te falta el permiso para consultarla.
- **El bot dice que no conoce tu cuenta**: todavía no te vinculaste, o el código venció. Pedí otro
  con **Otro código**.
- **No veo la franja Telegram**: el centro no conectó un bot. Lo conecta quien administra el centro
  en Configuración → Inteligencia artificial, pestaña **Telegram**. Si ahí dice que la carga por
  Telegram la prende quien administra la instalación de AKINE, el centro no la puede prender.
- **«El asistente no está habilitado en este entorno.»**: la función no está disponible. Avisá a
  quien administra el centro.
- **«El asistente no está disponible en este momento.»**: probá de nuevo en unos segundos.
- **«No tenés permiso para usar el asistente.»**: pedí el permiso a quien administra el centro.
- **La respuesta no trae un dato que sé que existe**: puede ser de otra sede o de algo que tus
  permisos no te dejan ver. Cambiá de sede o preguntá a quien administra.
- **Pregunté por «mis pacientes» y me contestó con pacientes de otro profesional**: es así a
  propósito. El asistente contesta sobre toda la sede, no sobre tu agenda: si preguntás «mis
  pacientes con TENS» te lista los de la sede y te dice de qué profesional es cada uno.
- **«La propuesta venció sin confirmarse.»**: pasó un rato sin confirmarla y no se grabó nada.
  Volvé a pedirlo.
- **No veo la pantalla en el menú**: el centro puede tener apagado el asistente en Configuración →
  Inteligencia artificial.
