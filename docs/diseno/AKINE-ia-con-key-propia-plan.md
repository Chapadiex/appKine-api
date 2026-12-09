# IA en tres niveles — plan de implementación

> **Plan histórico.** El uso de la key se implementó con las decisiones del 07/12/2026 (un solo proveedor,
> Anthropic; sin Qwen/Ollama): manda `AKINE-ia-con-key-propia.md`, no este plan.

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans. Steps use checkbox (`- [ ]`).

**Goal:** IA en tres niveles (sin IA / tu key US$ 5 / integrada US$ 15), con la key del centro cifrada y usada por toda generación de texto.

**Architecture:** El nivel es el adicional `IA_PROPIA` al lado de `IA`, excluyentes. `organization` guarda la key cifrada y la expone por un puerto `platform.spi` que `organization` implementa. `platform` arma clientes Anthropic o compatibles con OpenAI, tanto para el agente como para `ModeloDeLenguaje`. Un decorador por centro elige entre el cliente propio y el de AKINE.

**Tech Stack:** Java 21, Spring Boot 4.1, PostgreSQL + Flyway, SDK de Anthropic (ya en el pom) y Angular 21 con el cliente OpenAPI generado.

**Spec:** `docs/diseno/AKINE-ia-con-key-propia.md`

## Global Constraints

- Migración **`V82__ia_con_key_propia.sql`** y contrato **0.220.0** (`openapi/akine-api.yaml`, `pom.xml` `akine.contract.version`).
- La key jamás sale completa: ni en una respuesta, ni en `toString`, logs, auditoría o un mensaje de error.
- Con `IA_PROPIA` no hay respaldo a la IA de AKINE.
- Problem types nuevos: `ia-sin-clave` (409), `ia-proveedor-del-centro` (503), `cifrado-no-configurado` (409) y `ia-niveles-excluyentes` (400).
- Sin suites locales completas (preferencia del usuario): sólo los tests de lo tocado. El CI corre todo.
- Textos en español rioplatense. En la web, sin "cuenta corriente".

## Review Focus

1. **Centro con `contratacion_definida = false`:** hoy recibe `EnumSet.allOf(Adicional)`, lo que le daría `IA` e `IA_PROPIA` a la vez. Tiene que recibir sólo `IA`. Lo cubre el test del Task 1.
2. **Key mal pegada (espacios, saltos de línea):** se guarda con `strip()`, y si queda vacía es 400. Task 2.
3. **`base_url` compatible apuntando a la red interna** (`http://10.x`, `http://169.254.169.254`): 400 fuera del perfil `local`. Task 2.
4. **Error del proveedor que trae la key en el cuerpo:** el detalle se sanea y nunca la repite. Task 3, test con una key que aparece en el cuerpo del 401.
5. **Pedido con `IA` e `IA_PROPIA` juntos** (compra directa, pedido de cambio, contratación de la plataforma): 400 `ia-niveles-excluyentes`. Task 1.

---

### Task 1: Nivel `IA_PROPIA` en la contratación y los precios

**Files:**
- Modify: `organization/spi/Adicional.java`
  - sumar `IA_PROPIA`;
  - `static boolean conIa(Set<Adicional>)`;
  - `static void exigirExcluyentes(Collection<Adicional>)`, que lanza `NivelesDeIaExcluyentesException`.
- Create: `organization/domain/exception/NivelesDeIaExcluyentesException.java`, mapeada en `OrganizationProblemHandler` a 400 `ia-niveles-excluyentes`.
- Modify: `ContratacionService` (línea 133: "todo" = servicios + `IA` sólo), `ContratacionService.conIa/centrosCon` (cualquiera de los dos), `CotizadorDeSuscripcion` (suma `IA` o `IA_PROPIA`), `PrecioService.esperados()` (suma `IA_PROPIA`), `ReportePlataformaService` (`CON_IA_PROPIA`), `ServicioContratadoInterceptor` (`Adicional.conIa`), `FuncionesIaService.iaContratada` (`conIa`).
- Modify: `IntentoDePago` y `PedidoDeCambioDePlan`: columnas nuevas `ia_propia` / `ia_propia_anterior`, que mapean a `IA_PROPIA`.
- Modify: `SolicitudDePruebaRequest/Response` + dominio: `nivelIa` opcional (`NivelIaSolicitado` enum `NINGUNA|PROPIA|INTEGRADA`). Si sólo viene `nivelIa`, `interesaIa` se deriva de él.
- Llamar a `exigirExcluyentes` en: `UpdateContratacionRequest`, `CompraDirectaRequest` y `PedidoDeCambioDePlanRequest` (en el servicio).
- Create: `src/main/resources/db/migration/V82__ia_con_key_propia.sql`:
  - `ck_subscription_adicional IN ('IA','IA_PROPIA')`;
  - unique parcial `uq_subscription_adicional_ia` sobre `(organization_id) WHERE adicional IN ('IA','IA_PROPIA')`;
  - `intento_de_pago.ia_propia boolean NOT NULL DEFAULT false`;
  - `pedido_cambio_plan.ia_propia` e `ia_propia_anterior`;
  - `solicitud_de_prueba.nivel_ia varchar(12)`;
  - semilla del precio `ADICIONAL/IA_PROPIA = 5.00`, con el `vigente_desde`/`cargado_por` del precio IA vigente, si existe;
  - tabla `organization_ia_clave` (Task 2).

