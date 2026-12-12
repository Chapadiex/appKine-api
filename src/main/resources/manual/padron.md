---
id: padron
titulo: Padrón de personas
grupo: Pacientes
rutas: ["/pacientes"]
permisos: [paciente:read]
relacionadas: [ficha-de-la-persona, historias-clinicas, agenda, caja-diaria, glosario]
palabras: [pacientes, mis pacientes, mi paciente, padrón, alta de paciente, nueva persona, buscar paciente, DNI, perfil de paciente, editar datos, persona duplicada, listado de pacientes, obra social del paciente, afiliado, tope de pacientes]
---

## Para qué sirve

Es la lista de **todas las personas registradas en el centro**, y sirve para **encontrar** a
alguien. Desde acá lo das de alta o corregís sus datos; todo lo demás (coberturas, documentos,
órdenes, pagos) está en su ficha, que se abre tocando la fila.

> [!importante]
> Una **persona no es lo mismo que un paciente**. La persona es la ficha administrativa (quién es y
> cómo contactarla) y es del centro, no de una sede. **Paciente** es un perfil clínico sobre esa
> misma persona. Toda alta que hacés desde acá queda como paciente, pero en el padrón puede haber
> personas sin ese perfil, por ejemplo quien sólo viene a clases.

## Tareas

### Buscar a una persona

![El buscador del padrón y el resultado de la búsqueda marcados](captura:padron/buscar-persona)

1. Entrá a :icono[pacientes]: **Pacientes** en el menú. Se abre el **Padrón de personas**.
2. En el buscador :icono[buscar]:, escribí el documento, el apellido, el nombre, el teléfono o el
   número de afiliado, sin puntos ni guiones, y apretá Enter.
3. Mirá la tabla: cada fila muestra a la **Persona**, su **Teléfono** y su **Situación**.
4. Tocá la fila (o el nombre) para abrir su ficha.

Al lado del buscador tenés los filtros rápidos: **Mis pacientes**, **Todas**, **Pacientes**, **Con
HC** (con historia clínica, con su cantidad) y **No son pacientes**. Sin texto, se listan ordenados
por apellido todos los que entran en el filtro elegido. Para ver también las fichas dadas de baja, abrí :icono[filtro]: **Filtros**
y en **Estado de la ficha** elegí **Dadas de baja** o **Todas**. Ahí mismo está **Tipo de
persona**. El estado arranca en **Activas**.

> [!consejo]
> Buscá siempre antes de dar de alta. Dos fichas de la misma persona dejan su historia partida en
> dos.

### Ver sólo tus pacientes

![Los filtros rápidos, con Mis pacientes y Todas marcados, y el padrón en Todas con el tilde en el avatar de un paciente propio y su globo Mi paciente](captura:padron/mis-pacientes)

1. Entrá a :icono[pacientes]: **Pacientes** en el menú. Si atendés, la pantalla ya abre con **Mis
   pacientes** elegido.
2. Si no, tocá **Mis pacientes** (el botón lleva un tilde). Quedan los que atendiste en esta sede o
   con quienes tenés un turno reservado o confirmado.
3. Para volver a ver a todas las personas del centro, tocá **Todas**.

En **Todas** y en los demás filtros, el avatar de tus pacientes lleva un tilde, y al pasar el mouse
dice «Mi paciente. Atendiste a esta persona en esta sede o tenés un turno con ella.». Es la misma
regla que te deja abrir su historia clínica sin escribir un motivo.

Un paciente nuevo cuenta desde que tiene turno con vos, aunque todavía no tenga historia clínica.

### Dar de alta una persona

![El panel Nueva persona, con el apellido, el nombre y el botón Dar de alta marcados](captura:padron/dar-de-alta)

1. Tocá :icono[agregar]: **Dar de alta una persona**, arriba a la derecha. Se abre el panel
   **Nueva persona**.
2. Completá **Apellido** y **Nombre**, que son los únicos obligatorios.
3. Si tiene documento, elegí el **Tipo de documento** y escribí el **Número de documento**. Van
   juntos. Si querés, cargá la **Fecha de nacimiento (opcional)**.
4. Si querés, completá **Contacto (opcional)**: **Teléfono** y **Correo de contacto**.
5. Si tiene obra social, completala en el bloque **Obra social o prepaga (opcional)**, que viene
   abierto: elegí la **Obra social o prepaga**, el **Plan**, y si querés el **Número de afiliado
   (opcional)**, **Vigente desde** y **Vigente hasta (opcional)**. Todo va en una sola fila.
6. Si hace falta, abrí **Observaciones: cómo llega, quién la acompaña, preferencias** y escribí las
   **Observaciones administrativas**. Nada clínico: eso va en la historia clínica.
7. Tocá **Dar de alta**. Con **Cancelar** cerrás el panel sin guardar.

La persona queda registrada **como paciente** en el mismo paso. No se le crea historia clínica:
esa se abre con la primera sesión o desde su ficha. Si elegiste obra social, queda cargada como su
cobertura principal.

