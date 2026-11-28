# AKINE — Recepción: cobro antes de atender y documento oficial de la prestación

> Estado: en implementación, rama `akine-recepcion-cobro` (28/11/2026). Reserva **`V57`**, **`V58`** y
> contrato **0.202.0**. Requerimientos: `AKINE/REQUERIMIENTOS-faltantes-27-11.md` §5 (RQ-REC-01 a 13).

## 1. Por qué

En la reunión de tesis quedó fijado el orden del flujo del paciente: **llega, se registra, se le cobra y
recién después se atiende**. El sistema hacía tres cosas distintas:

- El prepago era una política **por servicio** y sólo avisaba.
- Con cobertura la recepción no sabía cuánto cobrar: el coseguro se calculaba al cerrar la sesión.
- El papel que trae el paciente de su obra social se subía al legajo y después se vinculaba a la orden
  desde otra pantalla, eligiéndolo de una lista.

## 2. Decisiones del usuario (28/11/2026)

| Tema | Decisión |
|---|---|
| Cobro previo | **Configurable por centro**, no por servicio |
| Documento de la obra social | Se adjunta **directo a la prestación**; **una sola copia**, compartida con el legajo |
| Prestación sin documento | **Sólo avisa**: no bloquea atender ni presentar |

## 3. Cobro previo por centro (`V57`)

`organization_recepcion.cobro_previo`, una fila por centro, sin fila = `APAGADO`:

| Modo | Qué hace la recepción |
|---|---|
| `APAGADO` | Nada |
| `AVISO` | Muestra el cobro pendiente y deja seguir; queda escrito en el evento de espera |
| `OBLIGATORIO` | Pasar a la sala de espera sin anticipo responde 409 `cobro-previo-pendiente` |

- `oferta_servicio_consultorio.exige_prepago` **ya no se consulta**. La columna y su endpoint quedan; el
  centro que tenía alguna oferta con prepago arranca en `AVISO`, que es lo que ese prepago hacía.
- La excepción: quien tiene `consultorio:manage` repite el pedido con `motivoSinCobro` y pasa igual; el
  evento guarda `SIN_COBRO_AUTORIZADO: <motivo>`. **Criterio provisorio**: la matriz no tiene fila.
- Lo lee cualquier miembro (`GET /organizations/{orgId}/recepcion`); lo cambia `tenant:update`.

### Dónde bloquea, y dónde no

Bloquea **el paso a la sala de espera**, que es el acto del mostrador. **No bloquea abrir la Sesión**:
DP-05 dice que recepción y atención son dos actos de dos personas y ninguno condiciona al otro. Un
profesional puede atender a alguien que no pasó por la sala; el cobro queda pendiente y visible.

## 4. Cuánto se cobra al llegar (RQ-REC-02)

| Recepción | Importe sugerido | Concepto |
|---|---|---|
| Sin validar, o Particular | Precio del centro | `PARTICULAR` |
| Validada con cobertura | `CotizadorDeAtencion.cotizar(...).aCobrarAlPaciente` | `COSEGURO` |
| Con cobertura pero la regla termina en particular (tope mensual, sin convenio) | Precio del centro | `PARTICULAR` |
| Con cobertura y el paciente paga cero | — (`NO_EXIGIDO`) | — |

Es **la misma regla que el devengo del cierre**: `CotizadorDeAtencion` ya era "la única copia" y sólo la
usaba el asistente. `scheduling` no puede importar `billing` (cerraría `billing → encounter → scheduling`),
así que declara `scheduling.spi.ImporteDeRecepcionProbe` y `billing` lo implementa, como ya pasa con
`PrepagoDeTurnoProbe`.

El cobro sigue siendo el anticipo de E-6 (`turnoId` en el registro de cobro) y se imputa solo al cerrar.
**Si lo cobrado difiere de lo devengado** —cambió la práctica, se alcanzó el tope entre la llegada y el
cierre— la diferencia queda como saldo a favor o como deuda del paciente, que ya se ven en sus pagos
(RQ-REC-05 queda cubierto sin código nuevo).

## 5. Documento oficial de la prestación (`V58`)

- El archivo va a `adjunto_administrativo` (tres categorías nuevas: `ORDEN_MEDICA`, `BONO`,
  `PLANILLA_ASISTENCIA`). **No hay un tercer almacén.**
- `documento_prestacion` es el **vínculo**: adjunto + turno y/o sesión, y opcionalmente la orden o la
  autorización que respalda. Si la orden no tenía documento, queda vinculada en el mismo paso.
- Lo sube quien tiene `paciente:manage`, `turno:manage` **o** `sesion:register`: el profesional lo adjunta
  desde la atención sin permisos de padrón. Es un documento administrativo, no entra en la historia
  clínica.
- Quitarlo da de baja el vínculo con motivo; el archivo queda en el legajo.
- En la liquidación cada renglón lleva `documentoOficial` (sí / no): aviso, nunca bloqueo.

## 6. Design challenge

1. **Ownership.** `organization_recepcion` es de `organization`; `documento_prestacion` es de `person`,
   dueño del adjunto, la orden y la autorización. Ningún otro módulo las escribe.
2. **Ciclos.** `scheduling → organization.spi` ya existía. `billing → scheduling.spi` ya existía.
   `billing → person.spi` ya existía. Ninguna arista nueva; `ModuleArchitectureTest` en verde.
3. **Tenant.** Las dos tablas llevan `organization_id`; el unique de la primera es por organización.
   `documento_prestacion` guarda `turno_id` y `sesion_id` sin FK (son de otros módulos) y toda consulta
   filtra por organización.
4. **Reglas maestras.** Obligación, cobro y caja siguen separados: la recepción **cotiza y avisa**, cobrar
   es otro acto y la deuda nace igual al cerrar. Recepción y Sesión siguen separadas (§3).
5. **Baja lógica.** El vínculo se da de baja con motivo; el archivo no se borra.
6. **Contrato.** Aditivo salvo un punto declarado: `pasarAEsperaRecepcion` cambia el nombre del schema
   del cuerpo (`TransicionDeRecepcion` → `PasarAEspera`, mismo campo obligatorio más uno opcional).
   Cambio de conducta visible: con `OBLIGATORIO`, un 409 nuevo donde antes había 200.
7. **Ruta crítica.** Cotizador, anticipo por turno, imputación al cierre y adjuntos existen desde E-6,
   obras sociales simples y 03.02.
8. **El caso que rompe el diseño.** El paciente paga el coseguro al llegar y la sesión cierra como
   particular porque esa misma mañana otra sesión suya agotó el tope mensual. La cotización era una
   foto; el cierre devenga el precio completo, el anticipo se imputa y **queda deuda por la diferencia**.
   No se pierde plata ni se corrompe nada; sí hay que cobrar el resto. Se muestra, no se evita.

## 7. Límites declarados

- La agenda del día cotiza con una consulta por turno validado con cobertura y sin anticipo. Son pocos
  por pantalla; si pesa, se pasa a lote.
- Antes de la llegada el importe se lee "si se atiende como particular", aunque el turno tenga cobertura
  elegida al reservar. Igual que hoy.
- El permiso de la excepción (`consultorio:manage`) y el del documento (cualquiera de tres) no tienen
  fila en la matriz §32: a confirmar.
- Un documento subido sólo con `turnoId` no aparece en `documentoOficial` de la liquidación salvo por la
  autorización que consumió la sesión. La pantalla de atención manda `sesionId`.
