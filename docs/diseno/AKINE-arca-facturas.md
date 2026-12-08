# AKINE — ARCA, fase 2: factura electrónica de los cobros al paciente

> 08/12/2026. Sigue a `AKINE-arca.md` (fase 1: configuración). Decisiones del usuario del 08/12: se
> facturan **los cobros al paciente** (las presentaciones a obras sociales siguen con la factura
> registrada a mano) y **el centro elige** si cada cobro se factura solo o a demanda; por defecto, a
> demanda. Todo tiene que funcionar **simulado**: no se homologa.

## 1. Intención

Que el cobro de mostrador salga con su factura electrónica autorizada (CAE), el PDF con el QR que pide
ARCA (RG 4892) y, si el cobro se anula, la nota de crédito que la cancela. Hoy el cobro sólo tiene un
número de recibo interno por sede (`cobro.comprobante_numero`), que sigue igual: el recibo no es la factura.

## 2. Objetivos, no objetivos y antiobjetivos

- **Objetivos:** factura C (monotributo/exento) o B (responsable inscripto) por cobro, a consumidor final
  identificado con el DNI del paciente si lo tiene; nota de crédito asociada; PDF con QR; emisión
  automática opcional; reintento de una emisión rechazada; todo en el ambiente SIMULADO.
- **No objetivos:** facturar presentaciones a financiadores, factura A, IVA discriminado, receptor con
  CUIT propio (empresa que paga por el paciente), facturas manuales sin cobro, envío por correo, libro IVA.
- **Antiobjetivos:** que una falla de ARCA haga fallar el cobro o la anulación; dos comprobantes con el
  mismo número; una factura sin su nota de crédito cuando el cobro se anuló.

## 3. Enfoques

| Enfoque | Por qué no / sí |
|---|---|
| A. Emitir dentro de la transacción del cobro | Una caída de ARCA (o su latencia, hasta 20 s) tumba el cobro de mostrador. Rompe un antiobjetivo |
| **B. El comprobante nace PENDIENTE y se autoriza después del commit** | **Elegido.** El cobro no depende de ARCA. Si ARCA rechaza o no responde, queda `RECHAZADO` con el motivo y se reintenta. A demanda es el mismo camino, disparado por el botón |
| C. Cola con worker programado | Robusto pero agrega un job y su runbook para un volumen de mostrador; B con reintento manual alcanza |

## 4. Diseño

**Propiedad.** `billing` es dueño de `comprobante_fiscal` (la factura es de un cobro). La autorización
la da `organization.spi.ArcaDelCentro` (nuevo), que conoce la configuración, el ticket y el numerador.
`billing → organization.spi` ya existe: no hay arista nueva.

**Tabla `comprobante_fiscal` (V85):** `organization_id`, `consultorio_id`, `cobro_id`, `clase`
(`FACTURA`/`NOTA_DE_CREDITO`), `comprobante_asociado_id` (la factura que cancela la NC), `estado`
(`PENDIENTE`/`AUTORIZADO`/`RECHAZADO`/`CANCELADO`; `CANCELADO` es la factura que nunca se autorizó
de un cobro que se anuló: no tiene número ni necesita NC), `ambiente`, `cuit_emisor`, `punto_venta`, `tipo_comprobante`
(6/8/11/13), `numero`, `fecha`, `importe`, `moneda`, `receptor_doc_tipo` (96 DNI / 99 CF),
`receptor_doc_nro`, `receptor_nombre`, `cae`, `cae_vence`, `detalle_rechazo`, `intentos`, versión y
auditoría. Índices únicos parciales: una factura no cancelada por cobro; una NC por factura; `(organization_id,
ambiente, cuit_emisor, punto_venta, tipo_comprobante, numero)` como respaldo del numerador. La fila
nace con un `INSERT ... ON CONFLICT DO NOTHING` sobre el índice parcial, así el doble clic no choca.

**Numeración.** ARCA numera por CUIT + punto de venta + tipo. Real: `FECompUltimoAutorizado + 1` bajo el
lock de la fila `organization_arca` (`FOR UPDATE`), así dos emisiones del mismo centro se serializan.
Simulado: la ARCA simulada lleva su propio registro, `arca_simulada_numero (cuit, punto_venta,
tipo_comprobante, ultimo)`, sin `organization_id` porque emula al servicio de ARCA, que numera por CUIT
(exceptuada en `EsquemaMultiTenantIT`); el centro pide `ultimoAutorizado + 1` igual que en real. El número se pide **dentro** de la autorización, nunca antes: un rechazo no consume número.

