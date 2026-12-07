# Movimientos: ingresos y egresos en una sola pantalla

Diseño del 07/12/2026. Contrato **0.219.0**, sin migración.

## Por qué

Hoy, para registrar plata que entra o sale, hay que saber dónde está cada cosa:

- el pago de una obra social está escondido en el estado de cuenta del financiador
  (Presentaciones → clic en la obra social → "Registrar el ingreso");
- el cobro a un paciente, en la recepción o en Pagos y saldos;
- un ingreso o un gasto suelto, en Caja diaria → "Registrar un movimiento manual";
- una factura de proveedor, en Egresos.

El usuario pidió **un solo lugar**: elegir Ingreso o Egreso, después el tipo, y que el formulario
se adapte. Debajo, **una lista única** con todo lo que entró y salió de la sede.

## Objetivos

- Una pantalla **Movimientos** en Economía, con un solo botón "Registrar".
- Ingreso o Egreso, después el tipo, y campos según el tipo.
- Una lista con todo lo que movió plata, filtrable por fechas (rango), tipo, origen y medio, y con
  totales de ingresos, egresos y neto del período.
- Caja diaria deja de tener su propio panel de movimiento manual: pasa a un enlace a Movimientos.

## No objetivos

- No cambia ninguna regla de negocio: cada tipo registra con la operación que ya existe.
- No se crea un "ingreso de obra social suelto" sin liquidación: lo imputado tiene que sumar lo
  ingresado (regla de `registrarIngresoDeFinanciador`).
- No se rehace el alta de egreso ni su detalle con pagos.

## Anti-objetivos

- Que registrar un ingreso desde acá deje la liquidación o la deuda del paciente sin cancelar.
- Que la lista muestre algo distinto de lo que dice la caja (es la misma tabla, `movimiento_caja`).

## Enfoques considerados

1. **Lista única sobre `caja/movimientos` (elegido por el usuario).** Esa tabla ya recibe todo lo
   que movió plata: `COBRO`, `REINTEGRO`, `PAGO_FINANCIADOR`, `PAGO_EGRESO`, `MANUAL` y
   `REVERSION`. Falta filtrar por rango, por origen y tener totales. Dos PR (api y web).
2. **Sólo web, pestañas Ingresos / Egresos** con las listas que ya existen. Sin backend, pero sin
   un lugar que muestre todo lo que entró y salió junto. Descartado.

## Registrar: tipos y campos

| Elijo | Tipo | Campos | Operación existente |
|---|---|---|---|
| Ingreso | De una obra social | obra social, fecha, medio, importe, reparto entre sus liquidaciones con saldo | `POST /financiadores/{id}/ingresos` |
| Ingreso | De un paciente | buscar paciente → lleva a su pantalla de cobro (`/pacientes/:id/cuenta-corriente/cobrar`) | `POST /cobros` (pantalla existente) |
| Ingreso | Otro ingreso | importe, medio, concepto | `POST /caja/movimientos` tipo `INGRESO` |
| Egreso | Factura o deuda a pagar | el alta de egreso actual (beneficiario, categoría, total, comprobante...) | `POST /egresos` |
| Egreso | Gasto pagado en el acto | importe, medio, concepto | `POST /caja/movimientos` tipo `EGRESO` |

- El cobro a paciente no se duplica: la pantalla de cobro ya resuelve imputación, prepago y
  comprobante. Desde Movimientos se elige el paciente y se navega ahí.
- "Otro ingreso" y "Gasto pagado en el acto" exigen caja abierta (regla actual). Si no hay jornada
  abierta, el formulario lo dice antes de enviar y ofrece ir a Caja diaria.
- El reparto entre liquidaciones reusa el componente del estado de cuenta del financiador
  (moverlo a un componente propio de `billing` y usarlo en los dos lugares).

## Lista

```
Movimientos                                             [ Registrar ]
Del [01/12] al [07/12]   Buscar…   (embudo: tipo, origen, medio)

Ingresos $ 412.300   Egresos $ 98.100   Neto $ 314.200

Fecha   Tipo       Origen          Quién             Medio          Importe
07/12   Ingreso    Obra social     OSDE              Transferencia  $ 120.000
07/12   Egreso     Pago de egreso  Limpieza SRL      Efectivo       −$ 18.000
06/12   Ingreso    Cobro           Pérez, Ana        Débito         $ 9.500
```

- Pestañas en el título: **Movimientos** (esta) y **Egresos por pagar** (la lista actual de
  egresos con saldo pendiente) y Honorarios, como hoy.
- Cada fila enlaza a su origen cuando existe: cobro → Pagos y saldos del paciente, pago de egreso →
  detalle del egreso, obra social → estado de cuenta del financiador.
- Reversiones se muestran como tales y restan del total de su tipo.

## Backend (api, contrato 0.219.0)

1. `GET /consultorios/{id}/caja/movimientos` suma `desde`, `hasta` (fechas de negocio, inclusive)
   y `origen` (repetible). `fechaNegocio` sigue funcionando igual. Hay índice
   `ix_movimiento_caja_sede_fecha (organization_id, consultorio_id, fecha_negocio, tipo)`: sin
   migración.
2. `MovimientoDeCaja` suma `contraparte` (texto, opcional): paciente del cobro o reintegro,
   obra social del pago de financiador, beneficiario del egreso; vacío en manual.
3. Nuevo `GET /consultorios/{id}/caja/movimientos/resumen?desde&hasta` → ingresos, egresos
   (reversiones netas) y neto, en total y por medio.
4. **Corrige el contrato:** el enum `tipoOrigen` publica sólo `COBRO`, `MANUAL`, `REVERSION`, y el
   código emite además `PAGO_EGRESO`, `PAGO_FINANCIADOR` y `REINTEGRO`.
5. Permiso: `caja:operate`, como Caja y Egresos.

## Web

- Ruta `/movimientos` (o reemplazo de `/egresos` como pestaña inicial), entrada "Movimientos" en
  Economía en lugar de "Egresos".
- Panel lateral "Registrar" con segmento Ingreso / Egreso y selector de tipo.
- Caja diaria: el botón de movimiento manual pasa a "Registrar en Movimientos".
- Ficha del manual: nueva `movimientos`; actualizar `caja` y `egresos`.

## Queda al que construye

- Si `/egresos` pasa a ser `/movimientos` con redirección o conviven las dos rutas.
- Cómo resolver `contraparte` sin cruzar módulos fuera de `spi` (el pago de financiador y el
  egreso son de `billing`; el paciente sale por `person.spi`).
- Tamaño de página y orden por defecto (fecha descendente).
