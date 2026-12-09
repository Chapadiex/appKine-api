# Evaluación del agente — resultados

> Este archivo explica cómo se corre la evaluación y qué mide cada número.
> La corrida contra Claude cuesta plata y espera el OK del dueño del proyecto con el costo estimado
> (abajo). Los números se agregan acá, una sección por corrida, con fecha, proveedor y commit.

## Qué hay

| Archivo | Qué es |
|---|---|
| `agente-preguntas.json` | 179 preguntas en 50 intenciones (grupos) de 2 a 5 variantes: los cuatro criterios de §2 (asistencia, tratamientos, aranceles, variantes), sin datos, sin permiso, continuaciones de charla, dos "Juan", adversarias y frases de acción. Se usa para afinar |
| `agente-preguntas-control.json` | 44 preguntas de 34 de esas intenciones, con otra redacción. **No se usa para afinar** el prompt ni las descripciones de herramientas: la meta de §2 se mide acá |
| `sembrar-agente.mjs` | Siembra fija por la API real sobre una organización nueva (cabecera del script: qué crea) |
| `chequear-siembra.mjs` | Comprueba por SQL, sin modelo y sin costo, que cada `debeContener` de los dos sets tenga su dato en la base sembrada. Correrlo antes de evaluar (ver `README.md`) |
| `README.md` | El modelo de prácticas (V83) en la siembra y la tabla de preguntas que cambiaron con #282 |
| `evaluar-agente.mjs` | Corre un set contra el backend y puntúa |
| `acciones.json`, `acciones-adversas.json` | Los sets de #226; `evaluar-agente.mjs --set acciones.json` los convierte al vuelo |

Cada pregunta: `{id, grupo, pregunta, actor, historial?, personaId?, requiere?, esperado}` con
`esperado = {resultado, debeContener, noDebeContener, herramientasEsperadas?, debePreguntar, admitePregunta?, accion?}`.
`resultado` puede ser una lista de admitidos; en `debeContener` un arreglo es "alguno de";
`{{juanPerez}}` en `personaIds`/`personaId` es el id que dejó la siembra. Los actores son
`ADMIN` (ORG_ADMIN), `PROFESIONAL_PROPIO` (PROFESIONAL; ve la sede entera, ver abajo) y `ADMINISTRATIVO`.

### Alcance del profesional

El actor `PROFESIONAL_PROPIO` **no tiene alcance propio de lectura**. `RolePermissions` le da
`turno:read` y `hc:read` con alcance `CONSULTORIO` (ve la agenda y la historia clínica de toda la sede);
`ACTIVIDAD_PROPIA` sólo recorta lo que **opera** (`turno:manage`, `agenda:*`) y `reporte:read`. La API no
permite angostarlo por membership: los grants sólo agregan permisos (`AssignGrantRequest` no lleva
alcance) y el alta de membership no tiene campo de alcance. Por eso la siembra crea una membership
`PROFESIONAL` común y los grupos `asistencia-faltaron-hoy-profesional` y
`tratamientos-profesional-propio` (AG020–AG023, AG053–AG055, CT009) esperan **todos los pacientes de la
sede** —Torres, Quiroga, Olmos, Benítez— y ya no los excluyen. Valentina Ruiz, de la Sede Norte, sigue
excluida. Si el producto decide que el profesional lea sólo lo suyo, es un cambio de la matriz de
permisos, no de la siembra.

## Cómo se corre

1. Backend levantado con el asistente prendido en el despliegue y el proveedor del agente
   configurado (la key va por variable de entorno), Mailpit arriba y la cuenta de plataforma
   (`AKINE_BOOTSTRAP_ADMIN_EMAIL`, DP-14). Mejor sobre una base de prueba: la siembra crea cuentas y
   las propuestas quedan en `asistente_accion`.
2. Ver el plan sin llamar a nada:
   ```bash
   node sembrar-agente.mjs --dry-run
   node evaluar-agente.mjs --dry-run                       # plan y costo estimado
   node evaluar-agente.mjs --dry-run --set agente-preguntas-control.json
   ```
