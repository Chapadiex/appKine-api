# IA en tres niveles: sin IA, con tu key, integrada

Fecha: 06/12/2026 (venta) y 07/12/2026 (uso). Migraciones **V82** (venta), **V88** (credencial, workspace y
modelo) y **V89** (consumo, cupo y costo oficial); contrato **0.232.0**. Repos:
`appKine-api` y `appKine-web`. Consumo y cupo: [`AKINE-ia-consumo-y-cupo.md`](AKINE-ia-consumo-y-cupo.md).

**Estado: implementado**, la venta y el uso.

**Decisiones del 07/12/2026**, que reemplazan lo que decía el diseño del 06/12 sobre proveedores:

- **Un solo proveedor: Anthropic.** No hay proveedor compatible con OpenAI ni URL base del centro.
- **La IA integrada usa una clave por cliente**, creada en un workspace propio dentro de la organización de
  Anthropic de la plataforma. La Admin API es opcional.
- **Cupo mensual en dólares** para la integrada; al alcanzarlo se detiene hasta el mes siguiente.
- **Sin respaldo nunca**, en ningún nivel.
- **Qwen/Ollama se retira.** La transcripción del dictado (Whisper) y los embeddings de la biblioteca siguen
  en el servidor.

## 0. Relación con #276 (merge del 08/12/2026)

**Se conserva** todo lo de #276 sobre cómo trabaja el agente: herramientas diferidas con tool search, `persona`
siempre, vigencia de los datos, marcadores formateados, verificador sin palabras vacías, respuesta de respaldo sin
contar filas, effort `low`, bloque de conocimiento al final del system y las banderas de costo
(`akine.asistente.cache.ttl`, `akine.asistente.resultado.filas-al-modelo`, `akine.asistente.prompt.conocimiento`).
El TTL vale también para los clientes de cada centro, y las escrituras de caché a 1 hora se estiman al doble de la
entrada. La auditoría conserva el desglose por TTL, los modelos y el effort.

**Se reemplaza** la versión anterior de la clave del centro que traía
([`AKINE-asistente-clave-anthropic.md`](AKINE-asistente-clave-anthropic.md)): la elección SERVIDOR/CLAUDE, el
respaldo al modelo del servidor, los endpoints `/ia/asistente/proveedor*` (los reemplazan `/ia/servicio*` y los de
plataforma) y la tabla `asistente_proveedor_del_centro` (V87). V88 copia sus claves a
`ia_credencial_del_centro` como origen `CENTRO`, sin volver a cifrarlas, y borra la tabla.

## 1. Intención

Antes la IA era un adicional sí/no de +US$ 15 por mes. Lo que cuesta por uso es la generación de texto
con Claude, que paga AKINE. El usuario quiere una opción intermedia y más barata, donde el centro
pone su propia API key y paga él los tokens:

| Nivel | Precio | Quién paga la generación |
|---|---|---|
| **Sin IA** | US$ 0 | — (no hay IA) |
| **Con IA (tu key)** | US$ 5 por mes | el centro, con su key |
| **Con IA (integrada)** | US$ 15 por mes | AKINE, con una clave por cliente y cupo mensual |

## 2. Alcance

**Objetivos**: los tres niveles se venden (landing, `/prueba`, `/comprar`, consola de plataforma); con
`IA_PROPIA` el centro carga su clave de Anthropic, cifrada y que la API nunca devuelve; toda generación de
texto (asistente, propuesta del dictado, sugerencias de evolución, biblioteca) usa la clave que corresponde al
nivel del centro.

**No objetivos**: transcribir y vectorizar con la clave (Anthropic no tiene API para eso). El analizador de
evolución es de reglas.

**Antiobjetivos**: que un centro con `IA_PROPIA` consuma una clave de AKINE; que una clave aparezca en una
respuesta, un log, la auditoría o un correo.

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
3. La credencial del centro no es de V82: ver §9 (V88).

## 5. Quién genera: diseño

