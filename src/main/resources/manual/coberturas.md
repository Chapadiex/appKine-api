---
id: coberturas
titulo: Coberturas
grupo: Coberturas
rutas: ["/contratacion/coberturas", "/contratacion/coberturas/aranceles", "/contratacion/coberturas/carga-masiva"]
permisos: [convenio:read]
servicio: KINESIOLOGIA
relacionadas: [financiadores, catalogo-clinico, practicas-de-la-sede]
palabras: [coberturas, coseguro, arancel, cuánto paga la obra social, regla de cobertura, porcentaje, monto fijo, cubre todo, no se atiende, excepción, plan, particular, vigencia, cargar aranceles, aranceles y coseguro, copago, cuánto paga el paciente, autorización, sesiones autorizadas, precios del plan, convenio, planilla, nomenclador, precio de la práctica]
---

## Para qué sirve

Muestra **cuánto paga cada obra social y cuánto el paciente** por cada práctica, y es donde se
cargan esas reglas. La cuenta es siempre la misma: **arancel − lo que paga la obra social =
coseguro**, que paga el paciente.

El **arancel** es lo que vale la práctica para el centro, igual en todas las sedes. Es el único
lugar donde se carga el precio de una práctica: el turno es de una práctica y se cobra su arancel.
Las **reglas** dicen cuánto paga cada obra social.

Acá sólo aparecen las **prácticas**. Las técnicas que se registran en la atención no se cobran, y
las actividades grupales (clases) se cobran como particular, con el precio de la actividad: nunca a
una obra social.

> [!importante]
> Una regla vale para **todos** los planes, prácticas y sedes salvo que elijas algo puntual. Cargá
> primero la regla general y después sólo lo que paga distinto.

## Tareas

### Ver cuánto paga una obra social

1. Entrá a :icono[contratacion]: **Coberturas → Aranceles**. La pantalla se llama **Aranceles y
   coseguro**.
2. En **Obra social**, arriba, escribí el nombre de la obra social o de un plan y elegila de la
   lista.
3. Tocá el **Plan** que querés ver. Si el centro tiene más de una sede, elegí también la **Sede**.
4. En la tabla, cada práctica muestra el **Arancel**, lo que **Cubre** la obra social en
   porcentaje, lo que **Paga la OS** en pesos, el **Coseguro** y la **Regla** que se aplicó, con
   su vigencia en el ícono del calendario.

**Particular (sin cobertura)** muestra lo que paga el paciente sin obra social: el arancel completo.
Con **Buscar por práctica o código** filtrás la tabla.

### Agregar una obra social que no está en la lista

1. Tocá :icono[agregar]: **Agregar obra social**, arriba a la derecha.
2. Se abre **Obras sociales y planes**: dala de alta ahí con sus planes y volvé a **Coberturas →
   Aranceles** para cargarle las reglas.

### Cargar una regla

1. Elegí la obra social y tocá :icono[agregar]: **Nueva regla**. Sin obra social elegida el botón
   no se puede tocar.
2. En **¿A qué se aplica?** dejá **Todos los planes**, **Todas las sedes** y **Todas las
   prácticas** donde la regla vale para todo, o elegí un plan, una sede o una práctica puntual.
3. En **¿Cuánto paga la obra social?** elegí **Porcentaje**, **Monto fijo**, **Cubre todo** o
   **No se atiende**, y cargá el valor si hace falta.
4. Completá **Vigente desde** y, si la regla termina, **Vigente hasta (opcional)**.
5. Revisá **Así queda**, que muestra la regla de corrido y un ejemplo con su coseguro. Si el monto
   fijo supera el arancel, avisa que la obra social paga hasta el arancel.
6. Tocá **Guardar regla**.

### Cambiar lo que paga una obra social por una práctica

1. Tocá :icono[economia]: **Cargar aranceles** con la obra social y el plan elegidos.
2. Escribí el valor nuevo en la fila de la práctica y tocá **Guardar N aranceles**.

Lo ya atendido conserva los valores de ese día.

### Cambiar el arancel de una práctica

