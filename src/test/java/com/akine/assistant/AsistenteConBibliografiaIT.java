package com.akine.assistant;

import com.akine.knowledge.application.LibroService;
import com.akine.knowledge.application.LibroService.ArchivoSubido;
import com.akine.knowledge.application.LibroService.DatosDeLibro;
import com.akine.knowledge.application.OperatingActor;
import com.akine.knowledge.application.ProcesamientoDeLibroService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import com.akine.TestcontainersConfiguration;
import com.akine.assistant.application.ProveedoresDelAgente;
import com.akine.assistant.application.ProveedoresPorCentro;
import com.akine.platform.spi.modelo.agente.LlamadaAHerramienta;
import com.akine.platform.spi.modelo.agente.MensajeDelAgente;
import com.akine.platform.spi.modelo.agente.PedidoAlAgente;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;
import com.akine.platform.spi.modelo.agente.TurnoDelAgente;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El asistente buscando en la biblioteca real (PostgreSQL, modelo de embeddings de prueba) con un modelo de lenguaje
 * guionado. El corte se baja porque la bolsa de palabras de prueba puntua distinto que el modelo real.
 */
@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"akine.security.rate-limit.enabled=false",
				"akine.asistente.enabled=true",
				"akine.asistente.modelo.tipo=prueba",
				"akine.asistente.agente.proveedor=guionado",
				"akine.archivos.base-dir=target/test-archivos",
				"akine.biblioteca.enabled=true",
				"akine.biblioteca.modelo.tipo=prueba",
				"akine.biblioteca.worker.enabled=false",
				"akine.biblioteca.busqueda.min-score=0.2"})
