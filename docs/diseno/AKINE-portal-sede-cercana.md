# AKINE — La sede más cercana en el portal del paciente

> Diseño corto, aprobado por el usuario el 08/12/2026. Contrato **0.225.0**, sin migración.
> Se apoya en el portal del paciente (`AKINE-portal-del-paciente.md`) y en la ubicación de la
> sede (V140, Leaflet + OpenStreetMap).

## Para qué

En un centro con varias sedes, el paciente que reserva desde el portal sólo veía el nombre de cada
sede. Ahora ve dónde queda cada una y puede elegir la que le queda más cerca.

## Enfoques considerados

| Enfoque | Qué tiene | Por qué sí o no |
|---|---|---|
| A. Dirección y "Cómo llegar" | Tarjeta por sede con su dirección y un enlace a la app de mapas | No pide permisos, pero el paciente tiene que saber qué le queda cerca |
| B. A + ordenar por cercanía | Botón que pide la ubicación al navegador y ordena las sedes con "a X km" | Responde la pregunta sin guardar nada en el servidor |
| **C. B + mapa embebido** (elegido) | Además, un mapa con un pin por sede y el punto del paciente | Lo eligió el usuario: es lo más visual. A 375 px el mapa arranca cerrado |

## Qué se hizo

- **Backend (`portal`).** `PortalOfertaResponse` suma `latitud` y `longitud` junto a la `direccion`
  que ya traía. Salen de `ConsultorioSnapshot`, que las entrega **ya filtradas**: si la sede eligió
  no publicar su dirección (`direccion_publica = false`) las tres llegan nulas y no viajan
  (`non_null`). Es un cambio aditivo.
- **Web, paso "Servicio" de Reservar** (sólo con dos sedes o más, como las pastillas de antes):
  - Las pastillas de sede pasan a ser tarjetas: nombre, dirección, distancia si se conoce y
    "Cómo llegar", que abre Google Maps (app del teléfono) en el punto o, sin punto, buscando la
    dirección. Tocar la tarjeta filtra los servicios, igual que antes. "Todas las sedes" sigue.
  - "Ordenar por cercanía" pide `navigator.geolocation`. La distancia es en línea recta (haversine)
    y se calcula en el navegador: **la ubicación del paciente nunca sale del dispositivo**. Si no da
    permiso o el navegador no puede, un aviso lo dice y las tarjetas quedan en su orden.
  - `app-mapa-de-sedes` (`features/portal/components`): un pin por sede con coordenadas, la elegida
    resaltada con el color de acción del centro, y el punto del paciente si compartió la ubicación.
    Tocar un pin elige la sede. Reusa la hoja de `app-mapa-de-ubicacion` (pin, controles, oscuro) y
    baja Leaflet recién al mostrarse.
  - Menos de 48 rem de ancho: el mapa arranca cerrado detrás de "Ver en el mapa", para no empujar
    la lista de servicios fuera de la pantalla. Desde 48 rem queda siempre a la derecha de las tarjetas.

## Fuera de alcance

- Distancia por calle o tiempo de viaje: necesita un servicio de rutas.
- Guardar la ubicación del paciente o recordar la sede preferida.

## Decisiones del implementador

- Las sedes sin coordenadas quedan al final cuando se ordena, en el orden en que llegaron, y no
  aparecen en el mapa. Si ninguna sede tiene coordenadas, no hay botón de cercanía ni mapa.
- "Cómo llegar" usa Google Maps y no OpenStreetMap: es el enlace que abre la app de mapas en
  Android e iOS sin pedir nada más.
- El mapa no se mueve al elegir una sede (sólo resalta el pin); reencuadra al cargar y cuando
  aparece la ubicación del paciente.