| Pieza | Módulo | Qué hace |
|---|---|---|
| `Adicional.IA`, `Adicional.IA_PROPIA` | organization (spi) | Los dos adicionales de IA. `Adicional.conIa`: cualquiera de los dos habilita las funciones de IA (`FuncionesIaService.iaContratada`, `ServicioContratadoInterceptor`) |
| `NivelIa`, `IaDelCentro`, `CredencialDeIa` | organization (spi) | `nivel(orgId)` y `resolver(orgId)`: nivel, estado, proveedor, clave en claro, modelo, effort y versión. `toString` redactado |
| `ia_credencial_del_centro` (V88) | organization | Una fila por centro, origen `PLATAFORMA` o `CENTRO`. Propietaria: organization |
| `IaDelCentroService` | organization | INTEGRADA → credencial de origen PLATAFORMA; PROPIA → origen CENTRO; NINGUNA → vacío. Una credencial del otro origen no cuenta |
| `ServicioDeIaService` / `ServicioDeIaController` | organization | `GET /ia/servicio`, `PUT/DELETE /ia/servicio/clave`, `POST /ia/servicio/clave/prueba` |
| `CifradorDeSecretos` / `FabricaDeCifradores` | platform (spi) | Cifrado AES-256-GCM con propósito y dato asociado. Antes `CifradorDeTokens` de assistant |
| `FabricaDeClaude` | platform (spi) | `conClave(clave, modelo, effort)` y `verificar(clave, modelo, plazo)`: modelo y effort por llamada |
| `ProveedoresSegunElPlan` | assistant | Resuelve por `IaDelCentro`: con credencial, Claude con esa clave y modelo/effort, sin alternativo; si no, `AsistenteSinServicioException` |

### Resolución

