# Generar reporte con IA (fase 1)

> 09/12/2026. Pedido del usuario: al lado de "Generar reporte", un botón que deje escribir el
> pedido con palabras ("turnos de los últimos 5 días", "lo cobrado este año") y arme el reporte.

## Qué hace

La IA **sólo completa los filtros** de la pantalla de Reportes: qué reporte, desde y hasta. El
reporte se genera después con el mismo `GET` de siempre, con los permisos y recortes de siempre.
El modelo nunca ve ni calcula un número: no puede inventar uno.

```
texto ──► POST /consultorios/{c}/asistente/reportes/interpretar
              │ 1. interruptor, función ASISTENTE del centro, asistente:use, sede (igual que el asistente)
              │ 2. período por reglas fijas si el texto lo trae ("últimos 5 días", "este año"...)
              │ 3. un turno de Claude con una sola herramienta, elegir_reporte {codigo, desde, hasta, entendido}
              │ 4. validación: código del catálogo, fechas ISO, desde <= hasta, hasta 366 días
              ▼
        {reporte, desde, hasta, entendido}  ──► la pantalla completa el formulario y genera
```

Si el modelo no entiende (no llama la herramienta, o elige algo inválido), la respuesta trae
`reporte = null` y `entendido` dice qué faltó; la pantalla lo muestra y no genera nada.

## Fuera de la fase 1

- "Los 3 mayores", "mayores a $X", "juntos" (orden, tope y filtros sobre las filas, varios
  reportes a la vez): fase 2.
- **Reportes de una persona**: los reportes no muestran personas a propósito (privacidad, M23).
  Pedirlo es una decisión de producto pendiente: con qué permiso y con qué auditoría.

## Desafío del diseño

1. **Ownership**: sin tablas nuevas. El endpoint vive en `assistant`, dueño de la IA del centro
   (clave, cupo, interruptor, auditoría). El catálogo de reportes que ve el modelo es una
   constante de `assistant`; un test lo compara con `ReporteCode`.
2. **Ciclos**: `assistant` no importa `reporting` (hoy `reporting` → `assistant.spi`). Por eso el
   catálogo es texto y no el enum; ArchUnit sigue sin ciclos.
3. **Tenant**: la sede se busca en la organización del contexto (404 si es de otra); la clave y el
   cupo son los del centro.
4. **Reglas maestras**: el catálogo describe Turnos y Sesiones como cosas distintas, y Deuda, Cobro
   y Caja también; el modelo elige el reporte, no suma conceptos.
5. **Baja lógica**: no escribe nada salvo la auditoría y el consumo de IA.
6. **Contrato**: aditivo, una operación nueva (`interpretarPedidoDeReporte`).
7. **Ruta crítica**: usa piezas que ya están en producción (proveedor por centro, cupo, reporte).
8. **El caso que rompe**: un texto que pide otra cosa ("borrá los turnos de ayer") o que intenta
   cambiar las instrucciones. El modelo sólo tiene una herramienta de elegir filtros y la salida se
   valida contra el catálogo y un rango de fechas: lo peor que pasa es un reporte que no era, que el
   usuario ve con su permiso de siempre. Un texto con nombres viaja al proveedor como cualquier
   pregunta del asistente, y la auditoría no guarda el texto.
