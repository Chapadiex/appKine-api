# AKINE — Liquidaciones a obras sociales: ingreso del pago y conciliación

> Estado: en implementación, rama `akine-liquidaciones-pago` (28/11/2026). Reserva **`V59`** y contrato
> **0.203.0** (`V57`/`V58` y 0.202.0 son de `akine-recepcion-cobro`; se renumera al integrar).
> Origen: punto 7 de `AKINE/REQUERIMIENTOS-faltantes-27-11.md` (RQ-LIQ-01 a 08).
> Continúa `AKINE-07.04-presentaciones.md` y `AKINE-07.04b-reparos-y-debito-parcial.md`.

## 1. Qué pedía y qué había

"Falta el ingreso de las presentaciones: cómo hago la conciliación, dónde ingreso el dinero y a qué
corresponde." Buena parte ya existía; faltaba nombrar las diferencias y verlo por obra social.

| Requerimiento | Antes | Ahora |
|---|---|---|
| RQ-LIQ-01 ingreso con fecha, importe, medio, comprobante y dónde entra | Pago contra una liquidación, con su movimiento de caja en la misma transacción | Igual, y la pantalla dice dónde entró (caja del día o fuera de la caja) |
| RQ-LIQ-02 a qué corresponde | Un pago, una liquidación | **Un ingreso repartido entre varias liquidaciones**; el renglón se deduce |
| RQ-LIQ-03 pago parcial, varios pagos | Ya existía | Sin cambio |
| RQ-LIQ-04 conciliación con detalle por renglón | Cierre con saldo cero | Cada renglón dice **pagado**, debitado y pendiente |
| RQ-LIQ-05 diferencias con nombre | Sólo débito, texto libre | **Retención** y **descuento** sobre la liquidación |
| RQ-LIQ-06 renglón debitado: se re-presenta o se da de baja | Se re-presenta; un resto parcial no se podía dar de baja | **Baja del saldo con motivo** |
| RQ-LIQ-07 vista por obra social con antigüedad | Sólo cuatro totales | **Estado de cuenta**: liquidaciones con saldo, tramos de antigüedad, últimos pagos |

## 2. Decisiones del usuario (28/11/2026)

| Tema | Decisión |
|---|---|
| Imputación del pago | **Por liquidación.** No se reparte a mano por renglón |
| Alcance | **Completo** |

### Por qué el renglón se deduce

La obra social paga un importe global. Lo que sí informa, renglón por renglón, es lo que **no** paga:
el débito. Y lo que descuenta del total: la retención. Con esos dos datos y el cierre con saldo cero,
lo pagado por cada sesión queda determinado: **presentado − débito**. Cargarlo a mano sería copiar un
número que el sistema ya sabe, con la posibilidad de copiarlo mal.

Consecuencia declarada: **antes de cerrar** una liquidación con pagos parciales no se sabe qué sesiones
cubre lo cobrado. Se sabe cuánto falta.

## 3. Modelo (`V59`)

```
saldo = presentado − debitado − retenido − cobrado        (CHECK ck_presentacion_saldo_cuadra)
```

- `presentacion.total_retenido` y la tabla **`presentacion_ajuste`** (`RETENCION` | `DESCUENTO`, importe,
  motivo). Sólo se agrega. Mueve el saldo con el mismo `UPDATE` condicional que el pago y el débito.
- **`financiador_pago.ingreso_id`** (uuid). Las partes de un mismo ingreso lo comparten. Con clave de
  idempotencia el id es determinista: el reintento devuelve el mismo ingreso.
- **`obligacion.saldo_dado_de_baja`**, `baja_motivo`, `baja_en`, `baja_por_cuenta_id`.

### Débito contra retención

| | Débito | Retención / descuento |
|---|---|---|
| Qué dice la obra social | "Esta prestación no la reconozco" | "Te pago, pero te descuento" |
| Contra qué | Un renglón | La liquidación |
| La prestación | Vuelve a quedar para presentar | Queda paga |
| La diferencia | Se reclama de nuevo o se da de baja | Es un costo del centro |

