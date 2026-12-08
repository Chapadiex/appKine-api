---
id: ficha-de-la-persona
titulo: Ficha de la persona
grupo: Pacientes
rutas: ["/pacientes/:personaId", "/pacientes/:personaId/datos", "/pacientes/:personaId/documentos", "/pacientes/:personaId/coberturas", "/pacientes/:personaId/autorizaciones", "/pacientes/:personaId/datos-declarados"]
permisos: [paciente:read]
relacionadas: [padron, historias-clinicas, agenda, coberturas, portal-del-paciente, cuenta-corriente, glosario]
palabras: [ficha del paciente, 360, resumen, datos del paciente, coberturas, obra social, afiliado, documentos, próximo turno, dar de baja paciente, órdenes, autorizaciones, editar datos]
---

## Para qué sirve

Es la ficha **administrativa** de una persona. La pestaña **Resumen** dice de un vistazo lo que hay
que mirar (próximo turno, saldo, cobertura, documentos y portal), y cada tema tiene su pestaña con
el detalle. Cada dato aparece una sola vez, en su pestaña.

> [!importante]
> Esta ficha **no muestra nada clínico**, a propósito. La historia clínica se abre aparte porque
> entrar a ella exige justificarlo y queda registrado. Una persona sin perfil de paciente no tiene
> historia clínica.

## Tareas

### Moverte entre las pestañas de la persona

![La cabecera de la ficha con sus pestañas marcadas](captura:ficha-de-la-persona/pestanas)

1. Desde :icono[pacientes]: **Pacientes**, buscá a la persona y tocá su fila.
2. En la cabecera, debajo del nombre, el documento y la edad, elegí la pestaña que necesitás.

- **Resumen**: lo que hay que mirar hoy.
- **Datos**: identidad, contacto, observaciones y la obra social principal.
- **Historia clínica**: sólo para pacientes y para quien puede leer historias.
- **Datos declarados**: lo que cuenta o trae el paciente, cargado por recepción y sin revisar hasta
  que lo vea un profesional.
- **Coberturas**: agrupa dos pantallas, que se eligen en una segunda fila de pestañas:
  **Coberturas** y **Órdenes y autorizaciones**.
- **Pagos**: agrupa **Pagos y saldos**, **Cobros** y **Pases**, según tu permiso. Si sólo podés ver
  una de ellas, la pestaña lleva su nombre.
- **Documentos**, la última: los archivos administrativos (DNI escaneado, credenciales, órdenes).

La segunda fila de pestañas son botones redondeados: el de la pantalla en la que estás va relleno.

### Mirar el resumen de la persona

1. Abrí la ficha: se abre en **Resumen**.
2. Si arriba aparece **Para completar**, ahí está lo que falta o venció (documento, teléfono, fecha
   de nacimiento, credencial vencida, saldo pendiente), cada uno con su enlace: **Completar**,
   **Ver coberturas** o **Cobrar**.
3. Mirá las tarjetas: **Próximo turno** (con **Ver el turno**), **Saldo** (**Al día** o **Saldo
   pendiente**, con **Pagos y saldos**) y **Cobertura** (obra social, plan, número de afiliado
   completo y vigencia, con **Coberturas**).
4. Abajo, **Documentos** cuenta los archivos cargados (**Cargar documentos** o **Ver
   documentos**), y si es paciente, **Portal del paciente** muestra si tiene acceso al portal.
   El **Portal del paciente** sólo se ve con el permiso para gestionar pacientes.

Una tarjeta que no ves es porque tu rol no puede ver esos datos; en ese caso aparece una línea que
lo dice.

### Ver y corregir los datos de la persona

1. Tocá la pestaña **Datos**.
2. Mirá las tarjetas **Identidad** (documento, fecha de nacimiento, desde cuándo es paciente) y
   **Contacto** (teléfono y correo).
3. Al lado de **Observaciones administrativas** está la tarjeta **Obra social**, con el plan, el
   **N.º de afiliado** y la vigencia. Tocá el nombre de la obra social para ir a **Coberturas**.
4. Para corregir algo, tocá **Editar datos**: se abre el panel de edición del padrón, que incluye la
   obra social.

Si es paciente, abajo está **Historia clínica: datos administrativos**, que te dice, sin contenido
clínico, si tiene historia, desde cuándo y qué casos tiene.

Si no ves **Editar datos**, la ficha está dada de baja o te falta el permiso para gestionar
pacientes.

### Darle un turno nuevo

1. En la cabecera de la ficha, tocá :icono[agregar]: **Nuevo turno**.
2. Seguí los pasos del panel de reserva, que ya trae a la persona elegida.

### Revisar o agregar coberturas

1. Tocá la pestaña **Coberturas**.
2. En **Coberturas cargadas** ves todas, con cuántas son: las vigentes, las terminadas y las dadas
   de baja. Cada fila muestra la **Cobertura** (obra social y plan), el **Afiliado** completo, la
   **Vigencia**, la **Credencial**, la **Situación** y si es la **Principal**.
3. Para sumar una, tocá :icono[agregar]: **Agregar una cobertura**.
4. Para cambiar una o terminarla, tocá **Editar o finalizar** en su fila. Una fecha en **Vigente
   hasta** finaliza la vigencia. Tocá **Guardar**.