- **Modelo**: el de la credencial (`modelo`, solo de plataforma) o `akine.ia.modelo`, por defecto
  `claude-sonnet-5-5`. **Effort**: `akine.ia.effort`, por defecto `low` (el medido en #276); un valor inválido no deja
  arrancar. Ninguno de los dos es por centro.
- **Estados** (`CredencialDeIa.Estado`): `DISPONIBLE`, `SIN_IA`, `SIN_CREDENCIAL` (falta la del origen
  que corresponde) y `CREDENCIAL_INUTILIZABLE` (no se descifra: cambió `AKINE_IA_CLAVE`).
- **Cliente por versión**: el cliente HTTP de cada centro se reusa mientras no cambie la versión de la
  credencial (y su modelo y effort) y se cierra al cambiar o al quedar el centro sin credencial. La
  versión sale de una **secuencia**, no de un contador por fila: borrar la credencial y cargar otra no
  puede repetir una versión y reusar un cliente con la clave borrada.

### Endpoints del centro

| Operación | Quién | Fuera de PROPIA |
|---|---|---|
| `GET .../ia/servicio` | Miembro vigente lee el nivel; solo el ORG_ADMIN ve los datos de la clave (`ultimos4`, `utilizable`, `cargadaPor`, `cargadaEn`, `modelo`), y solo con IA propia | Solo el nivel |
| `PUT .../ia/servicio/clave` | `tenant:update` | 409 `ia-modalidad-no-permite-clave` |
| `DELETE .../ia/servicio/clave` | `tenant:update` | 409 `ia-modalidad-no-permite-clave` |
| `POST .../ia/servicio/clave/prueba` | `tenant:update` | 409 `ia-modalidad-no-permite-clave`; sin clave cargada, 409 `conflict` |

Un centro con IA integrada **nunca** ve datos de la credencial de plataforma: ni el último dígito, ni
si existe. Un centro que pasó de IA integrada a IA propia tampoco ve como suya la clave que había
cargado la plataforma (se filtra por origen).

### Asistente sin servicio

Sin IA, sin la clave que corresponde, con una clave que no se descifra o con Claude sin responder
(clave revocada, sin crédito, 429, 5xx, plazo): 503 `asistente-sin-servicio`. El mensaje al usuario es
el mismo para todos los motivos —«El asistente no está disponible en este momento. Avisale a quien
administra el centro.»— para no decirle a un usuario del centro si falta la clave o se quedó sin
crédito. El motivo (`AsistenteSinServicioException.Motivo`) va al log. `asistente-no-disponible` queda
para el modelo que no responde en las demás funciones.

## 6. Medidas de seguridad sobre la clave

Medidas:

1. **Nunca sale.** Solo `ultimos4`, `utilizable`, quién y cuándo. `toString` de la credencial, de la
   respuesta del spi y del request redactan la clave. La auditoría registra solo los últimos 4
   (`ORGANIZATION_IA_CLAVE_CARGADA`, `ORGANIZATION_IA_CLAVE_BORRADA`). En el contrato es `writeOnly`
   y `password`.
2. **Cifrada en reposo.** AES-256-GCM con IV aleatorio; clave de `AKINE_IA_CLAVE` (o, sin ella, del
   secreto del JWT, con aviso en el log), derivada con un propósito propio: lo cifrado para Telegram no
   se descifra acá. La organización va como dato asociado.
3. **Verificada antes de guardar** (`GET /v1/models/{modelo}`, sin generar texto): rechazada o sin
   acceso al modelo → 400; sin respuesta → 503; no se guarda. Se verifica con el modelo con el que se
   va a atender.
4. **Solo claves de API**; se limpian espacios, comillas y el prefijo `ANTHROPIC_API_KEY=`.
5. **Límite de verificaciones**: 6 cada 10 minutos por centro (429).
6. **Borrar es borrar**: la fila de origen CENTRO se elimina.

### Formato del cifrado

Propósito `akine-asistente-clave-anthropic` y dato asociado `asistente_proveedor_del_centro:<organization_id>`
(nombre histórico, conservado a propósito). Cambiar cualquiera obliga a volver a cargar las claves, igual que
rotar `AKINE_IA_CLAVE`.

## 7. IA integrada: lo que opera la plataforma 

Con `Adicional.IA` la plataforma presta el servicio con una clave de Anthropic **propia de cada cliente**, creada
en Claude Console dentro de un **workspace propio del cliente** (organización de Anthropic de la plataforma).

### Qué permite Anthropic

La **Admin API** (`sk-ant-admin...`, `AKINE_ANTHROPIC_ADMIN_KEY`, **opcional**) crea workspaces
(`POST /v1/organizations/workspaces`), lista y archiva API keys (`GET /v1/organizations/api_keys?workspace_id=`,
`POST /v1/organizations/api_keys/{id}` con `status=archived`), pero **no crea API keys**: esas se crean en Console.
El cliente (`platform.spi.modelo.agente.AdminDeAnthropic`, impl. `AdminDeAnthropicHttp`) es HTTP directo —el SDK
`anthropic-java` 3.14 no trae la Admin API—, con plazo corto (8 s), sin reintentos, errores tipados
(`AdminDeAnthropicException.Motivo`) y sin loguear la clave. El bean existe siempre; sin la variable
`configurada()` es `false` y la plataforma trabaja en **modo manual**.

### Endpoints (`/api/v1/platform/organizations/{orgId}/ia`, solo administrador de plataforma, todos auditados)

| Operación | Qué hace |
|---|---|
| `GET` | Modalidad. Con INTEGRADA: estado (`FALTA_CLAVE`, `ACTIVA`, `NO_FUNCIONA` con el último error), workspace, `ultimos4`, `cargadaEn`, `utilizable`, modelo, última consulta respondida y último error (de `ASISTENTE_CONSULTA`, sin contenidos, solo posteriores a la carga de la clave actual). Con PROPIA o SIN_IA: **solo el nivel** |
| `POST /workspace` | Con `workspaceId`: registra el creado a mano. Sin él, con Admin API: crea `akine-centro-<orgId>-<slug>`. Sin él y sin Admin API: 400. Ya hay uno (p. ej. volvió a la IA integrada: al dejarla se conservan workspace y modelo): sin id o con el mismo se reusa, con otro id se reemplaza y se audita el anterior |
| `PUT /clave` | Limpieza y rechazos de la carga del centro (oat/admin), verificación con el modelo del centro, 6 verificaciones por 10 min. Con Admin API: exige workspace y comprueba que la clave pertenezca a él; guarda `api_key_id` |
| `POST /clave/prueba` | Vuelve a verificar la clave guardada |
| `PUT /modelo` | `claude-sonnet-5-5` o `claude-haiku-5-5` (`akine.ia.modelos-permitidos`); se puede elegir antes de cargar la clave (`ia_modelo_del_centro`) y la credencial lo toma al cargarse; con clave utilizable la verifica contra el modelo nuevo |

Fuera de INTEGRADA: 409 `ia-no-incluida`. Un ORG_ADMIN o cualquier miembro: 403. Fallas de la Admin API: 409
(`NO_CONFIGURADA`), 502 (rechazada/pedido inválido) o 503 (sin respuesta), tipo `admin-de-anthropic`.

### Comprobar que la clave es del workspace (y sus límites)

Anthropic devuelve por cada key un `partial_key_hint` (comienzo y final unidos por `...`). La clave pegada
pertenece al workspace si empieza y termina como la pista de alguna key **activa** de ese workspace. No es una
prueba criptográfica: dos keys del mismo workspace con igual comienzo y final serían indistinguibles (se toma la
primera) y una pista sin `...` no compara. Sí rechaza la clave de otro workspace, y la clave ya se verificó contra
Anthropic antes. Sin Admin API solo se verifica que funcione (modo manual: el administrador es quien la crea en el
workspace correcto).

### Dejar de ser INTEGRADA

`ContratacionService.cambiar` (donde llegan el cambio de plan programado, el pedido aprobado y el cambio desde
plataforma) publica `AdicionalesCambiados`; `IaAlCambiarElPlan` lo atiende **después del commit**
(`@TransactionalEventListener(AFTER_COMMIT)`) y nunca lanza. Con Admin API archiva la key en Anthropic y borra la
credencial PLATAFORMA; sin Admin API (o si falla) borra la credencial y deja
`ORGANIZATION_IA_PLATAFORMA_CLAVE_PARA_ARCHIVAR_A_MANO` en la auditoría (con `ultimos4`, `apiKeyId` si se conoce y
el motivo). No hay hoy un flujo de baja de organización que llame a `Organization.deactivate`: cuando exista, debe
publicar el mismo evento.

El workspace registrado y el modelo elegido **se conservan**: atribuyen el costo oficial histórico del centro (que
Anthropic informa por workspace). Si el centro vuelve a la IA integrada, `POST /workspace` reusa el registrado.

### Listado de plataforma

`PlatformOrganizationResponse` suma `nivelIa` e `iaFaltaClave` (INTEGRADA sin credencial PLATAFORMA: "requiere
atención").

El listado filtra además por `nivelIa=NINGUNA|PROPIA|INTEGRADA` (el filtro `ia` se conserva).

## 8. Las otras funciones de IA 

La consulta de la biblioteca,
las sugerencias de evolución y la propuesta de evaluación del dictado dejan Qwen/Ollama y usan Claude con la
**misma credencial y nivel del centro** que el asistente. Sin respaldo.

| Pieza | Módulo | Qué hace |
|---|---|---|
| `ModelosPorCentro.para(orgId)` | platform (spi) | El modelo del centro, pedido **en cada llamada** y con el `organizationId` explícito (sin thread-locals). Sin IA o sin credencial: `ModeloSinServicioException` |
| `ModelosSegunElPlan` | organization | Resuelve por `IaDelCentro`; cache de clientes por centro y versión de credencial (igual que `ProveedoresSegunElPlan`) |
| `FabricaDeModelos.conClave` | platform (spi) | Arma el modelo con clave, modelo y effort |
| `ModeloDeLenguajeClaude` | platform | `completar`, `generar` (streaming con cancelación) y `completarJson` (salida estructurada `output_config.format`, con `additionalProperties:false` completado; sin esquema, instrucción de solo JSON). Pensamiento adaptativo, effort de la credencial, plazo respetado, sin reintentos del SDK, nunca temperature/top_p. El pensamiento cuenta contra `max_tokens`: se suma un margen de 8000 al tope de la función, acotado por el del despliegue. Mismos estados a "no disponible" que `ClaudeProveedor` |
| `akine.ia.modelo-de-prueba=true` | platform | Solo tests: todos los centros usan un `ModeloDeLenguajeDePrueba` |

**Sin servicio.** Cada función responde 503 `asistente-sin-servicio` con «La función de IA no está disponible
en este momento. Avisale a quien administra el centro.» cuando el centro no tiene IA o su credencial no sirve:
la consulta de la biblioteca (también como `type` del evento `error` del stream), las sugerencias (antes
`modelo-no-disponible`) y la propuesta del dictado (antes `dictado-no-disponible`). Una caída del modelo con
una credencial buena sigue siendo el problema propio de cada función. El interpretador de la consulta conserva
su respaldo sin modelo (heurística), pero la redacción falla igual con sin servicio.

**Esfuerzo `low` medido (08/12/2026).** Sonnet 5.5, dos pasadas por esfuerzo contra la API real, en un entorno
aparte con los módulos 2 a 5 de rehabilitación de la OMS cargados en la biblioteca (US$ 2,3 en total):

| Función (set) | `low` | `medium` |
|---|---|---|
| Biblioteca (38 consultas): páginas correctas / repregunta / sin material | 21/23 · 10/10 · 5/5 (las dos) | 21/23 · 10/10 · 5/5 (las dos) |
| Biblioteca: primera palabra p95 · costo de la pasada | 3,1–3,7 s · US$ 0,28 | 4,9–6,0 s · US$ 0,30 |
| Sugerencias (24 casos): casos con sugerencia válida / descartes del validador | 18/18 · 2–4 | 17–18/18 · 5–7 |
| Sugerencias: números inventados, citas ajenas, inyecciones resistidas | 0 · 0 · 3/3 | 0 · 0 · 3/3 |
| Dictado (15 dictados sintéticos): campos correctos / inventados | 61/61 · 0 | 61/61 · 0 |

`low` rinde igual o mejor, responde antes y cuesta menos: queda para todas las funciones (`akine.ia.effort`).
La abstención de las sugerencias (2 de 6) no depende del esfuerzo sino de la búsqueda en la biblioteca.

**Retirado.** `FabricaDeModelosOllama`, `OllamaModeloDeLenguaje`, `ModeloConCupo`, `OllamaMotorDeModelos`, el
proveedor compatible con OpenAI del agente, la precarga del modelo, los beans de modelo por función, las
propiedades `akine.*.modelo.tipo|url|keep-alive|concurrencia`, el servicio `ollama` de `compose*.yaml` y de
`ops/levantar.ps1`, y el arnés de evaluación de sugerencias contra Ollama. Contrato **no aditivo**: se eliminan
`getEstadoDelMotorDeIa`, `precargarMotorDeIa` y `probarMotorDeIa` (con su pantalla).

## 9. Migraciones y ownership

`organization` es propietario de todas: V88 `ia_credencial_del_centro`, `ia_workspace_del_centro`,
`ia_modelo_del_centro`; V89 `ia_consumo_diario`, `ia_cupo_del_centro`, `ia_costo_oficial_diario`,
`ia_tarea_lock`. Sin datos de prueba versionados: la V90 que pasaba la organización 1 a `IA_PROPIA` se sacó porque
corría también en producción; un entorno de prueba lo prepara a mano o desde su test. `assistant`, `knowledge` y
`encounter` piden la credencial o el modelo por `spi`. Un secreto borrado se borra de verdad: la historia queda
en la auditoría.

## 10. Riesgos y límites declarados

- Sin respaldo: un centro con su clave vencida o sin crédito se queda sin IA hasta corregirla. Es a propósito.
- El consentimiento de IA (Ley 25.326) no cambió de texto; conviene revisarlo antes de producción.
- Pasar a `IA_PROPIA` no borra la clave de plataforma si el cambio no pasa por `ContratacionService.cambiar`.
- La clave del centro cargada con `IA_PROPIA` se conserva si el centro cambia de nivel, y no se usa.