1. En la tabla, tocá **Editar** en la fila de la práctica.
2. Cargá el **Arancel** y tocá **Guardar arancel**.

Para una práctica que todavía no tiene arancel, usá **Cargar aranceles**: muestra todo el
catálogo. Los coseguros se recalculan solos. El nombre de la práctica se cambia en el catálogo
clínico.

### Cargar los aranceles de varias prácticas a la vez

1. Tocá :icono[economia]: **Cargar aranceles**, al lado del buscador de prácticas. Abre con la
   obra social y el plan elegidos arriba.
2. En **Obra social o prepaga** elegí o cambiá la cobertura. Sin elegirla no aparecen las prácticas.
   - **Particular (sin cobertura)**: el arancel es lo que vale la práctica para quien no tiene
     obra social.
   - **Una obra social**: el arancel es lo que esa obra social paga por la práctica. En **Plan**
     dejá **Todos** o elegí uno.
3. Escribí el arancel en cada fila, o marcá varias y escribí el importe en la cabecera de
   **Arancel nuevo**: va a todas las marcadas.
   Con una obra social, tocá **$** para pasar a **%** si paga un porcentaje del precio
   particular. Con filas marcadas, el **$** de la cabecera va a todas.
   Con **Todas**, **Sin arancel** y **Con arancel** filtrás la lista.
4. Tocá **Guardar N aranceles**. Para volver, tocá **Volver a Aranceles y coseguro**.

Con una obra social, lo cargado queda como una regla de **Monto fijo** o de **Porcentaje** para
ese plan, o para todos.
Una práctica sin precio particular dice **Falta el precio particular** y no se puede cargar:
cargale primero su arancel como Particular. Lo que paga la obra social no puede superar el precio
particular.

## Cómo se elige la regla

- Sólo cuentan las reglas **vigentes** ese día. Una vencida o que todavía no empezó tiene el
  calendario en rojo y no se usa.
- Si alguna regla que coincide dice **No se atiende**, gana siempre.
- Si no, gana la más puntual: un plan pesa más que una práctica, y una práctica más que una sede.
- Sin ninguna regla, la atención se cobra como particular. En la columna **Regla** dice **Sin
  regla cargada**.
- Un **monto fijo** mayor que el arancel se paga sólo hasta el arancel.

## Cuántas sesiones cubre

Lo marca la autorización de la obra social, no la regla. Si el plan tiene tildada
**Autorización** (en **Coberturas → Obras sociales**, en sus planes), cada sesión necesita una autorización
aprobada, vigente y con sesiones restantes. Cada sesión cerrada descuenta una. Cuando falta o se
agotó, la recepción marca la llegada como **Observada** y avisa qué falta: hay que cargar una
autorización nueva en la ficha del paciente.

## Problemas frecuentes

**No veo Nueva regla, Editar ni Cargar aranceles.** Hace falta el permiso para administrar
convenios. Sin él podés consultar la pantalla, pero no cambiar nada.

**"Se superpone con otra regla".** Ya hay una regla del mismo plan, práctica y sede en esas
fechas. Cambiá su valor desde **Cargar aranceles** en lugar de cargar otra.

**Una práctica no aparece.** En la tabla aparece cuando tiene arancel: cargáselo
con **Cargar aranceles**. El catálogo trae veinte prácticas generales de kinesiología y de otras
disciplinas; las que se dieron de baja no aparecen aunque hayan tenido arancel. Una práctica
propia del centro se agrega en el catálogo clínico. Las técnicas (masoterapia, TENS) no aparecen
nunca, porque no se cobran.

**La recepción dice «Cargá el arancel en Coberturas».** La práctica del turno no tiene arancel, y
sin arancel no hay con qué cobrar. Cargáselo con **Cargar aranceles**, eligiendo **Particular (sin
cobertura)**.

**"Falta el precio particular".** Con una obra social elegida, una práctica sin arancel particular
no admite lo que paga la obra social, porque el coseguro sale de la diferencia. Elegí **Particular
(sin cobertura)** y cargale el arancel.