5. Si nunca debió cargarse, abrí el menú :icono[mas]: de la fila, tocá **Dar de baja**, escribí el
   **Motivo** y tocá **Confirmar la baja de la cobertura**.

Sin coberturas, la persona se atiende como particular, que siempre está disponible. Una
**credencial vencida** no invalida la cobertura: pedí la renovada antes de presentar la prestación.

### Registrar órdenes y autorizaciones

1. En la pestaña **Coberturas**, tocá **Órdenes y autorizaciones** en la segunda fila.
2. Órdenes y autorizaciones están en una sola lista. Cada autorización aparece debajo de la orden
   a la que pertenece, marcada con ↳; las que no tienen orden van al final. Si la autorización vale
   las mismas fechas que su orden, la **Vigencia** dice **Igual que la orden**.
3. Para cargar una orden, tocá :icono[agregar]: **orden** en la cabecera de la lista. En el panel
   **Registrar una orden** podés tocar **Adjuntar foto o archivo** antes de completar los datos:
   sacale una foto al papel o elegí el archivo, copiá los datos mirándolo, y al **Registrar orden**
   queda adjunto.
4. Cuando llega la autorización de esa orden, tocá **Autorizar** en la fila de la orden. El panel
   **Registrar una autorización** se abre con la orden, la cobertura, las sesiones y la vigencia ya
   cargadas: completá el número y lo que cambie. Para una autorización sin orden, tocá
   :icono[agregar]: **autorización** en la cabecera.
5. Para mirar el papel adjunto, tocá **Ver** en la columna **Documento**: se abre al costado, sin
   salir de la lista, con **Descargar** y **Cambiar documento**.
6. Si una nunca debió cargarse, abrí el menú :icono[mas]: de su fila y tocá **Dar de baja la orden**
   o **Dar de baja la autorización**. Escribí el **Motivo** y confirmá la baja.

Para registrar una autorización, el paciente tiene que tener una cobertura cargada.

### Subir, reclasificar o dar de baja un documento

1. Tocá la pestaña **Documentos**.
2. Para mirar uno, tocá **Ver** en su fila: se abre al costado (las fotos y los PDF se ven ahí
   mismo). Para guardarlo en la computadora, tocá **Descargar** en el panel o en el menú
   :icono[mas]: de la fila.
3. Para sumar uno, tocá **Subir un documento**, elegí el archivo y la **Categoría**, y tocá **Subir**.
4. Para cambiar su categoría o su título, abrí el menú :icono[mas]: de la fila, tocá
   **Reclasificar** y después **Guardar**.
5. Para sacarlo, en el mismo menú tocá **Dar de baja**, escribí el **Motivo** y tocá **Dar de baja el
   documento**.

Hace falta el permiso para gestionar pacientes. El documento dado de baja no se borra.

### Dar de baja el perfil de paciente o la ficha

![El menú de acciones de la cabecera con las dos bajas marcadas](captura:ficha-de-la-persona/dar-de-baja)

1. En la cabecera, abrí el menú :icono[mas]:.
2. Elegí **Dar de baja el perfil de paciente** o **Dar de baja la ficha**.
3. Escribí el **Motivo**.
4. Tocá **Confirmar la baja del perfil** o **Confirmar la baja de la ficha**.

- Dar de baja **el perfil**: la persona sigue en el padrón y puede seguir viniendo a actividades no
  clínicas. Su historia clínica no se borra.
- Dar de baja **la ficha**: deja de admitir operaciones nuevas y, si era paciente, también se le da
  de baja el perfil. Su documento queda libre para un alta nueva.

> [!importante]
> Ninguna baja borra nada: turnos, deudas, documentos e historia clínica quedan intactos y se siguen
> consultando. La baja tampoco cancela los turnos futuros ni las deudas: si tiene turnos, cancelalos
> desde la agenda.

## Qué significa cada estado

- **Paciente**: tiene perfil clínico activo. **Persona**: está registrada, sin perfil clínico.
- **Dada de baja**: no admite operaciones nuevas; debajo de la cabecera se ve desde cuándo y con qué
  motivo.
- **Al día** / **Saldo pendiente**: si la persona debe algo en el centro.
- **Credencial vencida**: la credencial de la obra social principal venció.
- **y N más**: hay más turnos o más coberturas que los que muestra la tarjeta.

## Problemas comunes

- **No veo la pestaña Historia clínica**: la persona no es paciente, o tu rol no puede leer
  historias clínicas.
- **No veo Nuevo turno ni el menú de bajas**: la ficha está dada de baja, o te falta el permiso para
  manejar turnos o pacientes.
- **No puedo tocar + autorización**: el paciente no tiene coberturas. Cargá una primero en
  **Coberturas**.
- **«No pudimos leer la ficha»**: tocá **Reintentar**. Si aparece **Elegir contexto de trabajo**,
  elegí centro y sede primero.
- **Subí la foto de la credencial y la cobertura no aparece**: un documento adjunto no reemplaza un
  dato cargado. La cobertura se carga en **Coberturas**.
