---
id: portal-del-paciente
titulo: Portal del paciente
grupo: Configuración
rutas: ["/organizacion/portal"]
permisos: [tenant:update]
relacionadas: [organizacion, ficha-de-la-persona, padron, agenda]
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

### Prender el portal

1. Entrá a **Configuración → Portal del paciente**.
2. En la tarjeta **Acceso**, a la derecha, prendé **Portal habilitado**.
3. Elegí si **invitar al dar de alta**. Si está prendido, cada paciente nuevo con correo
   y documento recibe la invitación solo.
4. Ajustá las reglas: **anticipación mínima** para reservar, **hasta cuántas horas antes** se puede
   cancelar, **cuántos turnos** puede tener reservados a la vez y **cuántos días hacia adelante**.
5. Marcá los **servicios reservables**. Si no marcás ninguno, el paciente ve sus turnos pero no
   puede reservar.
6. Tocá **Guardar cambios**, arriba a la derecha.

### Invitar a los pacientes que ya tenés

1. Con el portal prendido, tocá **Invitar a los pacientes actuales**.
2. La invitación sale en segundo plano, por tandas. Cuando termina, la pantalla dice cuántos invitó
   y cuántos salteó por no tener correo o documento.

Quien ya tiene acceso o una invitación pendiente no recibe otra.

### Invitar, reenviar o quitar el acceso de una persona

1. Abrí la **ficha de la persona**. En la pestaña **Resumen**, la tarjeta **Portal del paciente**
   dice si está sin invitar, invitada o con acceso.
2. Tocá **Invitar**, **Reenviar** (el enlace anterior deja de servir) o **Quitar acceso** (pide un
   motivo).

Al dar de baja el perfil de paciente, el acceso se quita solo.

## Problemas

- **"Sin correo" o "Sin documento" en la ficha**: cargá el dato que falta con **Editar datos**, en
  la pestaña **Datos** de su ficha, y tocá **Invitar**.
- **"Ese correo ya tiene acceso a este centro"**: el correo es de alguien del equipo o de otro
  paciente. Usá otro correo.
- **El paciente dice que el documento no coincide**: revisá el documento cargado en su ficha. Al
  quinto intento la invitación se cancela; corregí el dato y volvé a invitar.
- **No puede reservar un servicio**: el servicio no está marcado como reservable, es una clase
  grupal, o exige caso clínico y la persona no tiene un tratamiento en curso con ese servicio.
- **No puede cancelar**: ya pasó el plazo del centro. Puede llamar y lo cancelás desde la agenda.
