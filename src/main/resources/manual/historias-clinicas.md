---
id: historias-clinicas
titulo: Historias clínicas
grupo: Pacientes
rutas: ["/historia-clinica", "/historia-clinica/personas/:personaId"]
permisos: [hc:read]
servicio: KINESIOLOGIA
relacionadas: [padron, ficha-de-la-persona, caso-clinico, atencion, atender-sin-turno, glosario]
palabras: [historia clínica, HC, antecedentes, motivo de acceso, sesiones anteriores, timeline, adjunto clínico, entrada clínica, resumen clínico, datos declarados]
---

## Para qué sirve

Desde acá llegás a la **historia clínica** de cualquier paciente del centro y a todas sus sesiones,
sin necesidad de un turno. Adentro ves sus antecedentes, sus casos, sus sesiones y todo lo registrado
en orden de fecha.

> [!importante]
> La **historia clínica** es una sola por persona y es del centro. Adentro tiene **casos clínicos**
> (un problema a tratar: una rodilla y un hombro son dos casos) y **sesiones** (cada atención
> realizada). Una sesión cerrada no se borra: se enmienda. El **Resumen clínico**, en cambio, se edita
> directamente.

## Tareas

### Buscar a un paciente y abrir su historia

![El buscador de historias clínicas y el botón Historia y sesiones de una tarjeta marcados](captura:historias-clinicas/buscar-paciente)

1. Entrá a :icono[pacientes]: **Pacientes**.
2. En el buscador :icono[buscar]:, escribí apellido, nombre o documento.
3. En la fila del paciente, abrí el menú :icono[mas]: y tocá **Ver la historia clínica** (o
   **Abrir la historia clínica**, si todavía no tiene).

También llegás desde la ficha de la persona, en la pestaña **Historia clínica**.

### Declarar el motivo del acceso

![El pedido de motivo, con el campo Motivo del acceso y el botón Ver la historia clínica marcados](captura:historias-clinicas/motivo-de-acceso)

1. Si no figura que atiendas a esta persona en tu sede, aparece **Declará el motivo del acceso**.
2. Escribí el **Motivo del acceso**, por ejemplo «interconsulta pedida por el profesional tratante».
3. Tocá **Ver la historia clínica**.

Se pide porque la historia clínica es información sensible: si no atendés a esa persona, tenés que
decir por qué entrás. El motivo **queda registrado con cada lectura** que hagas en esta visita, y se
vuelve a pedir la próxima vez que entres. Si sí la atendés, entrás directo (acceso por relación
asistencial). En los dos casos, cada lectura queda auditada.

Que la atiendas quiere decir que en esta sede atendiste o iniciaste una sesión de esa persona, o que
tenés con ella un turno reservado o confirmado.

### Abrir una historia que todavía no existe

1. Entrá a la historia del paciente.
2. Si dice **Todavía no tiene historia clínica**, tocá **Abrir la historia clínica**.

No hace falta: la historia se abre sola con la primera sesión. Abrirla antes sirve para cargar
antecedentes o adjuntos antes de atenderlo.

### Cargar antecedentes y el resumen clínico

1. En la tarjeta **Historia clínica**, buscá **Antecedentes vigentes** y tocá :icono[agregar]:
   **Agregar**.
2. Elegí el **Tipo**, escribí la **Descripción** y, si es quirúrgico, la zona, el año y dónde.
3. Tocá **Guardar antecedente**.
4. Para el **Resumen clínico**, tocá **Escribir** (o **Editar**), escribí y tocá **Guardar
   resumen**.

### Registrar una entrada o subir un adjunto

1. En la tarjeta **Registrar en la historia**, abrí **Nueva entrada clínica** o **Subir un adjunto**.
2. Para una entrada, elegí el **Tipo de entrada**, escribí el **Texto** y tocá **Registrar
   entrada**.
3. Para un adjunto, elegí la **Categoría**, si querés un **Titulo (opcional)**, el **Archivo** y
   tocá **Subir adjunto**.

### Ver las sesiones del paciente

1. A la derecha de la historia está la columna **Sesiones**, con la más reciente arriba.
2. Tocá el ojo de una sesión para abrir esa atención.
3. Para ver las más viejas, tocá **Ver sesiones anteriores**.

### Ver lo que declaró el paciente

Lo que cuenta el paciente está en la pestaña **Datos declarados** de su ficha. Puede no ser exacto:
leelo antes de usarlo.

Para entrar a esa pestaña hace falta el permiso para cargar lo que declara el paciente. Con ese
permiso no necesitás poder leer la historia.

- En **Ficha de ingreso** van la ocupación, el peso, la altura, la actividad física y las
  condiciones. Se guarda sola.
- En **Antecedentes** y en **Estudios y fotos** cargás lo que cuenta o trae. Para sacar algo mal
  cargado, tocá **Quitar** en su fila.
- En **Observaciones e indicaciones** anotás la derivación, la indicación médica o los cuidados. Se
  guarda al salir del campo.

La marca **Revisado** es sólo informativa: no es un botón. Lo que la tiene no se puede quitar desde
esta pantalla.

## Qué significa cada estado

- **Con motivo declarado**: entraste declarando un motivo; se ve cuál.
- **Por relación asistencial**: entraste porque atendés a esta persona en tu sede.

## Problemas comunes

- **«Sin motivo no se puede seguir»**: el motivo del acceso es obligatorio cuando no atendés a esa
  persona.
- **No encuentro a alguien**: probá con el documento sin puntos o con parte del apellido.
- **No veo Escribir, Editar ni Agregar**: para cargar en la historia hace falta el permiso para
  escribir en ella. **Abrir la historia clínica**, **Nueva entrada clínica** y **Subir un adjunto**
  se ven igual, pero sin ese permiso el sistema no te deja guardar.
- **No veo «Ver la historia clínica» en el menú de la fila**: hace falta el permiso para leer
  historias clínicas y que el centro tenga contratada la parte clínica. La historia no tiene un
  lugar propio en el menú lateral: se entra desde **Pacientes**.
