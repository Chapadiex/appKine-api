---
id: financiadores
titulo: Financiadores
grupo: Contratación
rutas: ["/contratacion", "/contratacion/financiadores", "/contratacion/financiadores/catalogo", "/contratacion/financiadores/:financiadorId/planes"]
permisos: [convenio:read]
servicio: KINESIOLOGIA
relacionadas: [convenios, ficha-de-la-persona, presentaciones]
palabras: [financiador, obra social, prepaga, ART, mutual, plan, plan de cobertura, CUIT, catálogo de financiadores, cuánto paga la obra social]
---

## Para qué sirve

Es la lista de **con quién trabaja tu organización**: obras sociales, prepagas, ART, mutuales y
organismos. Cada financiador tiene **planes**. Lo que paga cada obra social por cada práctica se
carga en **Coberturas**, con reglas por plan.

> [!importante]
> El orden es siempre el mismo: **financiador → plan → reglas en Coberturas**. Sin ninguna regla,
> lo que se atiende con ese plan se cobra como particular.

## Tareas

### Agregar un financiador desde el catálogo

![El catálogo de financiadores, con el buscador y la casilla de la primera fila marcados](captura:financiadores/agregar-desde-catalogo)

1. Entrá a :icono[contratacion]: **Contratación → Financiadores** y tocá **Agregar desde el
   catálogo**.
2. Buscá por **Nombre, código o CUIT** y tocá **Buscar**.
3. Tocá la fila para ver sus planes en el panel de la derecha, y tocá **Agregar al centro**.

Para agregar varios a la vez, marcá la casilla de cada fila y tocá **Agregar al centro (N)** en la
barra que aparece arriba de la tabla.

Se crea una **copia propia** con todos sus planes activos. Desde ahí es del centro y se edita como
cualquier otro; los cambios posteriores del catálogo no la modifican. Los planes que el centro no
trabaje se dan de baja después desde sus planes.

### Dar de alta una obra social o prepaga a mano

![El panel Nuevo financiador, con el código, el nombre, el tipo y el botón Dar de alta marcados](captura:financiadores/nuevo-financiador)

1. Tocá :icono[agregar]: **Dar de alta un financiador**.
2. Completá el **Código**. No se puede cambiar después.
3. Completá el **Nombre**.
4. Elegí el **Tipo**: **Obra social**, **Prepaga**, **ART**, **Mutual**, **Organismo público** u
   **Otro**. Sólo sirve para clasificar y filtrar.
5. Tocá **Dar de alta**.

En **Más datos del financiador** podés cargar CUIT, email, teléfono y observaciones.

### Cargar planes

1. Abrí la obra social con la flecha de su fila y tocá :icono[agregar]: **Agregar planes**.
2. Completá **Desde** y, si el plan tiene fin, **Hasta**: valen para todos los planes que cargues.
3. Escribí el **Nombre del plan**. El código se arma solo con el nombre.
4. Si corresponde, marcá **Autorización** o **Credencial**.
5. Tocá **Agregar** o Enter. Repetí para cargar varios.
6. Tocá **Dar de alta**.

Un plan es **lo que se elige**: la cobertura de un paciente apunta a un plan. Después, en
:icono[contratacion]: **Contratación → Coberturas**, cargá lo que paga la obra social por cada
práctica: una regla, **Reglas en lote** o **Cargar aranceles** con la obra social y el plan
elegidos.

### Dejar de ofrecer un plan

1. En el menú **⋯** de la fila del plan, tocá **Editar**.
2. En **Fechas**, completá **Hasta** y guardá.

El plan se ofrece hasta ese día inclusive y después su fila queda en rojo. Sigue activo y
consultable, y se deshace volviendo a editar. **Dar de baja** es otra
cosa: exige motivo y no tiene vuelta atrás.

### Dar de baja un financiador

1. En la fila, tocá **Dar de baja**.
2. Escribí el **Motivo de la baja** y confirmá.

La baja **no cascadea**: sus planes, coberturas y reglas siguen funcionando. Sólo
impide crear planes nuevos y elegirlo de nuevo. No hay reactivación.

## Qué significa cada estado

- **Activo**: se puede usar en coberturas y reglas nuevas.
- **Dado de baja**: queda a la vista con su motivo, pero no admite planes ni selecciones nuevas.
- **En el centro** (en el catálogo): el centro ya tiene su copia. Tocá la fila y después **Ver sus
  planes en el centro** para abrirla.

En la tabla de planes, **Autorización** y **Credencial** van tildadas cuando el plan las pide. La
**Situación** dice **Activo** o **Dado de baja**; si un plan activo todavía no empieza o ya venció,
dice **Empieza el** o **Venció el** con la fecha, y la fila va en rojo.

## Problemas comunes

- **El código ya existe**: el código es único entre los financiadores vigentes. Buscalo en la
  lista; si estaba dado de baja, podés reusarlo en un alta nueva.
- **El catálogo dice que cambió después de agregarlo**: la copia del centro no se actualiza sola.
  Revisala y editá lo que haga falta.
- **No veo Agregar al centro**: podés mirar el catálogo, pero agregar necesita permiso para
  administrar convenios.
- **La búsqueda no filtra mientras escribo**: en esta pantalla se busca al presionar Enter.
