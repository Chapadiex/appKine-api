---
id: coberturas
titulo: Coberturas
grupo: Contratación
rutas: ["/contratacion/coberturas"]
permisos: [convenio:read]
servicio: KINESIOLOGIA
relacionadas: [financiadores, convenios, catalogo-clinico]
palabras: [coberturas, coseguro, arancel, cuánto paga la obra social, regla de cobertura, porcentaje, monto fijo, cubre todo, no se atiende, excepción, plan, particular, vigencia]
---

## Para qué sirve

Muestra **cuánto paga cada obra social y cuánto el paciente** por cada práctica, y es donde se
cargan esas reglas. La cuenta es siempre la misma: **arancel − lo que paga la obra social =
coseguro**, que paga el paciente.

El **arancel** es lo que vale la práctica para el centro, igual en todas las sedes. Las **reglas**
dicen cuánto paga cada obra social.

> [!importante]
> Una regla vale para **todos** los planes, prácticas y sedes salvo que elijas algo puntual. Cargá
> primero la regla general y después sólo lo que paga distinto.

## Tareas

### Ver cuánto paga una obra social

1. Entrá a :icono[contratacion]: **Contratación → Coberturas**.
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

Los coseguros se recalculan solos. El nombre de la práctica se cambia en el catálogo clínico.

## Cómo se elige la regla

- Sólo cuentan las reglas **vigentes** ese día. Una vencida o que todavía no empezó tiene el
  calendario en rojo y no se usa.
- Si alguna regla que coincide dice **No se atiende**, gana siempre.
- Si no, gana la más puntual: un plan pesa más que una práctica, y una práctica más que una sede.
- Sin ninguna regla, la atención se cobra como particular.
- Un **monto fijo** mayor que el arancel se paga sólo hasta el arancel.

## Problemas frecuentes

**"Se superpone con otra regla".** Ya hay una regla del mismo plan, práctica y sede en esas
fechas. Cerrá la anterior con **Vigente hasta** y cargá la nueva desde el día siguiente.

**Una práctica no aparece.** Aparece cuando tiene arancel. Se toma de la práctica principal de
cada actividad con precio.