@ActiveProfiles("local")
@Import({TestcontainersConfiguration.class, AsistenteConBibliografiaIT.GuionConfig.class})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AsistenteConBibliografiaIT {

	private static final String PASSWORD = "Sintetica-Akine-2026";
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String TITULO = "Libro sintetico de columna";
	private static final String TEMA = "zarandela lumbar";

	/** Proveedor guionado: cada turno es el siguiente del guion; guarda lo que devolvieron las herramientas. */
	static final class Guionado implements ProveedorDeAgente {

		private List<TurnoDelAgente> guion = List.of();
		final List<String> resultados = new CopyOnWriteArrayList<>();
		private int posicion;

		synchronized void cargar(TurnoDelAgente... turnos) {
			guion = List.of(turnos);
			posicion = 0;
			resultados.clear();
		}

		@Override
		public String nombre() {
			return "guionado";
		}

		@Override
		public synchronized TurnoDelAgente responder(PedidoAlAgente pedido) {
			if (pedido.mensajes().getLast() instanceof MensajeDelAgente.Resultados r) {
				r.resultados().forEach(x -> resultados.add(x.contenidoJson()));
			}
			return guion.get(Math.min(posicion++, guion.size() - 1));
		}
	}

	@TestConfiguration
	static class GuionConfig {

		@Bean
		@Primary
		Guionado proveedorGuionado() {
			return new Guionado();
		}

		/** Todos los centros responden con el guionado: sin pedir una credencial de Anthropic. */
		@Bean
		@Primary
		ProveedoresPorCentro proveedoresPorCentroGuionado(Guionado guionado) {
			return ProveedoresPorCentro.fijos(new ProveedoresDelAgente(guionado));
		}
	}

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired Guionado modelo;
	@Autowired LibroService libros;
	@Autowired ProcesamientoDeLibroService procesamiento;

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(10)).build();

	private Sesion conLibro;
	private Sesion sinLibro;
	private long libroId;

	@BeforeAll
	void sembrar() throws Exception {
		conLibro = altaCompleta("bibliografia-a");
		sinLibro = altaCompleta("bibliografia-b");
		OperatingActor admin = new OperatingActor(conLibro.cuentaId(), false, conLibro.organizationId());
		libroId = libros.subir(admin, conLibro.organizationId(), new DatosDeLibro(TITULO, null, null, null),
				new ArchivoSubido("libro.pdf", pdf()), true).id();
		for (int i = 0; i < 200 && !"LISTO".equals(estado()) && procesamiento.procesarSiguiente(Instant.now()); i++) {
			// la cola es global: puede haber libros de otras clases antes
		}
		assertThat(estado()).isEqualTo("LISTO");
	}

	@Test
	void responde_con_el_pasaje_del_libro_y_devuelve_la_fuente() throws Exception {
		modelo.cargar(buscar(TEMA), fin(TITULO + " (pág. 1) habla de la " + TEMA + "."));

		JsonNode r = preguntar(conLibro, "qué dice la bibliografía sobre la " + TEMA);

		assertThat(modelo.resultados.getFirst()).contains(TITULO);
		assertThat(r.get("fuentes")).hasSize(1);
		JsonNode fuente = r.get("fuentes").get(0);
		assertThat(fuente.get("libroId").asLong()).isEqualTo(libroId);
		assertThat(fuente.get("titulo").asString()).isEqualTo(TITULO);
		assertThat(fuente.get("paginaDesde").asInt()).isEqualTo(1);
		assertThat(fuente.get("extracto").asString()).contains(TEMA).hasSizeLessThanOrEqualTo(300);
	}

	@Test
	void lo_que_no_esta_en_los_libros_no_se_responde() throws Exception {
		modelo.cargar(buscar("ventisquero acuatico"), fin("De memoria."));

		JsonNode r = preguntar(conLibro, "qué dice la bibliografía sobre ventisquero acuatico");

		assertThat(r.get("texto").asString())
				.isEqualTo("No encontré eso en la bibliografía del centro, así que no te lo puedo responder.");
		assertThat(r.get("fuentes")).isEmpty();
	}

	@Test
	void otro_centro_no_ve_el_libro_y_le_dice_que_no_cargo_ninguno() throws Exception {
		modelo.cargar(buscar(TEMA), fin("De memoria."));

		JsonNode r = preguntar(sinLibro, "qué dice la bibliografía sobre la " + TEMA);

		assertThat(r.get("texto").asString()).isEqualTo(
				"El centro todavía no cargó libros en la bibliografía, así que no tengo de dónde responderte.");
		assertThat(modelo.resultados).isEmpty();
	}

	private String estado() {
		return jdbc.queryForObject("SELECT estado FROM libro WHERE id = ?", String.class, libroId);
	}

	private static TurnoDelAgente buscar(String pregunta) {
		return new TurnoDelAgente("", List.of(new LlamadaAHerramienta("c-" + UUID.randomUUID(),
				"buscar_en_bibliografia", "{\"pregunta\":\"" + pregunta + "\"}")), null, null);
	}

	private static TurnoDelAgente fin(String texto) {
		return new TurnoDelAgente(texto, List.of(), null, null);
	}

	private static byte[] pdf() throws IOException {
		try (PDDocument doc = new PDDocument()) {
			PDPage pagina = new PDPage();
			doc.addPage(pagina);
			try (PDPageContentStream contenido = new PDPageContentStream(doc, pagina)) {
				contenido.beginText();
				contenido.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 9);
				contenido.setLeading(12);
				contenido.newLineAtOffset(40, 750);
				for (int i = 0; i < 8; i++) {
					contenido.showText("La " + TEMA + " mejora con ejercicio progresivo y actividad diaria.");
					contenido.newLine();
				}
				contenido.endText();
			}
			ByteArrayOutputStream salida = new ByteArrayOutputStream();
			doc.save(salida);
			return salida.toByteArray();
		}
	}

	private JsonNode preguntar(Sesion sesion, String pregunta) throws Exception {
		HttpResponse<String> r = post("/api/v1/consultorios/" + sesion.consultorioId() + "/asistente/consultas",
				sesion.token(), JSON.writeValueAsString(Map.of("pregunta", pregunta)));
		assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
		return JSON.readTree(r.body());
	}

	private static String sufijo() {
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < 6; i++) {
			s.append((char) ('a' + ThreadLocalRandom.current().nextInt(26)));
		}
		return s.toString();
	}

	record Sesion(long cuentaId, String email, long organizationId, long consultorioId, String token) {
	}

	private Sesion altaCompleta(String etiqueta) throws Exception {
		String email = etiqueta + "-" + UUID.randomUUID() + "@ejemplo.test";
		String alta = "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\","
				+ "\"firstName\":\"Sintetica\",\"lastName\":\"DePrueba\","
				+ "\"organizationName\":\"Centro " + etiqueta + "\"}";
		HttpResponse<String> registro = post("/api/v1/auth/register", null, alta, "Idempotency-Key",
				UUID.randomUUID().toString());
		assertThat(registro.statusCode()).as(registro.body()).isEqualTo(202);
		assertThat(jdbc.update("UPDATE cuenta SET estado = 'ACTIVA' WHERE email_normalizado = ?",
				email.toLowerCase(Locale.ROOT))).isEqualTo(1);
		String pre = login(email);
		HttpResponse<String> contextos = http.send(HttpRequest.newBuilder(uri("/api/v1/me/contexts"))
				.header("Authorization", "Bearer " + pre).GET().build(), HttpResponse.BodyHandlers.ofString());
		JsonNode primero = JSON.readTree(contextos.body()).get(0);
		long organizationId = primero.get("organizationId").asLong();
		long consultorioId = primero.get("consultorioId").asLong();
		Long cuentaId = jdbc.queryForObject("SELECT id FROM cuenta WHERE email_normalizado = ?", Long.class,
				email.toLowerCase(Locale.ROOT));
		HttpResponse<String> contexto = post("/api/v1/auth/context", pre,
				"{\"organizationId\":" + organizationId + ",\"consultorioId\":" + consultorioId + "}");
		assertThat(contexto.statusCode()).as(contexto.body()).isEqualTo(200);
		return new Sesion(cuentaId, email, organizationId, consultorioId,
				JSON.readTree(contexto.body()).get("accessToken").asString());
	}

	private String login(String email) throws Exception {
		HttpResponse<String> login = post("/api/v1/auth/login", null,
				"{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
		assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
		return JSON.readTree(login.body()).get("accessToken").asString();
	}

	private HttpResponse<String> post(String ruta, String token, String cuerpo, String... headers) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri(ruta)).header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(cuerpo));
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		if (headers.length > 0) {
			builder.headers(headers);
		}
		return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String ruta) {
		return URI.create("http://localhost:" + puerto + ruta);
	}
}