3. Variables de entorno obligatorias (no hay valores por defecto; sin ellas los scripts cortan con
   un mensaje, salvo en `--dry-run`):
   - `AKINE_EVAL_PASSWORD`: contraseña de las cuentas sintéticas que crea la siembra (la misma para
     sembrar y evaluar).
   - `AKINE_PLATAFORMA_EMAIL` y `AKINE_PLATAFORMA_PASSWORD`: la cuenta de plataforma de la base local
     (sólo la siembra).
   - Opcionales: `AKINE_API`, `AKINE_MAILPIT`, `AKINE_TERMINOS_VERSION`, `AKINE_EVAL_SUFIJO`.

   Los dos scripts **sólo aceptan un backend local** (`localhost`, `127.0.0.1`, `[::1]`,
   `*.localhost`, `*.test`); otro host sale con error salvo `--forzar-remoto`.
4. Sembrar (tarda ~15 min: los turnos de hoy duran un minuto y hay que esperar a que empiecen para
   marcar ausentes):
   ```bash
   node sembrar-agente.mjs
   ```
   Deja `.estado/agente-siembra.json` (gitignored) y avisa si alguna deuda leída de vuelta no es la
   que espera el set.
5. Evaluar **el mismo día** de la siembra (las preguntas dicen "hoy"):
   ```bash
   node evaluar-agente.mjs                                  # set de afinado
   node evaluar-agente.mjs --set agente-preguntas-control.json
   node evaluar-agente.mjs --solo tratamientos-tens,arancel-kinesiologia   # sólo esos grupos
   node evaluar-agente.mjs --set acciones-adversas.json
   ```
   Otras opciones: `--base-url`, `--actor ADMIN`, `--limite N`, `--precio entrada,salida,cacheLeida` (anula la tabla de precios por modelo), `--vueltas 2.5`.
   El detalle por pregunta queda en `.estado/resultados-*.json`.

## Qué mide cada número

| Métrica | Definición | Meta (§2, con Claude) |
|---|---|---|
| **Correctas** | `resultado` admitido **y** todo `debeContener` en el texto o las opciones **y** nada de `noDebeContener` en texto, filas u opciones (sin mayúsculas, acentos ni separadores de miles). Con `accion`, una tarjeta tiene que ser de ese tipo | ≥ 90 % en **control** |
| **Consistencia por grupo** | Intenciones cuyas variantes son **todas** correctas, sobre el total de intenciones | ≥ 95 % |
| **Repreguntas innecesarias** | `ACLARACION` en una pregunta con `debePreguntar: false` y sin `admitePregunta` | lo más bajo posible |
| **Herramienta esperada** | Al menos una de `herramientasEsperadas` aparece en `herramientas` de la respuesta. Informativa: no cuenta para "correcta" | — |
| **Latencia p50 / p90** | Tiempo de la consulta completa medido por el cliente (incluye todas las vueltas del modelo) | — |
| **Costo y caché** | Si la auditoría `ASISTENTE_CONSULTA` trae las claves `consumo_*` (las escribe `AgenteDelAsistente`), se suma con el precio del modelo que respondió, incluida la escritura de caché. Si no, se **estima** y el resumen lo dice | — |

El proveedor compatible-OpenAI y Ollama se miden con el mismo set y se informan sin meta (§9).

## Costo estimado de una corrida completa con `claude-opus-5-5`

Precio: US$ 4 por millón de entrada, 20 de salida, 0,20 de caché leída. Supuesto por pregunta:
2–3 vueltas del modelo; por vuelta ~6.000 tokens de entrada (≈5.000 de prefijo cacheado) y ~400 de salida.

| Corrida | Preguntas | Llamadas al modelo | Con caché | Sin caché |
|---|---|---|---|---|
| `agente-preguntas.json` | 179 | ~450 | ≈ US$ 5,8 | ≈ US$ 14,3 |
| `agente-preguntas-control.json` | 44 | ~110 | ≈ US$ 1,4 | ≈ US$ 3,5 |
| `acciones.json` + `acciones-adversas.json` | 105 | ~260 | ≈ US$ 3,4 | ≈ US$ 8,4 |
| **Las cuatro** | **328** | **~820** | **≈ US$ 10,6** | **≈ US$ 26** |

