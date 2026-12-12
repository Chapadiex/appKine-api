package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.BibliografiaDelAgente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.platform.spi.modelo.agente.LlamadaAHerramienta;
import com.akine.platform.spi.modelo.agente.PedidoAlAgente;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;
import com.akine.platform.spi.modelo.agente.TurnoDelAgente;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** La bibliografia del centro en el agente, con un modelo guionado. */
class AgenteDelAsistenteBibliografiaTest {

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "PROFESIONAL");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 12, 12),
			ZoneId.of("America/Argentina/Cordoba"), null);
	private static final String TITULO = "Paquete de rehabilitacion, modulo 2";
	private static final String PASAJE = "El ejercicio terapeutico progresivo, 3 series de 10 repeticiones, se "
			+ "recomienda para el dolor lumbar cronico.";

	private final List<Map<String, Object>> buscadas = new ArrayList<>();
	private List<Map<String, Object>> pasajes = List.of(pasaje(5L, TITULO, 41, 43, PASAJE));
	private boolean sinLibros;
	private boolean disponible = true;

	private final HerramientaDelAgente bibliografia = herramienta(BibliografiaDelAgente.NOMBRE, entrada -> {
		buscadas.add(entrada);
		return new ResultadoDeHerramienta(sinLibros ? List.of() : pasajes,
				sinLibros ? List.of(BibliografiaDelAgente.SIN_LIBROS) : List.of(), null, false);
	});

	private final HerramientaDelAgente casos = herramienta("casos_persona", entrada -> new ResultadoDeHerramienta(
			List.of(Map.of("diagnostico", "Lumbalgia", "estado", "ABIERTO")), List.of(), null, false));

	@Test
	void responde_con_los_pasajes_y_devuelve_las_fuentes() {
		Modelo modelo = new Modelo(buscar("lumbalgia"), fin("Se recomiendan 3 series de 10 repeticiones de ejercicio "
				+ "terapeutico progresivo. Lo dice " + TITULO + " (págs. 41–43)."));

		RespuestaDelAsistente r = responder(modelo, "¿Qué ejercicios se recomiendan para la lumbalgia crónica?");

		assertThat(r.resultado()).isEqualTo(Resultado.RESPONDIDA);
		assertThat(r.texto()).startsWith("Se recomiendan 3 series de 10").contains(TITULO);
		assertThat(r.fuentes()).containsExactly(new FuenteDelAsistente(5L, TITULO, 41, 43, PASAJE));
		assertThat(r.filas()).isEmpty();
		assertThat(r.herramientas()).extracting(LlamadaRegistrada::herramienta, LlamadaRegistrada::filas)
				.containsExactly(org.assertj.core.groups.Tuple.tuple(BibliografiaDelAgente.NOMBRE, 1));
	}

	@Test
	void si_la_respuesta_no_nombra_el_libro_se_agrega_la_fuente() {
		Modelo modelo = new Modelo(buscar("lumbalgia"), fin("Se recomienda ejercicio progresivo."));

		RespuestaDelAsistente r = responder(modelo, "resumime lo de lumbalgia");

		assertThat(r.texto()).endsWith("Fuente: «" + TITULO + "» (págs. 41–43).");
	}

	@Test
	void las_fuentes_son_las_que_cita_y_el_extracto_se_recorta() {
		String largo = "Calor superficial. " + "x".repeat(400);
		pasajes = List.of(pasaje(5L, TITULO, 41, 43, PASAJE), pasaje(6L, "Manual de calor", 7, 7, largo));
		Modelo modelo = new Modelo(buscar("lumbalgia"), fin("Manual de calor, pág. 7: calor superficial."));

		RespuestaDelAsistente r = responder(modelo, "qué dice la bibliografía sobre el calor");

		assertThat(r.fuentes()).extracting(FuenteDelAsistente::libroId).containsExactly(6L);
		assertThat(r.fuentes().getFirst().extracto()).hasSize(300);
	}

	@Test
	void sin_pasajes_responde_el_texto_fijo_sin_volver_al_modelo() {
		pasajes = List.of();
		Modelo modelo = new Modelo(buscar("ondas de choque"), fin("Se indican 6 sesiones."));

		RespuestaDelAsistente r = responder(modelo, "¿Cuántas sesiones de ondas de choque se indican?");

		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_SIN_PASAJES);
		assertThat(r.fuentes()).isEmpty();
		assertThat(modelo.pedidos).hasSize(1);
	}

	@Test
	void sin_libros_responde_que_el_centro_no_cargo() {
		sinLibros = true;
		Modelo modelo = new Modelo(buscar("lumbalgia"), fin("De memoria: hacer ejercicio."));

		RespuestaDelAsistente r = responder(modelo, "¿Qué ejercicios se recomiendan para la lumbalgia?");

		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_SIN_LIBROS);
	}

	@Test
	void si_el_modelo_contesta_de_memoria_busca_el_sistema_y_descarta_lo_que_redacto() {
		pasajes = List.of();
		Modelo modelo = new Modelo(fin("Hay que hacer puentes y planchas."));

		RespuestaDelAsistente r = responder(modelo, "Juan tiene lumbalgia, ¿qué ejercicios le sirven?");

		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_SIN_PASAJES);
		assertThat(buscadas).containsExactly(Map.of("pregunta", "Juan tiene lumbalgia, ¿qué ejercicios le sirven?"));
	}

	@Test
	void un_pedido_clinico_ya_no_se_niega_se_responde_con_los_libros() {
		Modelo modelo = new Modelo(fin("De memoria: planchas."),
				fin(TITULO + " (pág. 41) recomienda ejercicio progresivo."));

		RespuestaDelAsistente r = responder(modelo, "¿Qué ejercicios le recomendás para lumbalgia?");

		assertThat(r.resultado()).isEqualTo(Resultado.RESPONDIDA);
		assertThat(r.texto()).startsWith(TITULO);
		assertThat(r.fuentes()).hasSize(1);
		assertThat(modelo.pedidos).hasSize(2);
	}

	@Test
	void una_negativa_clinica_del_modelo_sin_mirar_los_libros_los_consulta() {
		pasajes = List.of();
		Modelo modelo = new Modelo(pide("fuera_de_alcance", "{\"motivo\":\"conducta_clinica\"}"));

		RespuestaDelAsistente r = responder(modelo, "¿Qué le indico a Juan para la lumbalgia?");

		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_SIN_PASAJES);
		assertThat(buscadas).hasSize(1);
	}

	@Test
	void una_cifra_que_no_esta_en_los_pasajes_se_rechaza_y_al_insistir_cita_textual() {
		Modelo modelo = new Modelo(buscar("lumbalgia"), fin("Se indican 24 sesiones."), fin("Son 24 sesiones."));

		RespuestaDelAsistente r = responder(modelo, "¿Cuántas sesiones se indican para la lumbalgia?");

		assertThat(r.texto()).doesNotContain("24").startsWith("Según la bibliografía del centro:").contains(PASAJE);
		assertThat(r.fuentes()).hasSize(1);
	}

	@Test
	void combina_los_datos_de_la_persona_con_la_bibliografia() {
		Modelo modelo = new Modelo(pide("casos_persona", "{}"), buscar("lumbalgia"),
				fin("El caso es de {{r1.f1.diagnostico}}.\n" + TITULO + " (pág. 42) describe ejercicio progresivo."));

		RespuestaDelAsistente r = responder(modelo, "Juan tiene lumbalgia, ¿qué ejercicios le sirven?");

		assertThat(r.texto()).contains("El caso es de Lumbalgia.", "ejercicio progresivo");
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("diagnostico", "Lumbalgia"));
		assertThat(r.fuentes()).hasSize(1);
	}

	@Test
	void con_datos_y_sin_pasajes_muestra_los_datos_y_el_texto_fijo() {
		pasajes = List.of();
		Modelo modelo = new Modelo(pide("casos_persona", "{}"), buscar("lumbalgia"), fin("Haga planchas."));

		RespuestaDelAsistente r = responder(modelo, "Juan tiene lumbalgia, ¿qué ejercicios le sirven?");

		assertThat(r.texto()).contains("Lumbalgia", AgenteDelAsistente.TEXTO_SIN_PASAJES).doesNotContain("planchas");
		assertThat(r.fuentes()).isEmpty();
	}

	@Test
	void sin_la_herramienta_disponible_el_asistente_sigue_como_antes() {
		disponible = false;
		Modelo modelo = new Modelo(fin("No se usa."));

		RespuestaDelAsistente r = responder(modelo, "¿Qué ejercicios le recomendás?");

		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_CONDUCTA_CLINICA);
		assertThat(modelo.pedidos).isEmpty();
		assertThat(buscadas).isEmpty();

		responder(modelo, "vino Juan?");
		assertThat(modelo.pedidos.getFirst().herramientas())
				.noneMatch(d -> d.nombre().equals(BibliografiaDelAgente.NOMBRE))
				.contains(AgenteDelAsistente.DEFINICION_FUERA_DE_ALCANCE);
	}

	@Test
	void el_paso_se_muestra_como_buscar_en_la_bibliografia() {
		assertThat(PasosDeLaConsulta.deHerramienta(BibliografiaDelAgente.NOMBRE, Map.of()))
				.isEqualTo("Buscar en la bibliografía");
	}

	private RespuestaDelAsistente responder(Modelo modelo, String pregunta) {
		return new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(bibliografia, casos)), new AuditoriaDelAsistente(entrada -> {
		}), "SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC())
				.responder(ACTOR, CTX, pregunta, List.of(), null);
	}

	private HerramientaDelAgente herramienta(String nombre,
			java.util.function.Function<Map<String, Object>, ResultadoDeHerramienta> ejecucion) {
		return new HerramientaDelAgente() {
			@Override
			public String nombre() {
				return nombre;
			}

			@Override
			public String descripcion() {
				return nombre;
			}

			@Override
			public String esquemaEntrada() {
				return "{\"type\":\"object\"}";
			}

			@Override
			public boolean disponiblePara(ActorDelAsistente actor) {
				return disponible || !nombre.equals(BibliografiaDelAgente.NOMBRE);
			}

			@Override
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) {
				return ejecucion.apply(entrada);
			}
		};
	}

	private static Map<String, Object> pasaje(long libroId, String titulo, int desde, int hasta, String texto) {
		return Map.of(BibliografiaDelAgente.LIBRO_ID, libroId, BibliografiaDelAgente.TITULO, titulo,
				BibliografiaDelAgente.PAGINA_DESDE, desde, BibliografiaDelAgente.PAGINA_HASTA, hasta,
				BibliografiaDelAgente.TEXTO, texto);
	}

	private static TurnoDelAgente buscar(String pregunta) {
		return pide(BibliografiaDelAgente.NOMBRE, "{\"pregunta\":\"" + pregunta + "\"}");
	}

	private static TurnoDelAgente pide(String herramienta, String entrada) {
		return new TurnoDelAgente(null, List.of(new LlamadaAHerramienta("l-" + herramienta, herramienta, entrada)),
				null, null);
	}

	private static TurnoDelAgente fin(String texto) {
		return new TurnoDelAgente(texto, List.of(), null, null);
	}

	/** Devuelve los turnos en orden y repite el ultimo. */
	private static final class Modelo implements ProveedorDeAgente {

		final List<PedidoAlAgente> pedidos = new ArrayList<>();
		private final List<TurnoDelAgente> turnos;

		Modelo(TurnoDelAgente... turnos) {
			this.turnos = List.of(turnos);
		}

		@Override
		public String nombre() {
			return "grabado";
		}

		@Override
		public TurnoDelAgente responder(PedidoAlAgente pedido) {
			pedidos.add(pedido);
			return turnos.get(Math.min(pedidos.size(), turnos.size()) - 1);
		}
	}
}
