---
id: cuenta-corriente
titulo: Pagos y saldos del paciente
grupo: Economía
rutas: ["/pacientes/:personaId/cuenta-corriente", "/pacientes/:personaId/cuenta-corriente/cobrar", "/pacientes/:personaId/cuenta-corriente/cobros"]
permisos: [cobro:register]
relacionadas: [padron, caja-diaria, presentaciones, productos-de-pack, recepcion-del-dia]
palabras: [pagos y saldos, cuenta corriente, deuda del paciente, cuánto debe, cobrar, registrar cobro, comprobante, anular cobro, saldo a favor, anticipo, reintegro, coseguro, factura, facturar, factura electrónica, nota de crédito, cae, arca]
---

## Para qué sirve

Muestra lo que una persona **debe en todo el centro**, no sólo en esta sede, y desde acá se le
cobra.

> [!importante]
> **Deuda, cobro y caja son tres cosas.** La **deuda** nace sola al cerrar una atención, al
> asistir a una clase que se cobra por clase o al vender un pase. El **cobro** es la plata que
> entra y se aplica a esa deuda. La **caja** es el cajón de efectivo del día. Por eso los cobros
> se ven en otra pantalla y no como una deuda negativa.

En las prestaciones con cobertura acá se ve sólo el **coseguro**, que es lo que paga la persona.
La parte de la obra social se reclama en **Presentaciones**.

## Tareas

### Abrir Pagos y saldos de una persona

1. Entrá a :icono[pacientes]: **Pacientes** y buscá a la persona.
2. Tocá :icono[mas]: en su fila y elegí **Pagos y saldos**. Desde su ficha, es la pestaña
   **Pagos**, que adentro tiene **Pagos y saldos**, **Cobros** y, si corresponde, **Pases**.

Al lado de **Buscar por prestación o concepto** ves la situación de la persona: **Al día** o
**Saldo pendiente**, con lo que debe. La tabla muestra cada cargo con su **Devengada**,
**Prestación**, **Concepto**, **Importe**, **Saldo** y **Estado**. El **Precio al devengar** es el que regía ese día: cambiar el arancel de la práctica después no cambia una deuda
ya generada. La pantalla no muestra un total a propósito. Si la persona no tiene ningún cargo, la
lista no aparece y queda sólo **Saldo a favor**.

### Registrar un cobro

![El formulario del cobro, con una deuda elegida, el medio de pago y el importe recibido marcados](captura:cuenta-corriente/registrar-cobro)

1. En Pagos y saldos, tocá :icono[agregar]: **Registrar un cobro**. El formulario se abre en un
   panel al costado, sin salir de la ficha.
2. En **Deudas a las que se imputa**, marcá las deudas que paga. Se propone el saldo completo;
   podés bajarlo en **Importe a imputar a esta deuda**.
3. En **Cómo entró la plata**, elegí el **Medio de pago**.
4. Escribí el **Importe recibido**. **Completar con el total imputado** lo llena solo. Si pagó con
   dos medios, tocá **Agregar otro medio de pago**.
5. Revisá **Totales**: **Imputado a deuda** y **Recibido por medios** tienen que dar lo mismo.
   Tocá **Registrar el cobro**. Si no se puede tocar, mirá **Falta esto para poder cobrar**.

Sale un comprobante con número correlativo por sede: es lo que se lleva el paciente. **Listo**
cierra el panel y la lista se actualiza. El efectivo necesita la caja abierta. Un pago parcial deja la deuda **Pagada en parte**.

### Cobrar un prepago desde la recepción

1. En la recepción del día, tocá **Cobrar** en la fila del turno. Se abre un panel al costado con
   la cuenta del turno.
2. Elegí el **Medio de pago** y revisá el importe: viene el sugerido y lo podés cambiar.
3. Tocá **Cobrar** y confirmá. El panel se cierra y la fila dice **Cobrado**.

El prepago es un anticipo: se aplica solo a la deuda cuando se cierra la atención.

### Ver, anular o reintegrar un cobro

1. En la pestaña **Pagos** de la persona, tocá **Cobros** en la segunda fila de pestañas.
2. Tocá **Ver el comprobante**: debajo de la fila se abre una tabla chica con cada medio de pago,
   cada cargo que pagó y lo que quedó a favor, con el **Total cobrado** al pie y la factura abajo.
   **Cerrar el comprobante** lo oculta.
3. Para dejarlo sin efecto, tocá :icono[mas]: y elegí **Anular**. Escribí el **Motivo de la
   anulacion** y tocá **Anular el cobro**.
4. Para devolver plata que quedó a favor, elegí **Reintegrar saldo a favor**, completá el
   **Importe a devolver**, **Por donde sale la plata** y el **Motivo**, y tocá **Reintegrar**.

