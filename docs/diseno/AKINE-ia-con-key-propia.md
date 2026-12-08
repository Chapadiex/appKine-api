# IA en tres niveles: sin IA, con tu key, integrada

Fecha: 06/12/2026. Migración **V82**, contrato **0.220.0**. Repos: `appKine-api` y `appKine-web`.

> **Alcance recortado el 06/12/2026, por pedido del usuario: sólo la venta.** Entra el nivel en la
> contratación, el precio, la landing, `/prueba`, `/comprar` y la consola de plataforma (precios,
> alta de centro, suscripción, pedidos de prueba y de cambio de plan, listado con `iaPropia`, reporte).
> **No entra** guardar la key del centro ni que la IA la use (§5 y §6 de abajo, la tabla
> `organization_ia_clave` y los problem types `ia-sin-clave`, `ia-proveedor-del-centro` y
> `cifrado-no-configurado`): un centro con `IA_PROPIA` hoy usa la IA integrada. Queda como etapa
> siguiente, con este diseño como punto de partida.

## 1. Intención

Hoy la IA es un adicional sí/no de +US$ 15 por mes. Lo que cuesta por uso es la generación de texto
con Claude, que paga AKINE. El usuario quiere una opción intermedia y más barata, donde el centro
pone su propia API key y paga él los tokens:

| Nivel | Precio | Quién paga la generación |
|---|---|---|
| **Sin IA** | US$ 0 | — (no hay IA) |
| **Con IA (tu key)** | US$ 5 por mes | el centro, con su key |
| **Con IA (integrada)** | US$ 15 por mes | AKINE, como hoy |

## 2. Objetivos, no objetivos, antiobjetivos

**Objetivos**
- La landing ofrece los tres niveles y suma el precio en las tarjetas, en `/prueba` y en `/comprar`.
- El centro con "tu key" carga en Organización → Inteligencia artificial su proveedor (Anthropic o
  compatible con OpenAI), modelo y key. La key se guarda cifrada y la API nunca la devuelve.
- Con "tu key", **toda generación de texto** usa el proveedor del centro: el asistente (agente), la
  propuesta del dictado, las sugerencias de evolución y la respuesta de la biblioteca.

**No objetivos (decisión del usuario, enfoque A)**
- La **transcripción** del dictado (Whisper) y los **embeddings** de la biblioteca siguen en el
  servidor de AKINE en los tres niveles. Anthropic no tiene API para ninguno de los dos, y en el
  servidor no cuestan por uso. Que una key compatible con OpenAI también transcriba y reindexe
  (enfoque B) queda para después y no requiere rehacer nada.
- El analizador de evolución (fase 1) no usa modelo: son reglas. No cambia.

**Antiobjetivos**
- Que un centro de US$ 5 termine consumiendo la key de AKINE: con "tu key" **no hay respaldo** a
  la IA de AKINE. Si la key del centro falla, la función falla con un mensaje que lo dice.
- Que la key aparezca completa en una respuesta, un log, la auditoría o un correo.

## 3. Enfoques considerados

- **A (elegido):** la generación por la key; transcribir y vectorizar quedan locales para todos. Cubre
  todo lo que cuesta, anda igual con los dos proveedores y no saca datos nuevos del servidor salvo el
  texto que el centro decidió mandar a su proveedor.
- **B:** A + con key compatible transcribe por `/v1/audio/transcriptions` y reindexa la biblioteca
  por `/v1/embeddings` (768 dimensiones). Suma un worker de reindexado y sus estados. Doble trabajo.
- **C:** todo por la key, sin respaldo local. Con Anthropic no habría dictado ni biblioteca:
  descartado.

## 4. Modelo de la contratación (backend)

**Decisión de diseño (de Claude): el nivel se expresa como adicional, no como campo nuevo.** El enum
`organization.spi.Adicional` ya viaja como lista en 32 archivos: contratación, compra directa,
intento de pago, pedido de cambio de plan, consola de plataforma. Se agrega **`IA_PROPIA`** al lado
de `IA` (que pasa a significar "integrada"). El cambio en el contrato es aditivo (minor).

- `IA` e `IA_PROPIA` son **excluyentes**: pedir las dos da 400 con mensaje propio, en todo request que
  lleve `adicionales` (contratación, compra directa, pedido de cambio de plan).
- Nivel derivado: ninguna de las dos → Sin IA; `IA_PROPIA` → tu key; `IA` → integrada.
- `ServicioContratadoInterceptor`: los controllers del adicional de IA pasan con cualquiera de las dos.
- Precio: fila `ADICIONAL / IA_PROPIA` en `precio`. `PrecioService` la acepta como **opcional** en cada tanda (vigentes por clave: queda la última cargada), para no
  romper las tandas existentes. El cotizador suma la que corresponda.