## 4. API (0.203.0, aditiva)

| Operación | Ruta |
|---|---|
| `registrarIngresoDeFinanciador` | `POST /consultorios/{c}/financiadores/{f}/ingresos` |
| `verEstadoDeCuentaDeFinanciador` | `GET /consultorios/{c}/financiadores/{f}/estado-de-cuenta` |
| `registrarAjusteDePresentacion` | `POST /consultorios/{c}/presentaciones/{p}/ajustes` |
| `ajustesDePresentacion` | `GET /consultorios/{c}/presentaciones/{p}/ajustes` |
| `darDeBajaSaldoDeObligacion` | `POST /consultorios/{c}/obligaciones/{o}/baja-de-saldo` |

Campos nuevos: `Presentacion.totalRetenido`, `PresentacionItem.importePagado` e `importePendiente`
(deducidos del estado), `PagoDeFinanciador.ingresoId`. Todo exige `cobro:register` en la sede.

- **Ingreso:** todo o nada, en una transacción. Lo imputado tiene que **sumar** lo ingresado (400 si
  no). Cada parte es un pago con su asiento de caja, por el mismo `FinanciadorPagoService.registrar`.
- **Estado de cuenta:** de toda la organización, como la cuenta corriente. Tramos fijos por días desde
  la presentación: hasta 30, 31 a 60, 61 a 90, más de 90.
- **Baja de saldo:** sólo una deuda de financiador, cobrada en parte y fuera de toda liquidación viva.
  Queda `PAGADA` con saldo cero y el importe resignado en `saldo_dado_de_baja`.

## 5. Design challenge

1. **Ownership.** Todo es de `billing`. Ninguna tabla nueva la toca otro módulo.
2. **Ciclos.** Sin aristas nuevas.
3. **Tenant.** `presentacion_ajuste` lleva `organization_id` y su índice lo incluye.
4. **Reglas maestras.** Obligación, cobro y caja siguen separados: el ingreso asienta caja, no salda
   obligaciones; eso pasa al cerrar. La retención no es un cobro.
5. **Baja lógica.** Nada se borra. La baja de saldo no borra la deuda: la salda y guarda cuánto se resignó.
6. **Contrato.** Aditivo. `total_retenido` cambia la fórmula del saldo, que ahora documenta la retención.
7. **Ruta crítica.** Se apoya en 07.04 y 07.04b, en `main`.
8. **El caso que rompe el diseño.** Un ingreso repartido en dos liquidaciones donde la segunda parte
   supera su saldo: sin transacción única quedaría media transferencia registrada con su asiento en
   caja. Es todo o nada, y `LiquidacionIngresoIT` lo prueba contra el motor. Otro: una edición con una
   foto vieja de la liquidación que pise `total_retenido`; `Presentacion` ya es `@DynamicUpdate` por el
   mismo riesgo con `total_cobrado`.

## 6. Límites declarados

- **No hay pago de más.** Un ingreso mayor que lo que deben las liquidaciones elegidas se rechaza: lo que
  sobra se imputa a otra liquidación en el mismo ingreso. No existe "saldo a favor" de la obra social.
- **No se anula un pago ni una retención.** Un error se compensa revirtiendo el movimiento de caja, como
  hasta ahora; el total de la liquidación no baja. Queda para una etapa propia.
- **Cheque** no es un medio aparte: se carga como "Otro" con el número en el comprobante. Agregarlo toca
  cinco CHECK compartidos con los cobros.
- **El ingreso es de una sede.** Reparte entre liquidaciones de la sede donde se carga.
- La deuda con saldo dado de baja queda `PAGADA`; el importe resignado no viaja en `ObligacionResponse`.
- El CSV de la liquidación no incluye retenciones.
- El reporte de financiadores (M23) sigue mostrando presentado, debitado, cobrado y pendiente; lo
  retenido se ve en el estado de cuenta.
