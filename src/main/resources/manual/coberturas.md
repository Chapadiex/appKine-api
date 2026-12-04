---
id: coberturas
titulo: Coberturas
grupo: Contratación
rutas: ["/contratacion/coberturas", "/contratacion/coberturas/aranceles", "/contratacion/coberturas/carga-masiva"]
permisos: [convenio:read]
servicio: KINESIOLOGIA
relacionadas: [financiadores, convenios, catalogo-clinico]
palabras: [coberturas, coseguro, arancel, cuánto paga la obra social, regla de cobertura, porcentaje, monto fijo, cubre todo, no se atiende, excepción, plan, particular, vigencia, cargar aranceles, reglas en lote, carga masiva, aranceles y coseguro, copago, cuánto paga el paciente, tope de sesiones, sesiones por mes]
---

## Para qué sirve

Muestra **cuánto paga cada obra social y cuánto el paciente** por cada práctica, y es donde se
cargan esas reglas. La cuenta es siempre la misma: **arancel − lo que paga la obra social =
coseguro**, que paga el paciente.

El **arancel** es lo que vale la práctica para el centro, igual en todas las sedes y sin importar
en qué actividad se haga. Las **reglas** dicen cuánto paga cada obra social.

> [!importante]
> Una regla vale para **todos** los planes, prácticas y sedes salvo que elijas algo puntual. Cargá
> primero la regla general y después sólo lo que paga distinto.

## Tareas

### Ver cuánto paga una obra social

1. Entrá a :icono[contratacion]: **Contratación → Coberturas**. La pantalla se llama **Aranceles y
   coseguro**.
2. En la columna izquierda elegí la obra social. Podés buscar por su nombre o por el de un plan.
3. Elegí el **Plan** y, si hay más de una, la **Sede**.
4. En **Prácticas y coseguro** cada fila muestra el arancel, lo que paga la obra social en
   porcentaje y en pesos, el coseguro y la regla que se aplicó.

**Particular (sin cobertura)** muestra lo que paga el paciente sin obra social: el arancel completo.

### Cargar una regla

1. Elegí la obra social y tocá :icono[agregar]: **Nueva regla**.
2. En **¿A qué se aplica?** dejá **Todos** donde la regla vale para todo, o elegí un plan, una
   sede o una práctica puntual.
3. En **¿Cuánto paga la obra social?** elegí **Porcentaje**, **Monto fijo**, **Cubre todo** o
   **No se atiende**, y cargá el valor si hace falta.
4. Completá **Vigente desde** y, si la regla termina, **Vigente hasta (opcional)**.
5. Revisá **Así queda**, que muestra la regla de corrido y un ejemplo con su coseguro.
6. Tocá **Guardar regla**.

### Cambiar lo que paga una obra social desde una fecha

1. En la pestaña **Reglas**, tocá **Editar** en la regla actual y poné la **Vigente hasta**.
2. Tocá **Guardar regla**.
3. Cargá una **Nueva regla** con el valor nuevo desde el día siguiente.

Lo ya atendido conserva los valores de ese día.

### Cambiar el arancel de una práctica

1. En **Prácticas y coseguro**, tocá **Editar** en la fila de la práctica.
2. Cargá el **Arancel** y tocá **Guardar arancel**.

Para una práctica que todavía no tiene arancel, usá **Cargar aranceles**: muestra todo el
catálogo. Los coseguros se recalculan solos. El nombre de la práctica se cambia en el catálogo
clínico.

### Cargar los aranceles de varias prácticas a la vez

1. En **Prácticas y coseguro**, tocá :icono[economia]: **Cargar aranceles**, al lado del
   buscador. Abre con la cobertura elegida arriba.
2. En **Obra social o prepaga** elegí o cambiá la cobertura. Sin elegirla no aparecen las prácticas.
   - **Particular (sin cobertura)**: el arancel es lo que vale la práctica para quien no tiene
     obra social.
   - **Una obra social**: el arancel es lo que esa obra social paga por la práctica. En **Plan**
     dejá **Todos** o elegí uno.
3. Escribí el arancel en cada fila, o marcá varias y escribí el importe en la cabecera de
   **Arancel nuevo**: va a todas las marcadas.
   Con una obra social, tocá **$** para pasar a **%** si paga un porcentaje del precio
   particular, y en **Tope por mes** escribí cuántas sesiones por mes cubre a cada paciente. Con
   filas marcadas, el **$** y el tope de la cabecera van a todas.
   Con **Todas**, **Sin arancel** y **Con arancel** filtrás la lista.
4. Tocá **Guardar N aranceles**.

Con una obra social, lo cargado queda como una regla de **Monto fijo** o de **Porcentaje** para
ese plan, o para todos. Pasado el tope del mes, la sesión se cobra como particular; sin tope, cubre
todas. Para cambiar sólo el tope, escribilo y guardá: lo que paga queda igual.
Una práctica sin precio particular dice **Falta el precio particular** y no se puede cargar:
cargale primero su arancel como Particular. Lo que paga la obra social no puede superar el precio
particular.

### Cargar la misma regla en varias prácticas y planes

1. Elegí la obra social y, si querés, un plan.
2. En **Prácticas y coseguro**, tocá :icono[agregar]: **Reglas en lote**, al lado del buscador.
3. En **Obra social y planes** dejá todos los planes o elegí uno.
4. En **Prácticas** marcá las que correspondan.
5. En **Cuánto paga la obra social** elegí el tipo y el valor.
6. Tocá **Cargar N reglas**.

Se crea una regla por cada práctica y plan. Si una práctica ya tiene regla para ese plan, se saltea
y te avisa al final: para cambiarla, cerrala con **Vigente hasta** y cargá la nueva.

## Cómo se elige la regla

- Sólo cuentan las reglas **vigentes** ese día. Una vencida o que todavía no empezó tiene el
  calendario en rojo y no se usa.
- Si alguna regla que coincide dice **No se atiende**, gana siempre.
- Si no, gana la más puntual: un plan pesa más que una práctica, y una práctica más que una sede.
- Sin ninguna regla, la atención se cobra como particular.
- Un **monto fijo** mayor que el arancel se paga sólo hasta el arancel.
- Si la regla tiene **tope por mes** y el paciente ya lo usó con ese plan, la sesión va como
  particular. El tope de una práctica cuenta sólo esa práctica.

## Problemas frecuentes

**"Se superpone con otra regla".** Ya hay una regla del mismo plan, práctica y sede en esas
fechas. Cerrá la anterior con **Vigente hasta** y cargá la nueva desde el día siguiente.

**Una práctica no aparece.** En **Prácticas y coseguro** aparece cuando tiene arancel: cargáselo
con **Cargar aranceles**. El catálogo trae diez prácticas de kinesiología y
fisioterapia; las que se dieron de baja no aparecen aunque hayan tenido arancel. Una práctica
propia del centro se agrega en el catálogo clínico.

**"Falta el precio particular".** Con una obra social elegida, una práctica sin arancel particular
no admite lo que paga la obra social, porque el coseguro sale de la diferencia. Elegí **Particular
(sin cobertura)** y cargale el arancel.