**Interfaces:** Produces `Adicional.IA_PROPIA` y `Adicional.conIa(Set)`, y el spi `ContratacionDirectory.nivelIa(long) : NivelIa` (`NINGUNA|PROPIA|INTEGRADA`, en `organization/spi/NivelIa.java`).

- [ ] Tests:
  - `CotizadorDeSuscripcionTest.suma_el_adicional_de_la_ia_propia` (5 + plan);
  - `AdicionalTest.ia_e_ia_propia_juntos_es_400`;
  - `ContratacionServiceTest.sin_contratacion_definida_tiene_ia_integrada_y_no_la_propia`.
- [ ] Implementar y correr `./mvnw -o test -Dtest="com.akine.organization.**.*Test" -Djacoco.skip=true`.
- [ ] Commit `Nivel de IA propia en la contratación y los precios (V82)`.

### Task 2: La key del centro, cifrada

**Files:**
- Create: `platform/spi/cifrado/CifradorDeSecretos.java`, extraído de `assistant/infrastructure/telegram/CifradorDeTokens.java` con el prefijo de derivación como parámetro. `CifradorDeTokens` lo usa con `"akine-telegram:"`, así que los tokens existentes siguen descifrando.
- Create: `organization/domain/ClaveDeIa.java` (entidad JPA `organization_ia_clave`), `organization/domain/port/ClaveDeIaRepositoryPort.java`, `organization/application/ClaveDeIaService.java` y `organization/api/ClaveDeIaController.java` con sus DTOs:
  - `ClaveDeIaResponse(proveedor, modelo, baseUrl, finalDeLaClave, actualizadaEn, version)`;
  - `GuardarClaveDeIaRequest(proveedor, modelo, baseUrl, clave)`;
  - `PruebaDeClaveRequest(proveedor?, modelo?, baseUrl?, clave?)`;
  - `PruebaDeClaveResponse(ok, latenciaMs, detalle)`.
- Rutas, con el mismo prefijo que `FuncionesIaController`:
  - `GET|PUT|DELETE .../ia/clave`, con `tenant:update` para escribir y el permiso de lectura de funciones para `GET`;
  - `POST .../ia/clave/prueba`.
- Auditoría: `AuditEvents.ORGANIZATION_IA_CLAVE_GUARDADA` y `_BORRADA`, con detalles `{proveedor, modelo, final, motivo}`.
- `ContratacionService` y la aprobación del pedido: al dejar `IA_PROPIA`, `ClaveDeIaService.borrarPorCambioDeNivel(orgId)`.
- Validaciones:
  - `proveedor` es `ANTHROPIC|COMPATIBLE` y `modelo` va sin espacios, hasta 100 caracteres;
  - en COMPATIBLE, `baseUrl` es `https://` (en el perfil `local` también `http://localhost|127.0.0.1`);
  - la clave se guarda con `strip()` y tiene entre 8 y 500 caracteres;
  - sin la clave del despliegue → 409 `cifrado-no-configurado`.
- Implementa `platform.spi.modelo.propio.ClaveDeIaDelCentro.deCentro(long orgId) : Optional<ProveedorPropio>`. Devuelve un valor sólo si `nivelIa == PROPIA` y hay clave.
  - `ProveedorPropio(TipoProveedorPropio tipo, String modelo, String baseUrl, String clave)`;
  - su `toString` va sin la clave.

**Interfaces:** Produces `ClaveDeIaDelCentro` y `ProveedorPropio`, que consume el Task 3.

- [ ] Tests:
  - `ClaveDeIaServiceTest.la_respuesta_nunca_trae_la_clave`;
  - `ClaveDeIaServiceTest.http_interno_es_400`;
  - `ClaveDeIaServiceTest.sin_clave_conserva_la_guardada`;
  - `CifradorDeSecretosTest.descifra_tokens_de_telegram_viejos`;
  - `ClaveDeIaControllerTest` (`@WebMvcTest`, por el piso de JaCoCo de `organization`).