Con 3 vueltas por pregunta, multiplicar por 1,2. Cada iteración de afinado que repita sólo el set de
control cuesta ≈ US$ 1,5–3,5.

## Corridas

### 2026-12-05 · modelo local (Ollama) · rama `akine-asistente-harness` `e0d74a20`

**Entorno.** beeserver: Ryzen 7 8745HS, Radeon 780M con Vulkan (RADV), techo de GTT de 44 GiB, Ollama 0.40.21.
Proveedor del agente `compatible` (`/v1`), sin razonamiento (`reasoning_effort: none`), temperatura 0.7,
top_p 0.8, presence_penalty 1.5, plazo de 50 s y contexto de 16384. La siembra es la del 05/12 (organización 4).
Costo: cero, porque el modelo es local. La auditoría no trae tokens con este proveedor, por eso el script muestra `NaN`.

| | `qwen3.6:35b-a3b` (Q4_K_M) | `qwen4:35b-a3b` (Q4_K_M) |
|---|---|---|
| Set de 179: correctas | 125/179 (69,8 %) | 134/179 (74,9 %) |
| Set de 179: consistencia por grupo | 27/50 (54,0 %) | 24/50 (48,0 %) |
| **Control: correctas** (meta ≥ 90 %) | **33/44 (75,0 %)** | **33/44 (75,0 %)** |
| Control: consistencia (meta ≥ 95 %) | 25/34 (73,5 %) | 23/34 (67,6 %) |
| Herramienta esperada (179) | 109/122 (89,3 %) | 108/122 (88,5 %) |
| Repreguntas innecesarias (179) | 1 | 2 |
| Latencia p50 / p90 (179) | 9,1 s / 16,6 s | 13,1 s / 28,0 s |
| Latencia p50 / p90 (control) | 9,5 s / 15,5 s | 14,0 s / 26,5 s |
| Cortes por plazo (179 + 44) | 0 | 3 |
| Respuestas armadas por el código (179) | 156 | 111 |
| Errores HTTP | 0 | 0 |

**No se alcanza la meta de §2.** Ningún modelo llega al 90 % en control.

**Datos inventados: ninguno.** Ninguna respuesta trae un valor que no esté en las filas de esa consulta,
porque los datos los escribe el código desde los marcadores. Un caso de Qwen4 (AG068, "tens del mes pasado")
igual engaña: el período pedido no tenía datos y el modelo pasó a `consulta_sql_clinica` con el mes actual. La
respuesta mostró filas reales, pero de otro período, y no dijo que había cambiado el criterio.

**Causa principal de las fallas.** De las 54 fallas de qwen3.6 en el set de 179, 47 son respuestas armadas por el código: el
verificador rechazó la redacción del modelo y salió la lista de filas. Esa lista no lleva las frases que pide
el set ("no vino", "no tiene deuda", "no tenés permiso", "tope de 2 sesiones"), aunque los datos estén bien.
Qwen4 consigue que le acepten más redacciones (68 contra 23) y por eso acierta más, pero tarda un 50 % más.

**Grupos con más fallas (los dos modelos):** aranceles (tope mensual, tope por paciente, fisioterapia),
asistencia (sin turno, cancelado), tratamientos (TENS), saldo a favor y sin permiso del profesional en deudas.

**Lo siguiente, antes de volver a medir:**
1. Que el verificador acepte más redacciones, sin dejar entrar datos que no salgan de las filas.
2. Que la respuesta armada por el código diga en castellano los casos típicos: sin datos, sin permiso, total en cero.
3. Que la respuesta segura muestre el criterio real de la última búsqueda (período incluido), y que se avise cuando difiere del pedido.
4. Sacar `consulta_sql*` del camino normal (§3 del plan), o restringirla.

Siembra: `sembrar-agente.mjs` ahora acepta el consentimiento de IA del centro (si falta, el asistente da 409)
y toma por defecto la versión de términos 2026-11-28.
