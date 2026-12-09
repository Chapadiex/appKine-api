---
id: presentaciones
titulo: Presentaciones a financiadores
grupo: Economía
rutas: ["/presentaciones", "/presentaciones/:presentacionId", "/presentaciones/obras-sociales", "/presentaciones/obras-sociales/:financiadorId"]
permisos: [cobro:register]
servicio: KINESIOLOGIA
relacionadas: [financiadores, coberturas, cuenta-corriente, caja-diaria, reportes]
palabras: [quién debe, obras sociales al día, deuda de las obras sociales, ingreso de la obra social, retención, descuento, estado de cuenta, cuánto me debe, antigüedad, dar de baja saldo, lote, presentar a la obra social, facturar prepaga, débito, rechazo, liquidación del financiador, conciliar, pagada, pendientes de presentar, reparo, observación, obra social]
---

## Para qué sirve

Arma los **lotes** con los que la sede le reclama a una obra social o prepaga (el
**financiador**) las prestaciones de un período, y sigue cada lote hasta que se cobra.

- Un **lote** agrupa las prestaciones de un financiador en un período.
- Un **débito** es lo que el financiador no reconoce al liquidar. La deuda sigue pendiente y se
  puede volver a presentar.
- Una **observación** (reparo) es un problema que impide presentar una prestación, como la falta
  de orden o de autorización.

> [!importante]
> **Presentar no es cobrar.** La deuda de cada prestación se salda recién cuando el lote queda
> pagado, y la plata entra cuando se registra el pago del financiador.

> [!consejo]
> Para saber qué falta liquidar, filtrá por el **Financiador**: arriba aparecen las prestaciones
> **pendientes de presentar** de esa obra social y cuánto suman.

## Tareas

### Buscar un lote

1. En **Presentaciones**, escribí en **Buscar por número de lote o de factura** y tocá **Buscar**.
2. Con :icono[filtro]: **Filtros** podés filtrar además por **Estado**, **Financiador**,
   **Período desde** y **Período hasta**.

### Abrir un lote nuevo

![El panel Abrir un borrador, con el financiador, el período y el botón marcados](captura:presentaciones/abrir-lote)

1. Entrá a :icono[economia]: **Economía → Presentaciones** y tocá :icono[agregar]: **Nuevo lote**.
2. Elegí el **Financiador**.
3. Completá **Período desde** y **Período hasta**.
4. Revisá la **Moneda**.
5. Tocá **Abrir el borrador**.

El período filtra qué prestaciones se pueden agregar. Dos lotes del mismo período son válidos, por
ejemplo para reenviar las debitadas.

### Armar y presentar el lote

![La tarjeta Revisión antes de presentar, con el botón Confirmar y presentar marcado](captura:presentaciones/revision)

1. En la tabla de lotes, tocá **Abrir el lote**.
2. En **Prestaciones elegibles**, tocá **Agregar** en cada prestación que quieras reclamar. Para
   sacar una, tocá **Quitar** en **Prestaciones del lote**.
3. Mirá **Revisión antes de presentar**. Si hay observaciones, corregilas en la ficha del paciente
   o quitá esas prestaciones, y tocá **Volver a revisar**. Cuando no queden, tocá **Confirmar y
   presentar**.

La orden y la autorización que exigía el convenio son obligatorias para presentar. La credencial
vencida o sin número de afiliado es sólo un aviso: no impide confirmar, pero el financiador puede
debitar esa prestación.

Las prestaciones que no tienen adjunto el documento de la obra social llevan la marca **Sin
documento**, y arriba de la tabla se indica cuántas son. Es un aviso: podés presentar igual. El
documento se adjunta desde la recepción o desde la atención.

### Descartar un borrador

1. Abrí el lote en borrador y, en **Revisión antes de presentar**, tocá **Descartar el borrador**.
2. Escribí el **Motivo** y tocá **Descartar**.

El lote queda anulado y no se deshace. Sus prestaciones vuelven a estar disponibles para otro lote.

### Ver el resumen por paciente

1. Abrí el lote.
2. Tocá la pestaña **Resumen por paciente**: cada paciente con sus **Sesiones**, las **Fechas** y el
   **Importe**.

### Registrar la factura del lote (opcional)

1. Abrí el lote presentado.
2. Tocá la pestaña **Pagos registrados**. En **Factura del lote (opcional)**, completá el
   **Número de factura** y la **Fecha**.
3. Tocá **Registrar la factura**.

### Registrar un débito

1. Cuando llega la liquidación del financiador, abrí el lote.
2. En la pestaña **Prestaciones del lote**, tocá **Registrar débito** en la prestación que no
   reconoció.
3. Completá el **Importe debitado** y el **Motivo informado por el financiador**.
4. Tocá **Confirmar el débito**.

### Registrar el pago y marcar el lote como pagado

1. En la pestaña **Pagos registrados**, en **Pago del financiador**, completá el **Importe**, el
   **Medio**, la **Fecha del pago** y, si querés, el **N.º de comprobante**.
2. Tocá **Registrar el pago**.
3. Cuando el **Saldo** llegue a cero, tocá **Marcar como pagada**.