- [ ] Commit `Key de IA del centro, cifrada`.

### Task 3: Generación con el proveedor del centro

**Files:**
- Create: `platform/infrastructure/modelo/propio/ClaudeModeloDeLenguaje.java`, que implementa `ModeloDeLenguaje` con el SDK de Anthropic (Messages, streaming en `generar`; el JSON con esquema sale por una tool forzada).
- Create: `platform/infrastructure/modelo/propio/CompatibleOpenAiModeloDeLenguaje.java`, con `/chat/completions`, `stream: true` por SSE en `generar` y `response_format: json_object` con el esquema en el system.
- Create: `platform/infrastructure/modelo/propio/FabricaDeProveedoresPropios.java`, con dos métodos:
  - `ModeloDeLenguaje modelo(ProveedorPropio)`;
  - `ProveedorDeAgente agente(ProveedorPropio)`, que reusa `ClaudeProveedor` (constructor nuevo con key y modelo) y `CompatibleOpenAiProveedor`.
- Create: `platform/infrastructure/modelo/propio/ModeloPorCentro.java` (decorador): toma el tenant actual de `TenantContextHolder`; con un `ProveedorPropio`, usa el cliente propio; si no, delega en el de AKINE. Los configs de `AsistenteConfig`, `DictadoConfig`, `SugerenciasDeEvolucionConfig` y `KnowledgeConfig` envuelven su modelo con él.
- Modify: `ProveedoresDelAgente.conversacion(Optional<ProveedorDeAgente> propio)`. Con propio, ése y sin alternativo. `AgenteDelAsistente` lo pide a la fábrica para el tenant.
- Errores:
  - `IA_PROPIA` sin clave → `IaSinClaveException` (409 `ia-sin-clave`);
  - el proveedor falla → `ProveedorDelCentroException` (503 `ia-proveedor-del-centro`, detalle saneado: 401 → "la key fue rechazada"; 429 → "tu proveedor limitó el uso");
  - las dos van en `platform.spi.modelo` y se mapean en `GlobalExceptionHandler`.
- `ClaveDeIaService.probar` usa `FabricaDeProveedoresPropios.modelo(...).completar("Respondé OK")`.

- [ ] Tests:
  - `ModeloPorCentroTest.con_proveedor_propio_no_toca_el_de_akine`;
  - `ModeloPorCentroTest.sin_clave_es_409`;
  - `CompatibleOpenAiModeloDeLenguajeTest.error_401_no_repite_la_key` (`MockRestServiceServer`).
- [ ] ArchUnit: `./mvnw -o test -Dtest="*Arquitectura*" -Djacoco.skip=true`.
- [ ] Commit `La IA del centro genera con su propia key`.

### Task 4: Contrato 0.220.0 y manual

- [ ] `./mvnw verify -Dakine.contract.update=true -Dit.test=OpenApiContractIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false`, y subir `info.version` a 0.220.0.
- [ ] Fichas del manual: Inteligencia artificial (tarjeta "Tu proveedor de IA") y Suscripción (tres niveles).
- [ ] Push, PR api y lectura del CI.

### Task 5: Web

**Files** (`appKine-web`):
- Cliente: `npm run api:generate` (o el script del repo) contra el contrato 0.220.0.
- `features/landing/models/armador-de-plan.ts`: `ConIa = 'no' | 'propia' | 'integrada'`, y los textos de "Qué incluye".
- `precios-del-armador.ts`: `cotizar` y `matrizDePrecios` leen `IA` o `IA_PROPIA`, y `MatrizDePrecios` gana `iaPropia`.
- `compra-directa.ts`: `ia` acepta los tres valores; `si` se lee como `integrada`. Los adicionales salen `[IA]` o `[IA_PROPIA]`.
- `eleccion-del-armador.ts`; `landing-page.html/ts`: control segmentado "IA" con Sin IA / Tu key +US$ 5 / Integrada +US$ 15 y un renglón explicativo.
- `pages/prueba/prueba.ts` (`nivelIa`) y `pages/comprar/comprar.ts`.
- Organización → Inteligencia artificial: tarjeta "Tu proveedor de IA" con proveedor, modelo, URL base, key `password`, Probar, Guardar y Borrar key.
- Plataforma: `precios-page` (IA con tu key) y `suscripcion-de-centro-page` (nivel).
- Tests: specs de `precios-del-armador` y `compra-directa` con `propia`.
- [ ] Verificar en el navegador (dev server propio en 4321 contra el backend del worktree en 8321, base `akine_iakey`): landing con los tres niveles y alta, prueba y borrado de la key.
- [ ] Push, PR web y lectura del CI.
