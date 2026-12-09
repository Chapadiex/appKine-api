# Modelo del asistente por centro y clave de Anthropic

**Reemplazado** por [`AKINE-ia-con-key-propia.md`](AKINE-ia-con-key-propia.md) (§0): la tabla se migró en V88.

Estado anterior: implementado en `asistente-pr5-clave-anthropic` (contrato 0.229.0, migración V87).

## 1. Qué resuelve

El ORG_ADMIN elige con qué modelo responde el asistente de su centro: el **modelo del servidor**
(lo que configura el despliegue, hoy Qwen local) o **Claude** con la clave de API de Anthropic del
propio centro. Lo hace en Organización → Inteligencia artificial → Modelo del asistente.

Solo claves de API de Claude Console. Las condiciones de Anthropic no permiten que una aplicación
use la suscripción de Claude (Pro, Max) de alguien para atender a otros, ni que guarde
credenciales o tokens de sesión de Claude.ai
(https://code.claude.com/docs/en/legal-and-compliance): por eso el token de `claude setup-token`
(`sk-ant-oat...`) se rechaza con un mensaje que lo explica.

## 2. Diseño

| Pieza | Módulo | Qué hace |
|---|---|---|
| `asistente_proveedor_del_centro` (V87) | assistant | Una fila por centro: elección, clave cifrada, últimos 4, quién y cuándo, `version` |
| `ProveedoresDeLosCentros` / `JdbcProveedoresDeLosCentros` | assistant | Puerto y adaptador; cifra y descifra adentro |
| `ProveedorDelAsistenteService` | assistant | Ver, cargar (verificando), borrar, elegir y probar; exige `tenant:update` |
| `ProveedoresElegidosPorCentro` | assistant | En cada consulta: Claude del centro de principal y el servidor de alternativo, o el servidor |
| `FabricaDeClaude` (spi) / `FabricaDeClaudeAnthropic` | platform | Arma un `ClaudeProveedor` con la clave del centro y verifica una clave |
| `ProveedorDelAsistenteController` | assistant | `GET/PUT .../ia/asistente/proveedor`, `PUT/DELETE .../clave-anthropic`, `POST .../clave-anthropic/prueba` |

Modelo, effort, topes y plazo de Claude siguen siendo los del despliegue
(`akine.asistente.agente.claude.*`). Con Claude no hay respaldo (decisión del 06/12/2026): si no
responde (clave revocada, sin crédito, 429, 5xx), la consulta termina en 503 asistente-no-disponible.

## 3. Medidas de seguridad sobre la clave

1. **Nunca sale.** Ninguna respuesta la trae: solo `ultimos4`, `utilizable`, quién y cuándo. Los
   records que la llevan (`ProveedorDelCentro`, `CargarClaveDeAnthropicRequest`) redactan su
   `toString`. La auditoría registra solo los últimos 4. En el contrato es `writeOnly` y `password`.
2. **Cifrada en reposo.** AES-256-GCM con IV aleatorio; la clave de cifrado sale de
   `AKINE_IA_CLAVE` (o, sin ella, del secreto del JWT, con aviso en el log), derivada con un
   propósito propio: lo cifrado para Telegram no se descifra acá ni al revés. La organización va
   como dato asociado: el cifrado copiado a la fila de otro centro no se descifra.
3. **Verificada antes de guardar.** `GET /v1/models/{modelo}` con la clave: no genera texto ni
   gasta tokens. Rechazada o sin acceso al modelo → 400 y no se guarda; sin respuesta → 503 y no se
   guarda.
4. **Solo claves de API.** Forma `sk-ant-apiNN-…`; un token de suscripción (`sk-ant-oat…`) o una
   clave de administración (`sk-ant-admin…`, que controla toda la organización de Anthropic) se
   rechazan antes de llamar a nadie.
5. **Solo el ORG_ADMIN** (`tenant:update`), en su organización (otra → 404).
6. **Límite de verificaciones**: 6 cada 10 minutos por centro (429), para que la pantalla no sirva
   para probar claves.
7. **Borrar es borrar**: la clave cifrada se pone en NULL y la elección vuelve al servidor.
8. **Cliente por versión**: el cliente HTTP de cada centro se reusa mientras no cambie la `version`
   de su fila y se cierra al cambiar, así una clave borrada deja de usarse en la consulta siguiente.
9. **Front**: campo `password` sin autocompletar ni corrector, que se vacía al enviar; la clave no
   se guarda en ningún estado del cliente.

Fuera de alcance: rotación de `AKINE_IA_CLAVE` (cambiarla obliga a volver a cargar las claves, y la
pantalla lo avisa), tope de gasto propio (se pone en Claude Console) y elegir otro modelo de Claude
por centro.

## 4. Design challenge

1. **Ownership**: la tabla es de `assistant`, como `telegram_bot`. Nadie más la toca.
2. **Ciclos**: `assistant → platform.spi` (ya existía); `platform` no conoce `assistant`. ArchUnit pasa.
3. **Tenant**: PK = `organization_id`, FK a `organization`.
4. **Reglas maestras**: no toca HC, turnos ni cobros.
5. **Baja lógica**: un secreto no es información histórica; la historia queda en la auditoría.
6. **Contrato**: aditivo (0.218.0 → 0.219.0).
7. **Ruta crítica**: el agente y `ClaudeProveedor` ya existían; solo cambia de dónde sale la clave.
8. **El caso que rompe el diseño**: se borra o cambia la clave mientras una consulta está en curso.
   El cliente viejo se cierra y esa consulta puede fallar contra Claude: cae al servidor y responde
   igual. La siguiente ya usa la clave nueva.
