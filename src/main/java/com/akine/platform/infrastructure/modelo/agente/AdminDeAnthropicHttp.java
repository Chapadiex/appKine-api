package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.agente.AdminDeAnthropic;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException.Motivo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@link AdminDeAnthropic} por HTTP directo: el SDK {@code anthropic-java} 3.14 no trae la Admin API.
 *
 * <p>Plazo corto y sin reintentos. La clave de administracion va solo en el header {@code x-api-key}: no se
 * loguea, no entra en un mensaje de error ni en {@link #toString()}.
 */
class AdminDeAnthropicHttp implements AdminDeAnthropic {

	private static final Logger log = LoggerFactory.getLogger(AdminDeAnthropicHttp.class);
	static final String VERSION = "2023-06-01";
	private static final ObjectMapper JSON = JsonMapper.builder().build();

	private final String baseUrl;
	private final String adminKey;
	private final Duration plazo;
	private final HttpClient http;

	AdminDeAnthropicHttp(String baseUrl, String adminKey, Duration plazo) {
		this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
		this.adminKey = adminKey == null ? "" : adminKey.strip();
		this.plazo = plazo;
		this.http = HttpClient.newBuilder().connectTimeout(plazo).build();
	}

	@Override
	public boolean configurada() {
		return !adminKey.isEmpty();
	}

	@Override
	public WorkspaceDeAnthropic crearWorkspace(String nombre) {
		JsonNode r = llamar("POST", "/v1/organizations/workspaces", Map.of("name", nombre));
		return new WorkspaceDeAnthropic(texto(r, "id"), texto(r, "name"));
	}

	@Override
	public List<ClaveDeWorkspace> listarClaves(String workspaceId) {
		List<ClaveDeWorkspace> claves = new ArrayList<>();
		String despues = null;
		for (int pagina = 0; pagina < 20; pagina++) {
			String ruta = "/v1/organizations/api_keys?limit=100&status=active&workspace_id="
					+ URLEncoder.encode(workspaceId, StandardCharsets.UTF_8)
					+ (despues == null ? "" : "&after_id=" + URLEncoder.encode(despues, StandardCharsets.UTF_8));
			JsonNode r = llamar("GET", ruta, null);
			for (JsonNode k : r.path("data")) {
				claves.add(new ClaveDeWorkspace(texto(k, "id"), texto(k, "name"), texto(k, "partial_key_hint"),
						texto(k, "status")));
			}
			if (!r.path("has_more").asBoolean(false) || !r.hasNonNull("last_id")) {
				break;
			}
			despues = r.get("last_id").asString();
		}
		return claves;
	}

	@Override
	public void archivarClave(String apiKeyId) {
		llamar("POST", "/v1/organizations/api_keys/" + URLEncoder.encode(apiKeyId, StandardCharsets.UTF_8),
				Map.of("status", "archived"));
	}

	static final String BETA_COSTO = "analytics-usage-cost-2026-08-24";

	@Override
	public List<CostoDiarioDeWorkspace> costoPorWorkspace(java.time.LocalDate desde, java.time.LocalDate hasta) {
		List<CostoDiarioDeWorkspace> costos = new ArrayList<>();
		String pagina = null;
		for (int n = 0; n < 20; n++) {
			String ruta = "/v1/organizations/analytics/cost?bucket_width=1d&limit=31&group_by%5B%5D=workspace_id"
					+ "&starting_at=" + desde + "T00:00:00Z&ending_at=" + hasta + "T00:00:00Z"
					+ (pagina == null ? "" : "&page=" + URLEncoder.encode(pagina, StandardCharsets.UTF_8));
			JsonNode r = llamar("GET", ruta, null, Map.of("anthropic-beta", BETA_COSTO));
			for (JsonNode bucket : r.path("data")) {
				String inicio = texto(bucket, "starting_at");
				if (inicio == null || inicio.length() < 10) {
					continue;
				}
				java.time.LocalDate dia = java.time.LocalDate.parse(inicio.substring(0, 10));
				for (JsonNode fila : bucket.path("results")) {
					String workspace = texto(fila, "workspace_id");
					java.math.BigDecimal dolares = dolares(fila);
					if (workspace != null && dolares != null) {
						costos.add(new CostoDiarioDeWorkspace(workspace, dia, dolares));
					}
				}
			}
			if (!r.path("has_more").asBoolean(false) || !r.hasNonNull("next_page")) {
				break;
			}
			pagina = r.get("next_page").asString();
		}
		return costos;
	}

	/** {@code cost_usd} en dolares; si no, {@code amount} en centavos (como el cost_report de Anthropic). */
	private static java.math.BigDecimal dolares(JsonNode fila) {
		try {
			String usd = texto(fila, "cost_usd");
			if (usd != null) {
				return new java.math.BigDecimal(usd);
			}
			String centavos = texto(fila, "amount");
			return centavos == null ? null
					: new java.math.BigDecimal(centavos).movePointLeft(2);
		}
		catch (NumberFormatException e) {
			return null;
		}
	}

	private JsonNode llamar(String metodo, String ruta, Object cuerpo) {
		return llamar(metodo, ruta, cuerpo, Map.of());
	}

	private JsonNode llamar(String metodo, String ruta, Object cuerpo, Map<String, String> extra) {
		if (!configurada()) {
			throw new AdminDeAnthropicException(Motivo.NO_CONFIGURADA,
					"Falta AKINE_ANTHROPIC_ADMIN_KEY: la Admin API de Anthropic no está configurada.");
		}
		try {
			HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create(baseUrl + ruta)).timeout(plazo)
					.header("x-api-key", adminKey).header("anthropic-version", VERSION)
					.header("accept", "application/json");
			extra.forEach(pedido::header);
			if (cuerpo == null) {
				pedido.GET();
			}
			else {
				pedido.header("content-type", "application/json")
						.method(metodo, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(cuerpo)));
			}
			HttpResponse<String> respuesta = http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
			int status = respuesta.statusCode();
			if (status / 100 == 2) {
				return JSON.readTree(respuesta.body());
			}
			throw segun(status);
		}
		catch (AdminDeAnthropicException e) {
			throw e;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AdminDeAnthropicException(Motivo.SIN_RESPUESTA, "Se interrumpió la llamada a Anthropic.");
		}
		catch (IOException | RuntimeException e) {
			// Sin el mensaje de la excepcion: no deberia traer la clave, pero tampoco hace falta.
			log.info("Admin API de Anthropic sin respuesta: {}", e.getClass().getSimpleName());
			throw new AdminDeAnthropicException(Motivo.SIN_RESPUESTA,
					"No se pudo hablar con la Admin API de Anthropic. Volvé a intentar en un momento.");
		}
	}

	static AdminDeAnthropicException segun(int status) {
		return switch (status) {
			case 401, 403 -> new AdminDeAnthropicException(Motivo.RECHAZADA,
					"Anthropic no acepta la clave de administración (" + status + "): revisá AKINE_ANTHROPIC_ADMIN_KEY.");
			case 404 -> new AdminDeAnthropicException(Motivo.NO_ENCONTRADO,
					"Anthropic no encontró el workspace o la clave pedidos.");
			case 429 -> new AdminDeAnthropicException(Motivo.SIN_RESPUESTA,
					"Anthropic limitó los pedidos de administración (429). Volvé a intentar en un momento.");
			default -> status / 100 == 4
					? new AdminDeAnthropicException(Motivo.PEDIDO_INVALIDO,
							"Anthropic rechazó el pedido de administración (" + status + ").")
					: new AdminDeAnthropicException(Motivo.SIN_RESPUESTA,
							"Anthropic respondió " + status + ". Volvé a intentar en un momento.");
		};
	}

	private static String texto(JsonNode nodo, String campo) {
		JsonNode v = nodo.get(campo);
		return v == null || v.isNull() ? null : v.asString();
	}

	@Override
	public String toString() {
		return "AdminDeAnthropicHttp[configurada=" + configurada() + "]";
	}
}
