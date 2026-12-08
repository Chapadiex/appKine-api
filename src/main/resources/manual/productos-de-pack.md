---
id: productos-de-pack
titulo: Productos de pack y abonos
grupo: Actividades
rutas: ["/productos", "/pacientes/:personaId/pases"]
permisos: [producto:read]
servicio: ACTIVIDADES
relacionadas: [clases, asistencia, padron, cuenta-corriente, actividades-de-la-sede]
palabras: [pack de clases, abono, pase, créditos, vender pase, saldo del pase, renovar abono, anular pase, abono mensual, producto]
---

## Para qué sirve

Es el catálogo de **packs** y **abonos** que vende la sede. Acá se definen el precio, los créditos
y la vigencia de cada uno.

- Un **pack** son clases (créditos) que valen una cantidad de días desde la compra, para una
  actividad que cobra **POR_PACK**.
- Un **abono** cubre un período que se elige al venderlo, con un tope de asistencias, para una
  actividad que cobra **POR_ABONO**.
- Un **pase** es lo que tiene la persona después de comprar: su pack o abono con su saldo.

> [!importante]
> Crear un producto no le da saldo a nadie. El saldo nace al **vender un pase** a una persona,
> desde **Pacientes**, con **Pases** en el menú :icono[mas]: de su fila.

## Tareas

### Crear un producto

![El panel Nuevo producto, con el tipo, la actividad, el precio y el botón Crear producto marcados](captura:productos-de-pack/nuevo-producto)

1. Entrá a :icono[servicios]: **Actividades y prácticas → Actividades**. En la fila de una
   actividad que cobra **POR_PACK**, tocá :icono[mas]: y elegí **Productos de pack**.
2. Tocá :icono[agregar]: **Nuevo producto**.
3. Elegí el **Tipo**: **Pack de creditos** o **Abono por periodo**.
4. Elegí la **Actividad**. Sólo aparecen las actividades activas que cobran con ese esquema.
5. Escribí el **Nombre** y, si querés, una **Descripción (opcional)**. Completá los **Creditos**
   (en un abono, **Asistencias por periodo**).
6. Poné el **Precio** y la **Moneda** (tres letras, como ARS).
7. Completá los **Dias de vigencia** (en un abono, **Dias maximos del periodo**), **Se vende
   desde** y, si tiene fin, **Se vende hasta (opcional)**.
8. Tocá **Crear producto**.

> [!consejo]
> **Productos de pack** ya no está en el menú lateral ni en las pestañas de Actividades: se abre
> desde la fila de una actividad que cobra por pack. La pantalla es la misma para packs y abonos.

### Editar un producto

1. Buscá el producto en la tabla. Podés escribir en **Buscar por nombre o actividad...**.
2. Tocá **Editar** en su fila.
3. Cambiá lo que haga falta y tocá **Guardar cambios**.

El tipo y la actividad no se cambian. Los pases ya vendidos conservan los créditos, el precio y la
vigencia con los que se vendieron.

### Dar de baja un producto

1. Tocá :icono[mas]: en la fila del producto y elegí **Dar de baja**.
2. Escribí el **Motivo de la baja**.
3. Tocá **Dar de baja**.

El producto deja de venderse. Los pases ya vendidos conservan su saldo y su vigencia, y las clases
los siguen consumiendo. Para volver a verlo en la tabla, marcá **Mostrar también los dados de
baja**.

### Vender un pase a una persona

![La tarjeta Vender un pase, con el producto y el botón Vender pase marcados](captura:productos-de-pack/vender-pase)

1. Entrá a :icono[pacientes]: **Pacientes**, tocá :icono[mas]: en la fila de la persona y elegí
   **Pases**. Desde su ficha, está en la pestaña **Pagos**.
2. En **Vender un pase**, elegí el **Producto**.
3. Si es un abono, completá **Periodo desde** y, si querés, **Periodo hasta (opcional)**. Podés
   marcar **Renovar automaticamente**.
4. Tocá **Vender pase**.

Vender crea el pase con sus créditos y **una deuda** a nombre de la persona. **No cobra**: el pago
se registra después, desde **Pagos y saldos**.

### Ver el saldo y los movimientos de un pase

1. En los **Pases** de la persona, mirá la columna **Saldo** (por ejemplo, 6 de 8) y la
   **Vigencia**.
2. Tocá **Ver movimientos** para ver cada compra, consumo, ajuste, devolución o vencimiento.

Cada asistencia a una clase de la actividad consume un crédito. Si la asistencia se corrige a
ausente o la clase se cancela, el crédito vuelve.

### Ajustar, renovar o anular un pase

1. En los **Pases** de la persona, tocá :icono[mas]: en la fila del pase.
2. Elegí **Ajustar saldo**, escribí los **Creditos a sumar o restar** (2 suma dos, -1 resta uno) y
   el **Motivo**, y tocá **Ajustar saldo**. No toca la deuda ni la caja.
3. En un abono, **Activar renovacion** o **Desactivar renovacion** prende o apaga la venta
   automática del período siguiente. Si una renovación automática falla, el pase muestra **No se
   pudo renovar:** con el motivo, y la renovación queda apagada.
4. Para dejarlo sin efecto, elegí **Anular**, escribí el **Motivo de la anulacion** y tocá
   **Anular pase**.

> [!importante]
> Anular un pase descarta su saldo y anula también la deuda de la venta. Es la única forma de
> anular esa deuda: en Pagos y saldos, la deuda de una venta tiene el enlace **Anular desde los
> pases**, que te trae acá.

## Qué significa cada estado

- **Vigente**: el producto se puede vender dentro de sus fechas.
- **Dado de baja**: ya no se vende. Muestra el motivo debajo.

Cada pase vendido tiene su propio estado:

- **Activo**: tiene créditos y se puede usar dentro de su vigencia.
- **Agotado**: se usaron todos los créditos.
- **Vencido**: terminó su vigencia; los créditos que quedaban se pierden.
- **Anulado**: quedó sin efecto, con su motivo.

## Problemas comunes

- **No aparece la actividad en la lista**: la actividad tiene que estar activa y declarar el
  esquema de cobro **POR_PACK** o **POR_ABONO**. Se configura en **Actividades y prácticas →
  Actividades**, con **Editar** en la fila de la actividad.
- **«Ese producto no se puede vender hoy»**: está fuera de las fechas **Se vende desde** y **Se
  vende hasta**. Revisalas en **Editar**.
- **«Esta persona ya tiene ese abono en un periodo que se superpone»**: elegí otro **Periodo
  desde**.
- **«Esta sede no tiene productos vigentes para vender»**: primero creá el producto acá.
- **No veo Nuevo producto ni Editar**: hace falta el permiso para gestionar productos. Pedíselo a
  quien administra el centro.
- **No veo Vender pase**: hace falta el permiso para gestionar pases. Pedíselo a quien administra
  el centro.
- **No veo Ajustar saldo ni Anular**: hace falta el permiso para ajustar pases. Pedíselo a quien
  administra el centro.