Un pago en efectivo entra a la caja del día y necesita la caja abierta; transferencia o tarjeta no
tocan el arqueo. Un pago mayor que el saldo se rechaza.

El pago va al lote, no a cada prestación. Al marcarlo como pagado, cada prestación queda paga por lo
presentado menos su débito, y la tabla lo muestra como **Pagado**.

### Registrar una transferencia que paga varios lotes

1. En **Presentaciones**, filtrá por el financiador y tocá **Ver estado de cuenta y registrar un
   ingreso**.
2. En **Liquidaciones con saldo**, marcá las que paga la transferencia. Al marcar una se propone
   todo su saldo; si el pago fue parcial, corregí el importe en **A imputar**.
3. Revisá el **Total del ingreso**: es la suma de lo que marcaste.
4. Completá el **Medio**, la **Fecha del pago** y el **N.º de comprobante**, y tocá **Registrar el
   ingreso**.

Se registra todo o nada: si a un lote le imputás más que su saldo, no se guarda ninguna parte.

### Cargar una retención o un descuento

Para cuando el financiador paga menos sin desconocer ninguna prestación: retuvo impuestos o
descontó gastos.

1. En el lote, tocá la pestaña **Pagos registrados** y buscá **Retención o descuento**.
2. Elegí el **Tipo**, completá el **Importe** y escribí **Qué se retuvo o se descontó**.
3. Tocá **Registrar**.

Baja el saldo del lote y esa plata no vuelve a presentarse. Si el financiador no reconoce una
prestación, eso es un **débito** y se carga en su renglón.

### Ver qué obras sociales están al día y cuáles deben

1. En **Presentaciones**, tocá la pestaña **Obras sociales**.
2. Cada fila es una obra social con lo **Presentado**, lo **Cobrado**, lo **Debitado o retenido**
   y el **Saldo**. El **Estado** dice **Debe** o **Al día**. Las que deben van primero.
3. Arriba está cuánto **Te deben** entre todas y cuántas deben.
4. Tocá el nombre de una obra social para abrir su estado de cuenta y registrar el pago.

**Sin presentar** es lo atendido que todavía no está en ningún lote: no cuenta en el saldo.

### Ver cuánto debe un financiador y desde cuándo

1. En **Presentaciones**, filtrá por el financiador y tocá **Ver estado de cuenta y registrar un
   ingreso**.
2. Arriba están los totales: **Sin presentar**, **Presentado**, **Debitado**, **Retenido**,
   **Cobrado** y **Saldo a cobrar**.
3. **Desde cuándo lo debe** reparte el saldo según los días desde que se presentó cada lote.
4. Abajo están los **Últimos pagos recibidos**.

Los totales suman todas las sedes del centro.

### Dar de baja el resto de un débito

Cuando un débito fue por una parte de la prestación, el resto vuelve a la bandeja para presentarlo
otra vez. Si no lo vas a reclamar:

1. Abrí un lote en borrador de ese financiador.
2. En **Prestaciones elegibles**, buscá la que dice **Ya se cobró en parte: vuelve por el saldo
   que dejó un débito parcial** y tocá **Dar de baja**.
3. Escribí el **Motivo** y tocá **Dar de baja**.

La deuda queda saldada y deja de aparecer. No se deshace.

> [!consejo]
> **Exportar CSV**, en la cabecera del lote, descarga las prestaciones para mandarlas o revisarlas
> fuera del sistema. Cada renglón trae paciente, documento, número de afiliado, plan, fecha,
> práctica con su código y autorización, y al final un resumen por paciente con sus sesiones.

## Qué significa cada estado

Del lote:

- **Borrador**: se está armando. Se agregan y quitan prestaciones.
- **Presentada**: se le envió al financiador.
- **Presentada con factura**: se le envió y ya tiene la factura cargada. La factura es opcional: débitos y pagos se registran igual sin ella.
- **Pagada**: el saldo llegó a cero; todo lo presentado quedó pagado, debitado con motivo o retenido.
- **Anulada**: se descartó el borrador; sus prestaciones volvieron a la bandeja.

De cada prestación: **Incluida**, **Aceptada**, **Aceptada en parte**, **Debitada**, **Debitada en
parte** o **Anulada**.

## Problemas comunes

- **Dice que no tenés permiso para consultar los financiadores**: **Nuevo lote** se ve igual, pero
  para armar uno hace falta además el permiso de convenios. Los lotes existentes se ven igual.
- **«No hay prestaciones para agregar en este período»**: no hay deudas a cargo de ese financiador
  en el período, o ya están en otro lote vivo.
- **No puedo usar Marcar como pagada**: todavía queda saldo. Todo lo presentado tiene que quedar
  explicado por pagos, débitos o retenciones.
- **No puedo registrar el ingreso de varios lotes**: mirá qué te pide el aviso. **«Marcá a qué
  liquidaciones corresponde el ingreso.»**, **«Falta el importe de la liquidación N.º…»**, **«A la
  liquidación N.º… no se le puede imputar más que su saldo.»** o **«Falta la fecha del pago.»**
- **Una liquidación del estado de cuenta no se puede marcar**: es de otra sede. Cambiá de sede
  arriba para registrar su ingreso.
- **«Ese número de factura ya esta en otro lote del mismo financiador»**: revisá el número.
