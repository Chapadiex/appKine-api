# AKINE — Carga por Telegram

> **12/12/2026:** los interruptores de servidor que este documento menciona (`akine.asistente.enabled`,
> `akine.asistente.acciones.enabled`, `akine.evolucion.*enabled`, `akine.biblioteca.consulta.enabled`) ya no
> existen: esas funciones las gobiernan el centro y los permisos. Ver `AKINE-ia-activable.md`.

> 26/11/2026 · contrato 0.197.0 · migración `V51` · rama `akine-telegram`

## 1. Qué es

Otra forma de cargar información: el profesional le manda al bot de Telegram de su centro un audio
o un mensaje («Juan Strudel: movilidad de hombro y electro, dolor 4 de 10») y queda cargado en
AKINE con su cuenta. Es el asistente de siempre con otra entrada, no un camino de escritura nuevo.

## 2. Por qué Telegram y no WhatsApp

WhatsApp no tiene API oficial para leer grupos ni chats personales; las librerías no oficiales
violan sus términos y bloquean el número. La API oficial (Cloud API de Meta) exige número de
empresa verificado, plantillas y cobra por conversación. La Bot API de Telegram es oficial,
gratis, y cada centro crea su bot en minutos.

## 3. Cómo se usa

1. **El centro crea su bot** en Telegram con @BotFather (`/newbot`) y le desactiva el modo
   privado (`/setprivacy` → Disable) si lo va a usar en un grupo.
2. **El ORG_ADMIN pega el token** en Organización → Inteligencia artificial → Telegram
   (`PUT /organizations/{orgId}/telegram`). Se valida con `getMe` y se guarda cifrado.
3. **Cada profesional se vincula** desde Asistente de datos → Telegram: pide un código de seis
   dígitos (15 minutos, un uso) y se lo manda al bot como `/vincular 123456`.
4. **Manda audios o mensajes**, en privado o en el grupo del centro.

## 4. Qué pasa con cada mensaje

`SondeoDeTelegram` → `MensajesDeTelegram`:

1. Sólo se atiende a usuarios vinculados. En un grupo, a quien no lo está no se le contesta.
2. Se resuelve la membership de la cuenta en la sede vinculada, igual que `TenantContextFilter`
   (sin acceso → aviso; suscripción suspendida → no carga) y se publica el contexto de tenant en
   el hilo, porque los servicios de los módulos lo leen de ahí.
3. La nota de voz pasa por `DictadoService.transcribir` (Whisper local, `dictado:use`).
4. El texto entra a `AsistenteService.consultar` con la ruta `telegram`, que le agrega al agente
   una línea de contexto: si nombran al paciente sólo por el nombre, buscarlo primero entre los
   turnos de hoy de quien escribe y después entre sus atendidos.
5. **Nada se graba sin confirmar** (10/12/2026; antes se confirmaba solo). Lo que el asistente
   propone llega como resumen en texto (`ResumenParaTelegram`: paciente, monto y medio, turno,
   tratamientos, nota, si cierra la sesión, datos del alta o del cambio) con los botones
   **Confirmar** y **Descartar**. Vale para todos los tipos de acción.
   - Un turno nuevo (11/12/2026, AKINE-asistente-acciones §6.7) se resume como «Servicio /
     Profesional / Día … a las HH:mm / <Paciente> recibe el aviso por mail» y pregunta «¿Lo
     reservo?». Si el horario pedido está ocupado el bot no ofrece confirmar: «A las 10:00 Laura
     Gómez ya tiene un turno. Ese día tiene libre: 09:00, 11:30… Mandá el mensaje de nuevo con el
     horario, o reservalo desde AKINE.»; si faltó decir con quién y hay varios libres: «… lo pueden
     atender Laura Gómez y Martín Ruiz. Mandá el mensaje de nuevo diciendo con quién.»
   - Solo quien mandó el mensaje puede tocarlos (misma cuenta y misma sede); a otro del grupo
     Telegram le muestra «Solo quien mandó el mensaje puede confirmarlo».
   - Al tocar uno, el mensaje se edita: quedan el resumen y el resultado («✅ …» con el enlace,
     «✖️ Descartado», «⌛ Venció») y desaparecen los botones. Dos toques seguidos no confirman dos
     veces: la propuesta sale de la memoria antes de confirmar, y la tabla la toma una sola vez.
   - Si el módulo la rechaza (caja cerrada, deuda ya saldada) o algo falla, los botones vuelven:
     resuelto el problema, se puede confirmar de nuevo.
   - No se ofrece para confirmar lo que tiene bloqueos o algo para elegir (varios turnos, varios
     casos, falta el monto o el medio de pago, caja cerrada para efectivo, alta sin nombre y
     apellido, posible duplicado): el bot lo dice y pide mandar el mensaje de nuevo con el dato.
     En Telegram no se edita la tarjeta.
   - Los tratamientos no reconocidos se sacan de la tarjeta y el resumen los nombra; lo dicho
     queda completo en la nota de cierre, que es la frase entera.
   - La propuesta se recuerda en memoria hasta que vence (`akine.asistente.acciones.vigencia-minutos`,
     15 por defecto): la tabla guarda solo ids y confirmar pide la tarjeta. Si otra instancia toma
     el bot o la API se reinicia, el botón responde «ya no está vigente: mandá el mensaje de nuevo».