El documento es opcional: una persona sin DNI (un menor, alguien recién llegado) es un caso normal.
No inventes un número para completar el campo. El **Correo de contacto** es sólo un dato para
comunicarse, no una clave para entrar al sistema. Si no elegís obra social, se atiende como
particular.

> [!importante]
> Tu plan limita cuántos **pacientes activos** podés tener: el plan Inicial admite 20, el Consultorio
> 60 y el Centro no tiene tope. Si ya llegaste al tope, el panel lo avisa con **El plan llegó al tope
> de pacientes** y no deja dar de alta. Dar de baja un perfil libera el lugar.

### Editar los datos de una persona

1. En la fila de la persona, abrí el menú :icono[mas]: de acciones y tocá **Editar**. También
   podés tocar **Editar datos** en la pestaña **Datos** de su ficha.
2. Corregí lo que haga falta en el panel **Editar a …**: datos, contacto, observaciones y su obra
   social.
3. Si ya tiene obra social, en el bloque **Obra social o prepaga (opcional)** podés corregir el
   **Número de afiliado**, **Vigente desde** y **Vigente hasta (opcional)**. Si no tiene, la podés
   elegir igual que en el alta.
4. Tocá **Guardar cambios**.

Para pasarla a otra obra social o a otro plan, tocá **Cambiar de obra social o de plan**: te lleva a
sus **Coberturas**. Una ficha dada de baja no se edita: se consulta desde su ficha.

### Activar el perfil de paciente a alguien que no lo tiene

1. En la fila de la persona, abrí el menú :icono[mas]: de acciones.
2. Tocá **Activar perfil de paciente**.
3. Si querés, escribí un **Motivo (opcional)**.
4. Tocá **Activar perfil**.

Sólo aparece para quien está en el padrón sin perfil de paciente, por ejemplo alguien que vino a
clases. Se reutiliza la ficha que ya existe: no se vuelve a cargar ningún dato, y no se crea
historia clínica.

### Ir a la historia clínica, los pagos o los pases desde la fila

1. Buscá a la persona y abrí el menú :icono[mas]: de su fila.
2. Elegí lo que necesitás: **Ver la historia clínica**, **Abrir la historia clínica** (si es
   paciente y todavía no tiene), **Pagos y saldos** o **Pases**.

Cada opción aparece según tu permiso. Si no podés leer historias clínicas pero cargás lo que trae
el paciente, vas a ver **Cargar datos declarados**: lo que cargues queda sin revisar hasta que lo
vea un profesional.

## Qué significa cada estado

La columna **Situación** junta perfil, historia y baja en una sola marca:

- **Paciente · con HC**: tiene perfil de paciente y ya tiene historia clínica.
- **Paciente · sin HC**: tiene perfil de paciente y todavía no se abrió su historia.
- **No es paciente**: está registrada sin perfil de paciente.
- **Dada de baja**: la ficha no admite operaciones nuevas, pero todo lo que tenía se sigue
  consultando.

## Problemas comunes

- **«Este documento ya está registrado»**: ese documento pertenece a otra ficha. No se puede
  repetir: tocá **Ver persona** para ir a la que ya existe.
- **«Ya hay personas parecidas registradas»**: el sistema encontró fichas con datos parecidos y no
  creó nada. Revisá la lista; si de verdad es otra persona, tocá **Es otra persona: darla de alta
  igual**. Si no, **Volver a revisar los datos**.
- **«El plan llegó al tope de pacientes»**: ya tenés todos los pacientes que tu plan admite. Dá de
  baja el perfil de quien ya no se atiende o pedí un cambio a un plan mayor desde **Suscripción**.
- **«La persona quedó registrada, pero no como paciente»**: la persona se creó, pero no se le pudo
  activar el perfil. El aviso dice por qué (por ejemplo, el tope del plan). Resolvelo y activalo
  desde su fila con **Activar perfil de paciente**.
- **«La persona quedó registrada, pero no su obra social»** o **«Los datos se guardaron, pero no la
  obra social»**: el aviso dice el motivo. Cargá la cobertura desde **Coberturas** en su ficha.
- **«Elegí el plan.»**: elegiste una obra social sin plan. Elegí el plan, o dejá **Sin obra social
  (particular)**.
- **«No hay personas que coincidan con la búsqueda»**: probá con el documento sin puntos o con parte
  del apellido, o tocá **Limpiar filtros**.
- **No aparece alguien en Mis pacientes**: puede que el turno esté cancelado, marcado como ausente
  o a nombre de otro profesional, o que lo hayas atendido en otra sede. Buscalo en **Todas**.
- **No veo el botón Dar de alta una persona**: hace falta el permiso para gestionar pacientes.
  Pedíselo a quien administra el centro.
- **No veo Editar ni Activar perfil de paciente en el menú de la fila**: hace falta el permiso para
  gestionar pacientes. Tampoco aparecen si la ficha está dada de baja.
- **No veo Pagos y saldos o Pases en el menú de la fila**: para **Pagos y saldos** hace falta el
  permiso para registrar cobros, y para **Pases**, el permiso para ver pases.
- **«No pudimos leer el padrón»** con **Elegir contexto de trabajo**: todavía no elegiste centro y
  sede. Elegilos y volvé a entrar.
