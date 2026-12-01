# AKINE — Coberturas por reglas: arancel por práctica y coseguro

> Requerimiento del usuario del 30/11/2026 ("Aranceles, coberturas de obras sociales / prepagas y
> coseguro"), en cuatro fases con aprobación entre cada una. Este documento cubre la **fase 2
> (backend)**: migración `V65`, contrato `0.208.0`. Decisiones D1 a D11 aprobadas el 30/11.

## 1. Qué cambia

```
Coseguro = arancel de la práctica − lo que paga la obra social      (nunca negativo)
```

| | Hasta `V64` (obras sociales simples, `V39`–`V43`) | Desde `V65` |
|---|---|---|
| Precio (A) | De la oferta, por sede, con vigencia | `practica_arancel`: uno por práctica y organización |
| Lo que paga la obra social (B) | Monto fijo en `convenio_arancel`, con plan obligatorio | `regla_cobertura`: TOTAL, PORCENTAJE, MONTO o NO_CUBRE; plan, práctica y sede opcionales |
| Elección | Convenio de sede sobre el del plan; arancel de oferta sobre el general | Exclusión gana; si no, la más específica (plan 4 + práctica 2 + sede 1) |

**La fase 2 es aditiva.** El devengo del cierre y la recepción siguen leyendo `convenio_arancel` y
el precio de la oferta: `CotizadorDeAtencion` no se tocó. El corte es la fase 4, junto con la foto
en la obligación. Motivo: sin la pantalla (fase 3) nadie puede cargar reglas, y un `main` que
devenga con reglas que no se pueden cargar no es desplegable.

## 2. Modelo

- **`practica_arancel`** (`organization_id`, `practica_id`, `servicio_id`, `importe`). Tabla aparte
  porque hay prácticas globales (`practica.organization_id` nulo) y el precio es de cada centro.
  Lleva también el **servicio de la práctica** en esa organización: la decisión D2 hablaba de una
  tabla `practica_servicio`; quedó como columna porque las dos cosas se cargan juntas y una práctica
  sin arancel no aparece en la pantalla. Sin baja lógica ni historial: es el valor actual, y lo ya
  atendido guarda su copia.
- **`regla_cobertura`** (`financiador_id`, `plan_id?`, `servicio_id`, `practica_id?`,
  `consultorio_id?`, `tipo`, `valor?`, `vigencia_desde`, `vigencia_hasta?`). Sin baja: una regla
  mal cargada se edita, y una que deja de valer se cierra con `vigencia_hasta`.
- **Siembra.** `V65` carga `practica_arancel` desde la práctica **principal** de cada oferta activa
  con precio (precio particular vigente o precio base). Si dos sedes la cobran distinto queda el de
  la sede de menor id. Las reglas **no** se siembran desde `convenio_arancel`: se sembrarán en el
  corte de la fase 4, con los datos de ese día.
- El convenio sigue como está (D3): requisitos de orden, autorización y credencial, y tope de
  sesiones por mes.

## 3. Una sola regla de cálculo

`contracting.spi.ResolutorDeCobertura` es puro: recibe las reglas de un financiador, el plan, el
servicio, la práctica, la sede, la fecha y el arancel, y devuelve arancel, lo que paga la obra
social, coseguro, porcentaje y la regla aplicada. Importes con 2 decimales, half-up; el único
redondeo es el del porcentaje.

`contracting.spi.CoberturaPorReglasDirectory` lee el arancel y las reglas y lo llama. Lo usan la
pantalla Coberturas (`CoberturasService`) y, desde la fase 4, el registro de la prestación. La
vista previa del formulario (`POST …/simular`) usa el mismo resolutor: el frontend no calcula.

## 4. API (`0.208.0`, aditivo, 7 operaciones)

| Operación | Ruta |
|---|---|
| `listFinanciadoresDeCoberturas` | `GET /coberturas/financiadores` |
| `resolverCoberturaDePracticas` | `GET /coberturas/practicas?financiadorId&planId&consultorioId&fecha` |
| `definirArancelDePractica` | `PUT /coberturas/practicas/{practicaId}/arancel` |
| `listReglasDeCobertura` | `GET /financiadores/{id}/reglas-de-cobertura` |
| `createReglaDeCobertura` | `POST /financiadores/{id}/reglas-de-cobertura` |
| `updateReglaDeCobertura` | `PUT /financiadores/{id}/reglas-de-cobertura/{reglaId}` |
| `simularReglaDeCobertura` | `POST /financiadores/{id}/reglas-de-cobertura/simular` |

Leer exige `convenio:read`; escribir, `convenio:manage`. Problem type nuevo:
`regla-cobertura-solapada` (409). Plan de otra obra social, práctica de otro servicio, valor fuera
de rango y vigencia invertida responden 400 con el motivo.

## 5. Design challenge

1. **Ownership.** Las dos tablas son de `contracting`. `offering` suma `spi.ServicioDirectory`
   (sólo lectura de sus propios servicios).
2. **Ciclos.** `contracting → offering.spi`, `resource.spi` y `organization.spi` ya existían.
   `ModuleArchitectureTest` pasa.
3. **Tenant.** Las dos tablas llevan `organization_id`, primero en el unique y en los índices.
   `EsquemaMultiTenantIT` pasa.
4. **Reglas maestras.** No toca obligación, cobro ni caja. Cobertura del paciente ≠ regla del centro.
5. **Baja lógica.** No se borra nada. Los precios de las ofertas y `convenio_arancel` quedan intactos.
6. **Contrato.** Aditivo.
7. **Ruta crítica.** Financiadores, planes, prácticas, servicios y sedes existen.
8. **El caso que rompe el diseño.** Dos altas simultáneas de la misma regla. Ningún índice expresa
   una intersección de períodos: las escrituras de un financiador se serializan con su fila tomada
   `FOR UPDATE`, en `READ_COMMITTED` y antes de leer las reglas. `CoberturasIT.carrera`: de cuatro
   altas entra una. Otro caso: mover una práctica de servicio dejaría sus reglas puntuales
   apuntando a un servicio que ya no es el suyo; se rechaza mientras tenga reglas propias.

## 6. Límites declarados

- El devengo y la recepción todavía no usan las reglas (fase 4). Hasta entonces la pantalla y la
  deuda pueden no coincidir: no se despliega la fase 3 sin la 4.
- La siembra de aranceles se probó en vacío (los IT) y como consulta contra una base local con
  datos; no tiene un IT de migración con datos.
- "Hoy" es el de la zona de la organización, no el de cada sede.
- Una práctica sin oferta que la declare como principal no se siembra: se suma con
  `definirArancelDePractica`, que la pantalla de la fase 3 todavía no ofrece para prácticas nuevas.
- El nombre de la práctica se edita por el catálogo (`catalogo:manage`), no por estos endpoints (D8).

## 7. Tests

`ResolutorDeCoberturaTest` (los 12 casos del requerimiento y los criterios 1, 7 y 9),
`CoberturasIT` (contra PostgreSQL: criterios 1, 3, 4, 5 y 6, y la carrera) y
`CoberturaControllerTest`. El criterio 2 (la prestación conserva sus valores) y el 8 (búsqueda por
plan en pantalla) son de las fases 4 y 3.