6. **Señal de vida** (11/12/2026). Apenas el sondeo trae una tanda, el bot contesta a cada mensaje que
   va a atender «⏳ Leyendo tu mensaje…» (o «🎙️ Escuchando el audio…») y muestra «escribiendo…», antes
   de procesar el primero: el procesamiento es de a uno (~10 s con el agente) y el segundo mensaje no
   espera callado. Ese mismo mensaje se edita con cada paso real del asistente (`PasosDeLaConsulta`,
   los mismos que muestra la pantalla; como mucho uno cada 1,5 s) y termina convertido en la
   respuesta, con sus botones si es una propuesta. En el chat queda una pregunta y una respuesta. Si
   no se puede editar, la respuesta va como mensaje nuevo.
7. **Memoria de la charla** (11/12/2026). Como la pantalla, el asistente recibe las últimas 5
   preguntas con el texto respondido y las personas nombradas (`MemoriaDeTelegram`, mismos topes que
   `TurnoPrevioRequest`), así «¿y cuánto debe?» se entiende. Vive en memoria por cuenta y chat, se
   olvida tras 30 minutos sin mensajes, con `/nueva` o al reiniciar la API; nada va a la base. Los
   mensajes de progreso no entran.
8. Si el agente no sabe de qué persona se habla, el bot pregunta con botones. El texto se
   recuerda en memoria 15 minutos; sólo quien mandó el mensaje puede elegir.

La confirmación revalida todo por el camino normal de cada módulo, con los permisos de la cuenta,
y queda auditada, igual que en la pantalla.

## 5. Decisiones

- **Polling, no webhook.** No necesita URL pública ni HTTPS: anda igual en una PC que en el
  despliegue. Con dos instancias, `telegram_bot.tomado_hasta` es un alquiler: una sola sondea cada
  bot (Telegram responde 409 a dos `getUpdates` cruzados).
- **A lo sumo una vez.** El offset avanza antes de procesar cada mensaje: si el proceso cae a
  mitad de una carga, el mensaje se pierde y la persona lo reenvía, pero nunca se carga dos veces
  una atención.
- **Token cifrado** con AES-256-GCM; la clave es `AKINE_TELEGRAM_CLAVE` o, si falta, se deriva de
  `AKINE_JWT_SECRET`. Nunca vuelve por la API. Un token que no se descifra cuenta como bot sin
  token.
- **Nada del mensaje se guarda**: ni audio, ni texto, ni transcripción. La auditoría es la de las
  acciones del asistente (tipo e ids) más `TELEGRAM_BOT_CONECTADO/DESCONECTADO` y
  `TELEGRAM_VINCULADO/DESVINCULADO`.
- **El código lleva la sede**: pedirlo desde otra sede no mueve la carga hasta usarlo.
- **Un usuario de Telegram, una cuenta por centro**: vincularlo a otra cuenta suelta la anterior.
- **Permisos:** conectar el bot, `tenant:update`; vincularse, `asistente:acciones` en la sede. El
  controller exige el adicional de IA contratado, como el dictado.

## 6. Interruptores

`akine.telegram.enabled` (apagado por defecto: la API responde 409 `telegram-deshabilitado` y no
se sondea nada). Para que cargue hacen falta además `akine.asistente.enabled`,
`akine.asistente.acciones.enabled`, la IA prendida en el centro y, para audios,
`akine.dictado.enabled`.

## 7. Límites conocidos

- Un solo hilo de sondeo para todos los centros: con muchos mensajes simultáneos se encolan
  (~10 s por mensaje con el agente). Paralelizar por bot es el paso siguiente si hace falta.
- No hay «deshacer» desde Telegram: una atención cerrada se corrige con la enmienda, desde el
  enlace que manda el bot.
- Telegram ve el contenido de los mensajes (los bots no tienen cifrado de punta a punta): entra en
  el consentimiento de IA del centro.
- Las aclaraciones y las propuestas con botones viven en memoria de la instancia: si otra
  instancia toma el bot, el botón responde «mandá el mensaje de nuevo».
