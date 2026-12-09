---
id: caja-diaria
titulo: Caja y movimientos
grupo: Economía
rutas: ["/caja"]
permisos: [caja:operate]
relacionadas: [movimientos, egresos]
palabras: [abrir caja, cerrar caja, arqueo, arquear, efectivo, cajón, jornada, movimiento manual, diferencia de caja]
---

## Para qué sirve

Es el cajón de efectivo de **la sede en la que estás**. Acá lo abrís al empezar el día, anotás lo
que entra y sale, y lo contás (arqueo) al cerrar.

En la misma pantalla, abajo, hay dos pestañas: **Movimientos** (todo lo que entró y salió de la
sede) y **Egresos por pagar** (lo que la sede le debe a otros). Un solo botón, **Registrar**, carga
cualquier ingreso o egreso.

> [!importante]
> La caja **no es la deuda ni los cobros**. Un cobro en efectivo aparece acá como movimiento, pero
> se registra y se anula desde Pagos y saldos del paciente. También entran los pagos en efectivo de
> las obras sociales.

## Tareas

### Abrir la caja

![La caja cerrada, con el saldo inicial y el botón Abrir la caja marcados](captura:caja-diaria/abrir-caja)

1. Entrá a :icono[economia]: **Economía → Caja y movimientos**.
2. En **Saldo inicial contado**, escribí cuánto efectivo hay en el cajón ahora. Cero también vale.
3. Tocá **Abrir la caja**.

La fecha de la jornada la pone el sistema, con el horario de la sede.

### Registrar un ingreso o un gasto suelto

1. Tocá **Registrar** y elegí **Ingreso** o **Egreso**.
2. Elegí **Otro ingreso** o **Gasto pagado en el acto** y completá el **Importe**, el **Medio** y
   el **Concepto** (por ejemplo, «cambio para el día» o «compra de insumos»).

Necesita la caja abierta, sea cual sea el medio. Todo lo que entra y sale de la sede se ve junto en
la pestaña **Movimientos**. Una factura que se paga después se carga con **Egreso → Factura o deuda
a pagar** y queda en la pestaña **Egresos por pagar**.

> [!consejo]
> Los cobros a pacientes no se cargan acá: se registran desde Pagos y saldos y aparecen solos
> en la caja.

### Revertir un movimiento

1. En la tabla de movimientos de la jornada, buscá la fila. Sólo se revierten los movimientos
   cargados a mano.
2. Tocá **Revertir**.
3. Escribí el **Motivo de la reversión** y tocá **Confirmar la reversión**.

El movimiento no se borra: queda marcado **Revertido** y se suma uno nuevo que lo compensa. Cada
movimiento se revierte una sola vez.

### Ver cuánto entró por cada medio de pago

1. Con la caja abierta, mirá arriba la línea **Por medio de pago**, con el total de cada medio.
2. Tocá **Ver detalle** para abrir el **Detalle por medio de pago**, con lo que **Entró**, lo que
   **Salió** y el **Total** de cada uno.

Arriba también ves cuánto **Debería haber en el cajón** (solo efectivo), el **Saldo inicial** y los
**Ingresos de la jornada** y **Egresos de la jornada**. Para traer lo último que se cobró, tocá
:icono[repetir]: (**Actualizar**).

### Arquear y cerrar la caja

![El panel Arquear y cerrar, con el efectivo contado y el botón Cerrar la caja marcados](captura:caja-diaria/arquear-cerrar)

1. Tocá **Arquear y cerrar**.
2. Contá el efectivo del cajón y escribilo en **Efectivo contado**.
3. Mirá la **Diferencia** contra lo que **Debería haber en el cajón**. Si no da cero, explicá por
   qué en **Motivo de la diferencia**.
4. Tocá **Cerrar la caja**. Si te arrepentiste, tocá **Seguir con la caja abierta**.

Al cerrar aparece el **Arqueo registrado**, con lo contado y la **Diferencia**.

> [!importante]
> Un cierre no se revierte y una caja cerrada no se reabre. Un error se compensa con movimientos en
> la jornada siguiente.

## Qué significa cada estado

- **Abierta**: la jornada está en curso y se pueden registrar movimientos.
- **Cerrada**: la jornada terminó con su arqueo. Ya no admite movimientos.
- **Revertido**: un movimiento anulado por otro que lo compensa. Sigue a la vista para que quede
  el rastro.

## Problemas comunes

- **«La caja está cerrada»**: todavía no se abrió la jornada de hoy. Abrila con el saldo que hay en
  el cajón.
- **El saldo no coincide con lo que cobré con tarjeta**: el cajón cuenta **solo efectivo**. Las
  tarjetas y transferencias se ven aparte, en **Detalle por medio de pago**.
- **No veo la pantalla**: hace falta el permiso para operar la caja. Pedíselo a quien administra el
  centro.