**CAE simulado:** 14 dígitos derivados del comprobante, vence a los 10 días. El PDF dice "Comprobante
simulado — sin validez fiscal" en ese ambiente.

**Importes.** Factura C: `ImpNeto = ImpTotal`. Factura B: las prestaciones de salud están exentas de IVA,
así que `ImpOpEx = ImpTotal` y sin alícuotas. Concepto 2 (servicios), fechas de servicio y vencimiento =
fecha del cobro. `CondicionIVAReceptorId = 5` (consumidor final, RG 5616).

**Emisión.** Dos transacciones propias (`REQUIRES_NEW`): la primera asegura la fila `PENDIENTE`; la
segunda, en `READ_COMMITTED`, toma el comprobante `FOR UPDATE`, relee el cobro (anulado → `CANCELADO`),
pide la autorización (que toma `organization_arca` `FOR UPDATE`: orden comprobante → configuración) y
guarda `AUTORIZADO` o `RECHAZADO`. `ArcaDelCentro.autorizar` devuelve un resultado sellado y no lanza,
para no marcar la transacción como rollback-only. Corre sincrónica: no hay cola ni job.

**Automática.** `organization_arca.facturar_cobros_automaticamente` (default falso). `CobroService` y
`CobroPosteriorService` publican `CobroRegistrado` / `CobroAnulado` dentro de su transacción, y
`FacturacionAutomatica` los escucha con `@TransactionalEventListener(AFTER_COMMIT)`; cualquier falla se
loguea y no afecta al cobro, que ya está commiteado. Al anular un cobro con factura `AUTORIZADO`, igual con la NC (siempre, sea la
facturación automática o no: una factura viva de un cobro anulado es el antiobjetivo).

**Operaciones (contrato 0.224.0):**
- `POST /consultorios/{c}/cobros/{id}/factura` — emite (o reintenta la rechazada). `cobro:register`.
- `POST /consultorios/{c}/cobros/{id}/factura/nota-de-credito` — emite la NC (o reintenta). `cobro:register` y `caja:operate`, como anular.
- `GET /consultorios/{c}/cobros/{id}/comprobantes` — factura y NC del cobro.
- `GET /consultorios/{c}/comprobantes-fiscales/{id}/pdf` — PDF.
- `GET /consultorios/{c}/comprobantes-fiscales` — listado paginado por fecha (para la caja y un futuro libro).
- `facturarCobrosAutomaticamente` en `ConfiguracionArca` / `UpdateArcaRequest` (aditivo, opcional en el PUT).
- Problem types nuevos: `arca-no-configurada` (409 al facturar sin ARCA lista) y `cobro-no-anulado`
  (409 al pedir la NC de un cobro vigente). Un rechazo de ARCA **no** es error HTTP: 200 con la factura
  `RECHAZADO` y su `detalleRechazo`.

**PDF:** PDFBox (ya está), una página A4: emisor (razón social, CUIT, condición IVA, domicilio), letra
y código, número `00003-00000012`, fecha, receptor, detalle "Prestaciones de salud" con el importe,
total, CAE y vencimiento, y el QR (ZXing `core`, dependencia nueva) con
`https://www.afip.gob.ar/fe/qr/?p=<base64 del JSON RG 4892>` (la URL que publica la RG 4892).

## 5. Design challenge

1. **Ownership** — `comprobante_fiscal` es de `billing`; `arca_simulada_numero` de `organization` (la ARCA simulada). Nadie más las toca.
2. **Ciclos** — `billing → organization.spi` ya existe; `organization` no conoce `billing`.
3. **Tenant** — `comprobante_fiscal` lleva `organization_id` y sus uniques lo incluyen. `arca_simulada_numero`
   no: emula al servicio externo, que numera por CUIT; está exceptuada en `EsquemaMultiTenantIT`.
4. **Reglas maestras** — Cobro ≠ factura ≠ caja: la factura documenta un cobro, no mueve caja ni deuda.
5. **Baja lógica** — nada se borra; la factura se cancela con NC, nunca se anula ni se edita.
6. **Contrato** — aditivo (operaciones nuevas, un campo opcional).
7. **Ruta crítica** — se apoya en cobro (07.02) y en la fase 1. Completo.
8. **El caso que rompe** — doble clic en "Facturar" mientras corre la automática: la segunda ve la
   factura viva (unique por cobro) y devuelve la existente. Anulación del cobro mientras la factura se
   autoriza: el lock del comprobante serializa; si la anulación llega antes, la factura queda `CANCELADO`
   sin número; si llega después, la NC sale contra la factura autorizada. Rechazo a mitad de camino: el número no se consumió porque se pide dentro de la llamada.