- `ReportePlataformaService.porIa`: tres cantidades, `SIN_IA`, `CON_IA_PROPIA` y `CON_IA`.
- `SolicitudDePruebaRequest`: se agrega `nivelIa` opcional (`NINGUNA | PROPIA | INTEGRADA`).
  `interesaIa` queda, deprecado, y se deriva (`nivelIa != NINGUNA`) si viene sólo el nivel.

**V82:**
1. `ck_subscription_adicional` pasa a `IN ('IA', 'IA_PROPIA')`. Un unique parcial impide las dos
   en un mismo centro (o un trigger, si el unique no alcanza: lo decide quien implementa).
2. Si hay precio vigente de `IA`, inserta `ADICIONAL / IA_PROPIA` en **5,00** con el mismo
   `vigente_desde` y `cargado_por`, para que la tanda vigente siga completa. Es la única semilla de
   precio: la regla "los precios los carga la plataforma" sigue para los demás.
3. Tabla `organization_ia_clave` (una por centro):
   - `organization_id` (PK y FK), `proveedor` (`ANTHROPIC | COMPATIBLE`) y `modelo` (obligatorio);
   - `base_url`: obligatoria en COMPATIBLE y nula en ANTHROPIC;
   - `clave_cifrada` (texto `v1:iv:cifrado`) y `clave_final` (últimos 4 caracteres);
   - `actualizada_en` y `actualizada_por`, con `version` para el lock optimista.

## 5. La key del centro

**Cifrado:** AES-256-GCM con la clave del despliegue, igual que `CifradorDeTokens` de Telegram, pero
con otro prefijo de derivación (`akine-ia-clave:`). Se extrae un cifrador común a `platform`
(`platform.spi.cifrado`) y Telegram pasa a usarlo con su prefijo de siempre (los tokens existentes
siguen descifrando). Si la clave del despliegue no está configurada, guardar una key da 409
`cifrado-no-configurado`.

**API** (bajo el controller de funciones de IA, permiso `tenant:update`; leer con el permiso que hoy
lee las funciones):
- `GET /api/v1/organizations/current/ia/clave`: `{ proveedor, modelo, baseUrl, final: "…a1B2",
  actualizadaEn }`, o 404 si no hay. Nunca la key.
- `PUT` del mismo recurso: `{ proveedor, modelo, baseUrl?, clave? }` con `If-Match`/versión. Sin `clave`,
  conserva la guardada (cambiar el modelo sin volver a pegarla). La primera vez la clave es obligatoria.
- `DELETE`: borra la key. Las funciones vuelven a 409 `ia-sin-clave`.
- `POST .../ia/clave/prueba`: manda un pedido mínimo al proveedor con la key guardada (o con la que
  viene en el cuerpo, sin guardarla) y responde `{ ok, latenciaMs, detalle }`. El detalle del error
  se sanea: nunca repite la key.
- Auditoría: `IA_CLAVE_GUARDADA` y `IA_CLAVE_BORRADA` con proveedor, modelo y `final`.

`base_url` de COMPATIBLE: sólo `https`, salvo `localhost`/`127.0.0.1` en el perfil `local`. Si no, es
SSRF contra la red interna. Se valida al guardar.

## 6. Quién genera, por centro

Un **resolutor por centro** en `platform` (`ProveedorDeIaDelCentro`) responde, para el tenant
actual: "AKINE" o "propio con {proveedor, modelo, baseUrl, key en claro}". Para eso lee
contratación, por un puerto `spi` de `organization`, y la key, descifrada en memoria y nunca
cacheada en claro más allá del pedido.

- **`ModeloDeLenguaje`** (sugerencias, biblioteca, propuesta del dictado): un decorador por centro.
  Si el centro tiene `IA_PROPIA`, construye un cliente del proveedor del centro: Anthropic Messages
  o `/v1/chat/completions` compatible, con streaming en los dos porque la consulta de la biblioteca
  lo usa. Si no, delega en el Ollama de hoy.
- **`ProveedorDeAgente`** (asistente): con `IA_PROPIA`, `ProveedoresDelAgente` usa un
  `ClaudeProveedor` o `CompatibleOpenAiProveedor` armado con la configuración del centro, **sin
  alternativo**. Sin `IA_PROPIA`, como hoy.
- Telegram usa el agente y queda cubierto por lo mismo.
- `IA_PROPIA` sin key cargada → 409 **`ia-sin-clave`** en toda función de IA, con texto "Cargá la
  key de tu proveedor en Organización → Inteligencia artificial".
- Proveedor del centro caído o key inválida → 503 **`ia-proveedor-del-centro`**, con el detalle
  saneado (401 del proveedor: "la key fue rechazada"; 429: "tu proveedor limitó el uso").
- El cupo de concurrencia local (`ModeloConCupo`) no aplica al proveedor propio.

Las funciones siguen necesitando el interruptor del despliegue (`akine.*.enabled`) y el del centro
(`organization_ia`), y el consentimiento del ORG_ADMIN, como hoy.

## 7. Pantallas (web)

