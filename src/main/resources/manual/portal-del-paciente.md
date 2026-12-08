---
id: portal-del-paciente
titulo: Portal del paciente
grupo: Configuración
rutas: ["/organizacion/portal"]
permisos: [tenant:update]
relacionadas: [organizacion, ficha-de-la-persona, padron, agenda, practicas-de-la-sede]
palabras: [portal, paciente, app, aplicación, celular, teléfono, autogestión, reservar, cancelar, invitar, acceso, pwa]
---

## Para qué sirve

El portal es una aplicación para tus pacientes: la instalan en el teléfono y desde ahí ven sus
turnos, **reservan** y **cancelan** los propios, siguen cómo va su tratamiento y ven sus clases y
pases. Desde esta pantalla decidís si tu centro lo usa y con qué reglas.

El paciente entra con su correo y una contraseña que crea al aceptar la invitación. Para aceptar le
pedimos su **número de documento**, que tiene que coincidir con el que cargó el centro: así un
correo mal escrito no le da acceso a otra persona.

En el portal **no se ve nada clínico**: ni diagnóstico, ni notas, ni evolución. Del tratamiento se
ve cuántas sesiones se hicieron de cuántas y el próximo turno.

## Tareas

La pantalla tiene tres tarjetas: **Acceso**, **Reglas para reservar** y **Pacientes que ya
tenés**.

### Prender el portal

1. Entrá a **Configuración → Portal del paciente**.
2. En la tarjeta **Acceso**, prendé **Portal habilitado**. La marca de la tarjeta pasa de
   **Apagado** a **Habilitado**.
3. Elegí si prendés **Invitar al dar de alta**. Si está prendido, cada paciente nuevo con correo y
   documento recibe la invitación solo.
4. Tocá **Guardar cambios**, arriba a la derecha.

### Ajustar las reglas para reservar

1. En la tarjeta **Reglas para reservar**, cargá:
   - **Anticipación mínima**: cuántas horas antes del turno puede reservar.
   - **Cancelación**: hasta cuántas horas antes cancela solo; después, tiene que llamar al centro.
   - **Turnos a la vez**: cuántas reservas futuras puede tener cada paciente.
   - **Reserva hasta**: cuántos días hacia adelante puede elegir la fecha.
2. Tocá **Guardar cambios**.

### Saber qué puede reservar el paciente

El paciente puede reservar **todas las prácticas del centro**, las que se habilitan en
**Prácticas y clases → Prácticas**, con las reglas de esta pantalla. Para que una
práctica deje de reservarse, dala de baja en Prácticas. El paciente elige en qué sede atenderse: cada práctica
aparece una vez por sede. Las clases grupales no se reservan desde el
portal: el paciente ve las suyas.

Si el centro tiene varias sedes, al reservar el paciente ve cada una con su dirección, un mapa y
**Cómo llegar**, y puede tocar **Ordenar por cercanía** para ver primero la que le queda más cerca.
Su ubicación no se guarda. Una sede sin **Mostrar la dirección a los pacientes** aparece sólo con
su nombre, sin mapa ni distancia.

### Invitar a los pacientes que ya tenés

1. Con el portal habilitado y guardado, en la tarjeta **Pacientes que ya tenés** tocá **Invitar a
   los pacientes actuales**.
2. La invitación sale en segundo plano. Mientras dura, la tarjeta dice **Invitando…** y cuántos van.
   Cuando termina, dice cuántos invitó y cuántos salteó por no tener correo, por no tener documento
   o porque su correo ya tiene acceso.

Quien ya tiene acceso o una invitación pendiente no recibe otra.

### Invitar, reenviar o quitar el acceso de una persona

1. Abrí la **ficha de la persona**. En la pestaña **Resumen**, abajo, la tarjeta **Portal del
   paciente** dice si está **Sin invitar**, **Invitada**, **Con acceso** o **Sin acceso**.
2. Según el estado:
   - **Invitar al portal**, si todavía no la invitaste.
   - **Reenviar invitación**, si está invitada y no entró. El enlace anterior deja de servir.
   - **Quitar acceso**: escribí el **Motivo para quitar el acceso** y tocá **Quitar acceso** otra
     vez. Con **Volver** no se quita nada.

Al dar de baja el perfil de paciente, el acceso se quita solo.

### Qué ve el paciente

Abajo tiene **Inicio**, **Turnos**, **Tratamiento** y **Clases**. Arriba, el ícono de la persona abre
**Mi cuenta**.

- **Inicio**: **Tu próximo turno**, el botón **Reservar turno** y accesos a su tratamiento y sus
  clases.
- **Turnos**: los **Próximos** y los **Anteriores** (últimos seis meses).
- **Reservar turno**: elige el servicio, el día y el horario, y confirma con el botón **Confirmar**
  y la hora.
- **Cancelar**: en un turno próximo toca **Cancelar turno** y después **Sí, cancelar**. Si ya pasó
  el plazo, ve **Para cancelarlo, llamá al centro.**
- **Tratamiento**: cuántas sesiones lleva de cuántas en cada servicio y el próximo turno de ese
  tratamiento.
- **Clases**: **Próximas clases**, **Pases y abonos** (créditos y vencimiento) y **Asistencias**
  de los últimos 90 días.
- **Mi cuenta**: **Reglas del centro**, **Apariencia**, **Cambiar contraseña** y **Cerrar sesión**.

## Problemas

- **"Sin correo" o "Sin documento" en la tarjeta del portal**: cargá el dato que falta con **Editar
  datos**, en la pestaña **Datos** de su ficha, y volvé a **Resumen** para tocar **Invitar al
  portal**.
- **"Ese correo ya tiene acceso a este centro"**: el correo es de alguien del equipo o de otro
  paciente. Usá otro correo.
- **"Primero guardá el portal habilitado"**: prendé **Portal habilitado**, tocá **Guardar cambios**
  y recién ahí invitá a los pacientes actuales.
- **El paciente dice que el documento no coincide**: revisá el documento cargado en su ficha. Al
  quinto intento la invitación se cancela; corregí el dato y volvé a invitar.
- **No puede reservar una práctica**: no está habilitada en **Prácticas del centro**, o es una
  clase grupal, que no se reserva desde el portal.
- **No puede cancelar**: ya pasó el plazo de **Cancelación** del centro. Puede llamar y lo cancelás
  desde la agenda.
