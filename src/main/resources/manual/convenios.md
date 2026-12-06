---
id: convenios
titulo: Precios del plan
grupo: Coberturas
rutas: ["/contratacion/convenios/:convenioId/aranceles", "/contratacion/convenios/:convenioId/aranceles/importar"]
permisos: [convenio:read]
servicio: KINESIOLOGIA
relacionadas: [financiadores, catalogo-clinico, actividades-de-la-sede, presentaciones]
palabras: [precios, tope de sesiones, sesiones por mes, cuánto paga la obra social, arancel, coseguro, obra social, prepaga, precio por práctica, convenio, importar aranceles, planilla, nomenclador]
---

## Para qué sirve

Son los **precios del plan**: lo que **paga la obra social** por cada práctica. Valen para **todas
las sedes** del centro. El **coseguro** (lo que paga el paciente) no se carga: es el precio de la
actividad menos lo que paga la obra social, y nunca baja de cero.

> [!importante]
> Desde diciembre de 2026 lo que paga cada obra social se carga en un solo lugar:
> :icono[contratacion]: **Coberturas → Aranceles**, con reglas y **Cargar aranceles** (ver la
> ficha Coberturas). Los planes ya no muestran **Precios**: esta pantalla queda para consultar y
> corregir los precios que se cargaron antes, y se abre sólo desde un enlace guardado.

## Tareas

### Cargar un precio

![El panel Nuevo arancel, con la práctica, lo que pone el financiador, la fecha de inicio y el botón Cargar arancel marcados](captura:convenios/nuevo-arancel)

1. En **Precios de** (el plan), tocá :icono[agregar]: **Cargar un arancel**. Se abre el panel
   **Nuevo arancel**.
2. Elegí la **Práctica**. Si el precio vale sólo dentro de una actividad, elegila en **Actividad
   (opcional)**; si no, queda **General**.
3. Completá **Paga la obra social**. El coseguro se calcula solo al
   cerrar cada sesión. Si la obra social paga lo mismo o más que el precio de la actividad, el
   paciente no paga nada.
4. Completá **Vigente desde**.
5. Tocá **Cargar arancel**.

Para **subir un precio**, no lo edites: cerrale la vigencia al actual y cargá otro desde el día
siguiente. **Editar** es para corregir un número mal escrito.

### Poner un tope de sesiones por mes

1. En **Precios de** (el plan), tocá **Poner un tope** (o **Cambiar tope** si ya tiene uno).
2. Completá **Sesiones por mes que cubre el plan**. Es por paciente y cuenta las sesiones de todas
   las sedes.
3. Tocá **Guardar**.

Pasado el tope, la sesión se cobra entera como particular: el paciente paga el precio de la
actividad y la obra social no la recibe en la liquidación. Al mes siguiente vuelve a cubrir. Para
quitar el tope, dejá el campo vacío y guardá.

### Importar precios desde una planilla

![El paso 1 de la importación, con el botón Subir un CSV, el cuadro para pegar la planilla y el botón Vista previa marcados](captura:convenios/importar-planilla)

1. En **Precios de** (el plan), tocá **Importar aranceles**.
2. Elegí **Subir un CSV** (desde Excel, «Guardar como» CSV) o pegá la planilla en **O pegala acá**.
   Si no sabés el formato, tocá **Empezar desde el ejemplo**.
3. Tocá **Vista previa** y revisá cada fila: **Entra** o **No entra**, con el motivo.
4. Tocá **Continuar** y después **Confirmar N aranceles**.

La importación es **todo o nada**: si una sola fila no entra, no se carga ninguna. Sólo agrega
precios; no edita ni cierra los vigentes.

## Qué significa cada estado

- **Activo y vigente**: se aplica en la fecha consultada.
- **Activo, todavía sin vigencia**: empieza a aplicarse solo en su fecha de inicio.
- **Activo, vigencia terminada**: ya pasó su fin.
- **Dado de baja**: ya no se aplica; lo liquidado sigue explicándose con su copia congelada.

## Problemas comunes

- **«Se superpone con otro arancel de esta práctica»**: cerrale la vigencia al precio actual antes
  de cargar el nuevo.
- **No veo Precios en el plan**: ya no existe. Lo que paga la obra social se carga en
  **Coberturas → Aranceles**.
- **«Este convenio todavía no tiene aranceles»**: cargá lo que paga la obra social en
  **Coberturas → Aranceles**. Cargar e importar acá necesita permiso para administrar convenios.
- **El coseguro sale en cero**: la práctica no tiene arancel ese día, o la obra social paga igual
  o más que el arancel. Cargale el arancel en **Coberturas → Aranceles**.