**Landing (`/`, sección Planes):** el interruptor "Sumar IA" se reemplaza por un control
segmentado de tres opciones, igual al de Servicios:

```
IA
[ Sin IA ] [ Tu key  +US$ 5 ] [ Integrada  +US$ 15 ]
```

Debajo va un renglón que explica la opción elegida. Para "tu key": "Usás la API key de tu
proveedor (Anthropic u OpenAI compatible); el consumo lo pagás vos". Las tarjetas suman el
adicional. En "Qué incluye", "tu key" e integrada listan las mismas funciones y "tu key" agrega
"con tu propia key". `ConIa` pasa de `'si' | 'no'` a `'no' | 'propia' | 'integrada'`. En `/comprar`
el parámetro `ia` acepta los tres valores, y los viejos `si`/`no` se leen como `integrada`/`no`.
`/prueba` precarga el nivel y lo manda como `nivelIa`.

**Organización → Inteligencia artificial:** con `IA_PROPIA`, una tarjeta "Tu proveedor de IA" va
arriba de las funciones:
- proveedor (Anthropic o compatible con OpenAI) y modelo (texto, con sugerencia según el
  proveedor), URL base sólo en compatible, y la key en un campo `password` que muestra
  "guardada, termina en a1B2" cuando ya hay una;
- botones **Probar** y **Guardar** y la acción **Borrar key**;
- el aviso "El texto que mandes a la IA va a tu proveedor con tu cuenta; AKINE no lo guarda allí".

Con `IA` (integrada), la tarjeta no aparece. Sin IA, la pantalla sigue como hoy.

**Consola de plataforma:** el formulario de precios suma "IA con tu key". En la suscripción y el
listado de centros, la IA se ve como "Tu key" o "Integrada".

**Suscripción / pedido de cambio de plan del centro:** el selector de IA pasa a los tres niveles.

## 8. Decisiones de Claude tras la revisión (a confirmar al leer)

1. **La key se carga en cualquier momento**, con `tenant:update`, aunque el centro todavía no tenga
   `IA_PROPIA`. Así quien pasa de integrada a "tu key" la deja lista antes de que se apruebe el cambio,
   y no se queda sin IA en el medio. El resolutor la usa **sólo** con `IA_PROPIA`. La tarjeta se ve
   con `IA_PROPIA` contratado o con un pedido de cambio pendiente hacia `IA_PROPIA`.
2. **Al dejar `IA_PROPIA`** (cambio a integrada o a sin IA, por contratación o pedido aprobado), la
   key **se borra**, con `IA_CLAVE_BORRADA` y motivo `CAMBIO_DE_NIVEL`. No se guarda el secreto de
   un tercero para un nivel que no se paga. Un centro suspendido o en sólo lectura **conserva** la key:
   no cambió de nivel.
3. **"Integrada" es exactamente lo de hoy:** agente con Claude de AKINE, y sugerencias, biblioteca y
   propuesta del dictado con el modelo del despliegue (Ollama). La rama "AKINE" del decorador delega.
4. **Proveedor compatible:** se asume chat completions con `tools`, streaming y
   `response_format: json_object`. Cuando la función pide JSON con esquema, el esquema va en el
   prompt y la respuesta se valida como hoy. En Anthropic, el JSON con esquema sale por una tool
   forzada. "Probar" hace una completion mínima. Si al proveedor le falta alguna capacidad, la
   función falla con 503 `ia-proveedor-del-centro`.
5. **`nivelIa` del pedido de prueba es informativo**, como `interesaIa`: la plataforma lo ve al
   dar de alta el centro y no configura nada solo.
6. **V82 también toca las columnas booleanas:** `intento_de_pago.ia`, `pedido_cambio_plan.ia` e
   `ia_anterior` pasan a guardar el nivel (`NINGUNA | PROPIA | INTEGRADA`, o una columna nueva al
   lado), y `solicitud_de_prueba` suma `nivel_ia`. Los datos existentes se migran: `true` →
   `INTEGRADA`. La API sigue hablando en `adicionales`.

## 9. Lo que queda para quien implementa

- Unique parcial o trigger para la exclusión `IA`/`IA_PROPIA`.
- Nombre exacto de clases y paquetes del cliente propio, respetando ArchUnit (`platform` no depende
  de `organization`: la contratación llega por un `spi` o por un puerto que `organization` implementa).
- Plazos del cliente propio: los mismos que el agente de hoy.
- Las fichas del manual de "Inteligencia artificial" y "Suscripción" se actualizan en el mismo PR.

## 10. Riesgos y límites declarados

- Sin respaldo: un centro con su key vencida se queda sin IA hasta corregirla. Es a propósito.
- El consentimiento de IA (Ley 25.326) no cambia de texto. Con "tu key" el destinatario es el
  proveedor que el centro eligió. Revisar el texto antes de producción queda como pendiente del
  usuario.
- El modelo del centro puede ser peor que el de AKINE en las herramientas del agente. No se
  evalúa en esta etapa.