Anular no borra el comprobante: queda **Anulado**. Cada deuda recupera su saldo y los movimientos
de caja se revierten **hoy**; si entró en efectivo, hace falta la caja abierta y la plata en el
cajón.

Para **Anular** y **Reintegrar saldo a favor** hace falta, además del permiso para registrar
cobros, el permiso para operar la caja.

### La factura de un cobro

Con ARCA lista, cada cobro sale facturado apenas se registra. Si el paciente tiene correo cargado,
le llega la factura por correo con el PDF adjunto.

1. En la pestaña **Pagos** de la persona, tocá **Cobros** en la segunda fila de pestañas.
2. En la fila del cobro, tocá **Ver el comprobante**.
3. En **Factura electrónica** se ven el número y el **CAE**. Tocá **Ver PDF** para abrir la factura
   e imprimirla.
4. Tocá **Reenviar** para mandársela otra vez. Se abre un panel con el comprobante y el correo de
   la ficha; si hace falta, cambiá el correo (sólo para este envío, la ficha no cambia) y tocá
   **Enviar**.

Si un cobro quedó sin factura (por ejemplo, ARCA no respondió), en **Factura electrónica** tocá
**Facturar**.

La factura sale a **consumidor final**, con el DNI del paciente si lo tiene cargado: **C** si el
centro es monotributista o exento, **B** si es responsable inscripto.

Si ARCA la rechaza, **Factura electrónica** muestra el motivo. Corregí lo que indica y tocá
**Volver a facturar**: no se factura dos veces.

### Anular un cobro facturado

Al anular un cobro que tiene factura, AKINE emite sola la **nota de crédito** que la deja sin
efecto, y se ve con su **CAE** en **Ver el comprobante**. Si no salió (por ejemplo, ARCA no
respondió), abrí **Ver el comprobante** del cobro anulado y tocá **Emitir nota de crédito**.

### Anular una deuda

1. En Pagos y saldos, tocá **Anular** en la fila de la deuda.
2. Escribí el **Motivo de la anulacion**.
3. Tocá **Anular la deuda**.

La deuda no se borra: queda **Anulada** con su motivo.

> [!importante]
> Una deuda que ya tiene cobros no se anula: lo que corresponde es una devolución, que todavía se
> resuelve por caja. La deuda de un pase vendido se anula desde los pases de la persona, con
> **Anular desde los pases**: se anulan el pase y la deuda juntos.

### Imputar un saldo a favor

1. En Pagos y saldos, en la sección **Saldo a favor**, tocá **Imputar a pendientes** en la fila
   del comprobante.
2. Escribí cuánto aplicar a cada deuda; las que quedan vacías no se tocan.
3. Tocá **Imputar**.

El saldo a favor (anticipos y sobrantes) sólo se aplica a deudas de la misma sede y la misma
moneda. No mueve la caja.

## Qué significa cada estado

- **Pendiente**: la deuda no tiene cobros.
- **Pagada en parte**: tiene cobros y todavía queda saldo.
- **Pagada**: el saldo es cero.
- **Anulada**: quedó sin efecto, con su motivo.
- **Al día** / **Saldo pendiente**: si la persona debe algo, al lado del buscador.
- **Vigente** / **Anulado**: el estado de cada cobro en **Cobros**.
- **Facturado** / **Rechazada**: la factura del cobro salió con CAE, o ARCA la rechazó.

## Problemas comunes

- **No veo la lista de cargos**: la persona todavía no tiene ninguno. Los cargos se generan al
  cerrar una atención o al vender un pase; no se cargan a mano.
- **«La caja de esta sede no esta abierta»**: el efectivo necesita la caja abierta. Abrila en
  **Caja y movimientos** o elegí otro medio.
- **«El servidor sumo los importes y no dan el total declarado»**: lo imputado y lo recibido no
  coinciden. Revisá los importes.
- **La deuda ya no tiene el saldo que figuraba**: alguien cobró antes. Tocá **Recargar los saldos
  y volver a armar el cobro**.
- **No veo Registrar un cobro**: hace falta el permiso para registrar cobros.
- **No veo Anular ni Reintegrar saldo a favor** en un cobro: hace falta además el permiso para
  operar la caja.
- **«Este cobro ya devolvio parte de su saldo a favor, y anularlo sacaria esa plata dos veces del
  cajon…»**: ese cobro ya no se anula. Si hay que corregir lo devuelto, se registra un ingreso
  manual en la caja (**Movimientos → Registrar → Otro ingreso**).
- **«El paciente no tiene correo cargado»**: escribí un correo en el panel de **Reenviar**, o
  agregalo en la ficha del paciente.
- **«El centro no tiene ARCA lista para facturar»**: falta cargar el CUIT, la condición frente al
  IVA o el punto de venta en **Configuración → Organización → ARCA**.
