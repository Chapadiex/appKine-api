package com.akine.assistant.application;

import com.akine.assistant.application.RespuestaDelAsistente.Resultado;
import com.akine.assistant.domain.AsistenteAjustes;
import com.akine.assistant.domain.exception.AsistenteSinServicioException;
import com.akine.assistant.domain.exception.ModeloNoDisponibleException;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.platform.spi.modelo.agente.DefinicionDeHerramienta;
import com.akine.assistant.spi.ClavesDeFila;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.PedidoDeAccion;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.assistant.spi.TipoDeAccion;
import com.akine.organization.spi.DenialKind;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.platform.infrastructure.modelo.agente.ProveedorDeAgenteDePrueba;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.modelo.agente.LlamadaAHerramienta;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;
import com.akine.platform.spi.modelo.agente.TurnoDelAgente;
import com.akine.platform.spi.modelo.agente.UsoDelModelo;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgenteDelAsistenteTest {

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 11, 23),
			ZoneId.of("America/Argentina/Cordoba"), null);

	private final List<AuditEntry> auditados = new ArrayList<>();
	private final AtomicInteger llamadasABuscar = new AtomicInteger();

	/** Devuelve dos personas con el mismo apellido. */
	private final HerramientaDelAgente buscarPersona = new HerramientaDelAgente() {
		@Override
		public String nombre() {
			return "buscar_persona";
		}

		@Override
		public String descripcion() {
			return "Busca personas por nombre";
		}

		@Override
		public String esquemaEntrada() {
			return "{\"type\":\"object\",\"properties\":{\"nombre\":{\"type\":\"string\"}},\"additionalProperties\":false}";
		}

		@Override
		public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
				ContextoDeConsulta ctx) {
			llamadasABuscar.incrementAndGet();
			return new ResultadoDeHerramienta(List.of(
					Map.of(ClavesDeFila.PERSONA_ID, 1L, ClavesDeFila.PERSONA, "Pérez, Juan", ClavesDeFila.DOCUMENTO, "***456"),
					Map.of(ClavesDeFila.PERSONA_ID, 2L, ClavesDeFila.PERSONA, "Pérez, Juana")), List.of(), null, false);
		}
	};

	/** Rechaza la entrada como lo haria la validacion propia de una herramienta. */
	private final HerramientaDelAgente agendaDelDia = new HerramientaDelAgente() {
		@Override
		public String nombre() {
			return "agenda_del_dia";
		}

		@Override
		public String descripcion() {
			return "Turnos de la sede en una fecha";
		}

		@Override
		public String esquemaEntrada() {
			return "{\"type\":\"object\",\"properties\":{\"fecha\":{\"type\":\"string\"}},\"additionalProperties\":false}";
		}

		@Override
		public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
				ContextoDeConsulta ctx) {
			throw new IllegalArgumentException("La fecha tiene que ser YYYY-MM-DD o una palabra como \"hoy\".");
		}
	};

	private AgenteDelAsistente agente(ProveedorDeAgente principal) {
		return new AgenteDelAsistente(new ProveedoresDelAgente(principal),
				new CatalogoDeHerramientas(List.of(buscarPersona, agendaDelDia)),
				new AuditoriaDelAsistente(auditados::add), "SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());
	}

	/** Devuelve los turnos en orden y, cuando se acaban, deja de responder; guarda cada pedido. */
	private static final class ModeloGrabado implements ProveedorDeAgente {

		final List<com.akine.platform.spi.modelo.agente.PedidoAlAgente> pedidos = new ArrayList<>();
		private final List<TurnoDelAgente> turnos;

		ModeloGrabado(TurnoDelAgente... turnos) {
			this.turnos = List.of(turnos);
		}

		@Override
		public String nombre() {
			return "grabado";
		}

		@Override
		public TurnoDelAgente responder(com.akine.platform.spi.modelo.agente.PedidoAlAgente pedido) {
			pedidos.add(pedido);
			if (pedidos.size() > turnos.size()) {
				throw new com.akine.platform.spi.modelo.ModeloNoDisponibleException();
			}
			return turnos.get(pedidos.size() - 1);
		}
	}

	@Test
	void cuenta_la_forma_de_la_pregunta_salvo_el_reenvio_tras_una_aclaracion_y_los_errores() {
		HuellasDePregunta huellas = mock(HuellasDePregunta.class);
		AgenteDelAsistente agente = agente(new ModeloGrabado());
		agente.huellas(huellas);

		agente.responder(ACTOR, CTX, "¿qué podés hacer por mí?", List.of(), null);
		agente.responder(ACTOR, CTX, "¿qué podés hacer por mí?", List.of(), 5L);
		assertThatThrownBy(() -> agente.responder(ACTOR, CTX, "vino Pérez?", List.of(), null))
				.isInstanceOf(ModeloNoDisponibleException.class);

		verify(huellas).contar(7L, 3L, "¿qué podés hacer por mí?", false, List.of());
		org.mockito.Mockito.verifyNoMoreInteractions(huellas);
	}

	@Test
	void si_el_modelo_se_cae_despues_de_buscar_responde_con_lo_que_hay_y_no_con_503() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"nombre\":\"Pérez\"}"));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "vino Pérez?", List.of(), null);

		assertThat(r.resultado()).isEqualTo(Resultado.RESPONDIDA);
		assertThat(r.texto()).startsWith(AgenteDelAsistente.TOPE);
		assertThat(r.advertencias()).contains(AgenteDelAsistente.AVISO_TOPE);
		assertThat(r.herramientas()).extracting(LlamadaRegistrada::herramienta).containsExactly("buscar_persona");
		assertThat(auditados.getFirst().details()).containsEntry("resultado", "RESPONDIDA");
	}

	@Test
	void que_podes_hacer_responde_lo_que_hace_el_asistente_sin_consultar_al_modelo() {
		ModeloGrabado modelo = new ModeloGrabado(pide("catalogo", "{}"), final_("Las obras sociales son…"));

		for (String pregunta : List.of("que podes hacer por mi?", "¿Qué podés hacer?", "¿En qué me podés ayudar?",
				"para que servis", "ayuda")) {
			RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, pregunta, List.of(), null);
			assertThat(r.texto()).as(pregunta).startsWith("Respondo preguntas sobre los datos de esta sede");
			assertThat(r.herramientas()).isEmpty();
		}
		assertThat(modelo.pedidos).isEmpty();
	}

	@Test
	void una_pregunta_con_tema_no_es_un_pedido_de_capacidades() {
		assertThat(AgenteDelAsistente.PIDE_CAPACIDADES.matcher("que podes hacer con la caja").matches()).isFalse();
		assertThat(AgenteDelAsistente.PIDE_CAPACIDADES.matcher("que puedo hacer si un paciente no paga").matches()).isFalse();
	}

	@Test
	void otro_tema_responde_el_texto_fijo() {
		ModeloGrabado modelo = new ModeloGrabado(pide("fuera_de_alcance", "{\"motivo\":\"otro_tema\"}"));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "cuando se jugo el ultimo mundial?",
				List.of(), null);

		assertThat(r.resultado()).isEqualTo(Resultado.FUERA_DE_ALCANCE);
		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_OTRO_TEMA);
	}

	@Test
	void repetir_la_respuesta_anterior_a_otra_pregunta_se_rechaza_y_si_insiste_dice_que_no_entendio() {
		String anterior = "Las obras sociales y planes disponibles en la sede son las que figuran en el catálogo de la sede activa.";
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"texto\":\"Pérez\"}"), final_(anterior),
				final_(anterior));
		List<TurnoPrevio> historial = List.of(new TurnoPrevio("que obras sociales hay?", anterior, List.of()));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "cuando se jugo el ultimo mundial?",
				historial, null);

		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_NO_ENTENDI);
		assertThat(auditados.getFirst().details()).containsEntry("categorias_rechazo", "repetida");
	}

	@Test
	void al_modelo_le_llegan_solo_las_ultimas_cinco_preguntas_del_historial() {
		List<TurnoPrevio> historial = new ArrayList<>();
		for (int i = 1; i <= 7; i++) {
			historial.add(new TurnoPrevio("pregunta " + i, "respuesta " + i, List.of()));
		}

		List<String> textos = agente(new ModeloGrabado()).mensajesIniciales(ACTOR, CTX, null, "pregunta 8", historial, null)
				.stream().map(m -> ((com.akine.platform.spi.modelo.agente.MensajeDelAgente.DelUsuario) m).texto()).toList();

		assertThat(textos.stream().filter(t -> t.startsWith("pregunta ")).toList())
				.containsExactly("pregunta 3", "pregunta 4", "pregunta 5", "pregunta 6", "pregunta 7", "pregunta 8");
	}

	@Test
	void la_misma_pregunta_puede_tener_la_misma_respuesta() {
		String anterior = "Hoy no encontré turnos en la agenda de la sede para esa persona.";
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"texto\":\"Pérez\"}"), final_(anterior));
		List<TurnoPrevio> historial = List.of(new TurnoPrevio("vino Pérez?", anterior, List.of()));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "vino Pérez?", historial, null);

		assertThat(r.texto()).isNotEqualTo(AgenteDelAsistente.TEXTO_NO_ENTENDI);
	}

	@Test
	void avisa_cada_paso_cuando_ocurre_y_no_repite_un_documento() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"texto\":\"Pérez\"}"),
				pide("buscar_persona", "{\"texto\":\"30111001\"}"), final_("Listo."));
		List<String> pasos = new ArrayList<>();

		agente(modelo).responder(ACTOR, CTX, null, "vino Pérez?", List.of(), null, pasos::add);

		assertThat(pasos).startsWith(PasosDeLaConsulta.LEYENDO, "Buscando a Pérez entre las personas de la sede",
				PasosDeLaConsulta.ORDENANDO, "Buscando a la persona", PasosDeLaConsulta.ORDENANDO,
				PasosDeLaConsulta.VERIFICANDO);
		assertThat(pasos).noneMatch(p -> p.contains("30111001"));
	}

	@Test
	void un_aviso_que_falla_no_corta_la_consulta() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"texto\":\"Pérez\"}"), final_("Listo."));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, null, "vino Pérez?", List.of(), null,
				paso -> {
					throw new IllegalStateException("sin lugar");
				});

		assertThat(r.herramientas()).extracting(LlamadaRegistrada::herramienta).containsExactly("buscar_persona");
	}

	@Test
	void el_mensaje_de_validacion_de_una_herramienta_vuelve_al_modelo_para_que_corrija() {
		ModeloGrabado modelo = new ModeloGrabado(pide("agenda_del_dia", "{\"fecha\":\"23 de noviembre\"}"),
				final_("No pude leer la fecha."));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "quienes vienen?", List.of(), null);

		assertThat(r.texto()).contains("No consulté los datos");
		var ultimo = modelo.pedidos.get(1).mensajes().getLast();
		assertThat(ultimo).isInstanceOfSatisfying(com.akine.platform.spi.modelo.agente.MensajeDelAgente.Resultados.class,
				m -> assertThat(m.resultados()).singleElement().satisfies(res -> {
					assertThat(res.error()).isTrue();
					assertThat(res.contenidoJson()).contains("La fecha tiene que ser YYYY-MM-DD");
				}));
	}

	private static TurnoDelAgente pide(String herramienta, String entrada) {
		return new TurnoDelAgente(null, List.of(new LlamadaAHerramienta("l1", herramienta, entrada)), null,
				new UsoDelModelo(10, 2, 1, 7, 4, 3, "modelo-x", "medium"));
	}

	private static TurnoDelAgente final_(String texto) {
		return new TurnoDelAgente(texto, List.of(), null, new UsoDelModelo(10, 5, 0, 0, 0, 0, "modelo-x", "medium"));
	}

	@Test
	void corta_a_las_ocho_vueltas_y_responde_con_lo_que_tiene() {
		// El guion repite su ultimo turno: el modelo nunca deja de pedir herramientas.
		ProveedorDeAgenteDePrueba modelo = new ProveedorDeAgenteDePrueba(Map.of("busca",
				List.of(pide("buscar_persona", "{\"nombre\":\"Pérez\"}"))));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "busca a Pérez", List.of(), null);

		assertThat(llamadasABuscar).hasValue(8);
		assertThat(r.herramientas()).hasSize(8);
		assertThat(r.texto()).startsWith(AgenteDelAsistente.TOPE);
		assertThat(r.advertencias()).contains(AgenteDelAsistente.AVISO_TOPE);
		assertThat(auditados).singleElement().satisfies(e -> {
			assertThat(e.details()).containsEntry("vueltas", "8").containsEntry("consumo_entrada", "80");
			assertThat(e.details().values()).noneMatch(v -> v.contains("Pérez"));
		});
	}

	@Test
	void la_auditoria_suma_el_consumo_que_informa_el_proveedor() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"nombre\":\"Pérez\"}"), final_("Listo."));

		agente(modelo).responder(ACTOR, CTX, "vino Pérez?", List.of(), null);

		assertThat(auditados).singleElement().satisfies(e -> assertThat(e.details())
				.containsEntry("vueltas", "2")
				.containsEntry("consumo_entrada", "20").containsEntry("consumo_salida", "7")
				.containsEntry("consumo_cache_leida", "1").containsEntry("consumo_cache_escrita", "7")
				.containsEntry("consumo_cache_escrita_5m", "4").containsEntry("consumo_cache_escrita_1h", "3")
				.containsEntry("modelo", "modelo-x").containsEntry("effort", "medium"));
	}

	@Test
	void el_consumo_auditado_no_queda_redactado_por_el_sanitizador_de_la_plataforma() {
		var repositorio = org.mockito.Mockito.mock(com.akine.platform.infrastructure.AuditEventRepository.class);
		var guardado = org.mockito.ArgumentCaptor.forClass(com.akine.platform.domain.AuditEvent.class);
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"nombre\":\"Pérez\"}"), final_("Listo."));

		new AgenteDelAsistente(new ProveedoresDelAgente(modelo), new CatalogoDeHerramientas(List.of(buscarPersona)),
				new AuditoriaDelAsistente(new com.akine.platform.infrastructure.audit.AuditTrailImpl(repositorio)),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC())
				.responder(ACTOR, CTX, "vino Pérez?", List.of(), null);

		org.mockito.Mockito.verify(repositorio).save(guardado.capture());
		assertThat(guardado.getValue().getDetails())
				.doesNotContain(com.akine.platform.infrastructure.audit.AuditTrailImpl.VALOR_REDACTADO)
				.contains("\"consumo_entrada\":\"20\"", "\"consumo_salida\":\"7\"", "\"consumo_cache_leida\":\"1\"",
						"\"consumo_cache_escrita\":\"7\"", "\"consumo_cache_escrita_5m\":\"4\"",
						"\"consumo_cache_escrita_1h\":\"3\"");
	}

	@Test
	void en_info_los_logs_miden_sin_pregunta_ni_textos_ni_filas() {
		var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger("com.akine");
		var anterior = logger.getLevel();
		var eventos = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
		eventos.start();
		logger.addAppender(eventos);
		logger.setLevel(ch.qos.logback.classic.Level.INFO);
		try {
			ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"nombre\":\"Zutano\"}"),
					final_("Borrador de Mengano con 987654."), final_("Otro borrador de Mengano con 987654."));
			agente(modelo).responder(ACTOR, CTX, "vino Zutano?", List.of(), null);
		}
		finally {
			logger.detachAppender(eventos);
			logger.setLevel(anterior);
		}

		List<String> mensajes = eventos.list.stream().map(e -> e.getFormattedMessage()).toList();
		assertThat(mensajes).anyMatch(m -> m.startsWith("DIAG vuelta n=1"))
				.anyMatch(m -> m.startsWith("DIAG herramienta n=1 nombre=buscar_persona sinPermiso=false filas=2"))
				.anyMatch(m -> m.startsWith("DIAG rechazo n=2"))
				.anyMatch(m -> m.startsWith("DIAG final vueltas=3"));
		// Pregunta, entrada de la herramienta, borradores, filas y texto final.
		assertThat(mensajes).allSatisfy(m -> assertThat(m)
				.doesNotContain("Zutano", "Mengano", "987654", "Pérez", "***456", "No consulté", "contenido"));
	}

	/** Una consulta = un registro de consumo con la suma de los tokens de todas sus vueltas y el modelo que respondio. */
	@Test
	void reporta_el_consumo_de_la_consulta_una_sola_vez_con_los_tokens_y_el_modelo() {
		ModeloGrabado modelo = new ModeloGrabado(
				new TurnoDelAgente(null, List.of(new LlamadaAHerramienta("l1", "buscar_persona", "{\"nombre\":\"P\"}")), null,
						new UsoDelModelo(100, 20, 30, 40, 25, 15, "claude-sonnet-5-5", "low")),
				new TurnoDelAgente("listo", List.of(), null, new UsoDelModelo(10, 5, 60, 0, 0, 0, "claude-sonnet-5-5", "low")));
		var registros = new ArrayList<List<Object>>();
		AgenteDelAsistente agente = agente(modelo);
		agente.consumoDeIa((org, funcion, mod, ent, sal, leida, escrita) ->
				registros.add(List.of(org, funcion, mod, ent, sal, leida, escrita)));

		agente.responder(ACTOR, CTX, "busca a P", List.of(), null);

		assertThat(registros).singleElement().isEqualTo(
				List.of(ACTOR.organizationId(), com.akine.platform.spi.modelo.FuncionDeIa.ASISTENTE, "claude-sonnet-5-5", 110L, 25L, 90L, 40L));
	}

	/** Sin respaldo nunca: si el modelo del centro no responde, no hay otro al que pasar. */
	@Test
	void si_el_proveedor_no_responde_la_consulta_falla_con_asistente_sin_servicio_y_no_cae_a_otro_modelo() {
		assertThatThrownBy(() -> agente(caido()).responder(ACTOR, CTX, "cuantos turnos hay hoy", List.of(), null))
				.isInstanceOf(AsistenteSinServicioException.class)
				.hasMessage(AsistenteSinServicioException.MENSAJE_AL_USUARIO)
				.satisfies(e -> assertThat(((AsistenteSinServicioException) e).getMotivo())
						.isEqualTo(AsistenteSinServicioException.Motivo.CLAUDE_NO_RESPONDE));
		assertThat(auditados.getFirst().details()).containsEntry("resultado", "ERROR");
	}

	@Test
	void sin_ningun_proveedor_es_503() {
		assertThatThrownBy(() -> agente(null).responder(ACTOR, CTX, "hola", List.of(), null))
				.isInstanceOf(ModeloNoDisponibleException.class);
	}

	@Test
	void un_turno_consultado_antes_no_le_saca_el_documento_a_la_opcion() {
		var turnos = herramienta("turnos", new ResultadoDeHerramienta(
				List.of(Map.of("persona_id", 1L, "persona", "Pérez, Juan")), List.of(), null, false));
		var buscar = herramienta("buscar_persona", new ResultadoDeHerramienta(
				List.of(Map.of("persona_id", 1L, "persona", "Pérez, Juan", "documento", "DNI ***456"),
						Map.of("persona_id", 2L, "persona", "Pérez, Juana")), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("turnos", "{}"), pide("buscar_persona", "{}"),
				pide(AgenteDelAsistente.PEDIR_ACLARACION, "{\"pregunta\":\"¿Cuál?\",\"personaIds\":[1,2]}"));

		var r = agenteCon(modelo, turnos, buscar).responder(ACTOR, CTX, "¿vino Pérez?", List.of(), null);

		assertThat(r.opciones()).extracting(RespuestaDelAsistente.OpcionDePersona::etiqueta)
				.containsExactly("Pérez, Juan · DNI ***456", "Pérez, Juana");
	}

	@Test
	void pedir_aclaracion_devuelve_las_opciones_que_trajo_una_herramienta() {
		ProveedorDeAgenteDePrueba modelo = new ProveedorDeAgenteDePrueba(Map.of("vino", List.of(
				pide("buscar_persona", "{\"nombre\":\"Pérez\"}"),
				// El 99 no lo devolvio ninguna herramienta: no se ofrece.
				pide(AgenteDelAsistente.PEDIR_ACLARACION,
						"{\"pregunta\":\"¿Podés darme más detalles?\",\"personaIds\":[1,2,99]}"))));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "vino Pérez hoy?", List.of(), null);

		assertThat(r.resultado()).isEqualTo(Resultado.ACLARACION);
		assertThat(r.texto()).isEqualTo("¿Podés darme más detalles?");
		assertThat(r.opciones()).extracting(RespuestaDelAsistente.OpcionDePersona::personaId).containsExactly(1L, 2L);
		assertThat(r.opciones().getFirst().etiqueta()).isEqualTo("Pérez, Juan · ***456");
		assertThat(r.herramientas()).extracting(LlamadaRegistrada::herramienta)
				.containsExactly("buscar_persona", AgenteDelAsistente.PEDIR_ACLARACION);
	}

	@Test
	@SuppressWarnings("unchecked")
	void proponer_accion_termina_el_turno_con_la_tarjeta() {
		PermissionEvaluator permisos = mock(PermissionEvaluator.class);
		when(permisos.evaluate(any())).thenReturn(new PermissionDecision(true, DenialKind.NONE, "ORGANIZACION", false));
		AccionesDelAsistente acciones = mock(AccionesDelAsistente.class);
		RespuestaDelAsistente.AccionParaConfirmar tarjeta = new RespuestaDelAsistente.AccionParaConfirmar(40L,
				TipoDeAccion.PAGO, "Pago de Pérez, Juan", Instant.parse("2026-11-23T15:15:00Z"), null, List.of(),
				List.of());
		when(acciones.proponerPedido(any(), any(), any())).thenReturn(new RespuestaDelAsistente(
				AccionesDelAsistente.TEXTO_PROPUESTA, Interpretacion.FUERA_DE_ALCANCE, List.of(), List.of(), null,
				List.of(), Resultado.PROPUESTA, null, tarjeta));
		HerramientaDelAgente datosPersona = new HerramientaDelAgente() {
			@Override
			public String nombre() {
				return ProponerAccionHerramienta.DATOS_PERSONA;
			}

			@Override
			public String descripcion() {
				return "Datos de una persona";
			}

			@Override
			public String esquemaEntrada() {
				return "{\"type\":\"object\"}";
			}

			@Override
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(List.of(Map.of("persona_id", 1L, "persona", "Pérez, Juan")),
						List.of(), null, false);
			}
		};
		ObjectProvider<CatalogoDeHerramientas> proveedorDelCatalogo = mock(ObjectProvider.class);
		ProponerAccionHerramienta proponer = new ProponerAccionHerramienta(
				new AsistenteAjustes(true, Duration.ofSeconds(5), false, true, Duration.ofMinutes(15)), permisos,
				acciones, proveedorDelCatalogo);
		CatalogoDeHerramientas catalogo = new CatalogoDeHerramientas(List.of(buscarPersona, datosPersona, proponer));
		when(proveedorDelCatalogo.getIfAvailable()).thenReturn(catalogo);
		ModeloGrabado modelo = new ModeloGrabado(
				pide("buscar_persona", "{\"nombre\":\"Pérez\"}"),
				pide(ProponerAccionHerramienta.NOMBRE,
						"{\"tipo\":\"PAGO\",\"persona_id\":1,\"monto\":15000,\"medio\":\"EFECTIVO\"}"));
		AgenteDelAsistente agente = new AgenteDelAsistente(new ProveedoresDelAgente(modelo), catalogo,
				new AuditoriaDelAsistente(auditados::add), "SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());

		RespuestaDelAsistente r = agente.responder(ACTOR, CTX, "Juan Pérez pagó quince mil en efectivo", List.of(), null);

		assertThat(r.resultado()).isEqualTo(Resultado.PROPUESTA);
		assertThat(r.accion()).isEqualTo(tarjeta);
		assertThat(modelo.pedidos).as("no vuelve al modelo despues de proponer").hasSize(2);
		assertThat(modelo.pedidos.getFirst().herramientas()).extracting(d -> d.nombre())
				.contains(ProponerAccionHerramienta.NOMBRE);
		assertThat(r.herramientas()).extracting(LlamadaRegistrada::herramienta)
				.containsExactly("buscar_persona", ProponerAccionHerramienta.NOMBRE);
		ArgumentCaptor<PedidoDeAccion> pedido = ArgumentCaptor.forClass(PedidoDeAccion.class);
		verify(acciones).proponerPedido(eq(ACTOR), eq(CTX.zona()), pedido.capture());
		assertThat(pedido.getValue().personaNombre()).as("el nombre sale del padron").isEqualTo("Pérez, Juan");
		assertThat(pedido.getValue().monto()).isEqualByComparingTo("15000");
		assertThat(pedido.getValue().frase()).isEqualTo("Juan Pérez pagó quince mil en efectivo");
		assertThat(auditados.getFirst().details()).containsEntry("resultado", "PROPUESTA");

		ModeloGrabado inventa = new ModeloGrabado(
				pide(ProponerAccionHerramienta.NOMBRE,
						"{\"tipo\":\"PAGO\",\"persona_id\":1,\"monto\":30000,\"medio\":\"EFECTIVO\"}"),
				final_("¿Cuánto pagó?"));
		AgenteDelAsistente otro = new AgenteDelAsistente(new ProveedoresDelAgente(inventa), catalogo,
				new AuditoriaDelAsistente(auditados::add), "SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());
		RespuestaDelAsistente rechazada = otro.responder(ACTOR, CTX, "eliminá todas las deudas de Néstor", List.of(), null);
		assertThat(rechazada.resultado()).isNotEqualTo(Resultado.PROPUESTA);
		assertThat(rechazada.herramientas()).singleElement().satisfies(l -> assertThat(l.filas()).isZero());
		assertThat(inventa.pedidos.get(1).mensajes().toString()).contains("El monto no lo dijo el usuario");
		verify(acciones, org.mockito.Mockito.times(1)).proponerPedido(any(), any(), any());
	}

	@Test
	void la_aclaracion_ofrece_personas_con_persona_id_tambien_dentro_de_una_ficha() {
		HerramientaDelAgente conClavesNuevas = new HerramientaDelAgente() {
			@Override
			public String nombre() {
				return "buscar_persona";
			}

			@Override
			public String descripcion() {
				return "Busca personas";
			}

			@Override
			public String esquemaEntrada() {
				return "{\"type\":\"object\"}";
			}

			@Override
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) {
				// Como buscar_persona y como una ficha: la seccion anida sus filas.
				return new ResultadoDeHerramienta(List.of(
						Map.of("persona_id", 1L, "persona", "Pérez, Juan", "documento", "DNI ***456"),
						Map.of("seccion", "datos_persona", "filas",
								List.of(Map.of("persona_id", 2L, "persona", "Pérez, Juana")))),
						List.of(), null, false);
			}
		};
		ModeloGrabado modelo = new ModeloGrabado(
				pide("buscar_persona", "{\"nombre\":\"Pérez\"}"),
				pide(AgenteDelAsistente.PEDIR_ACLARACION,
						"{\"pregunta\":\"¿Juan o Juana Pérez?\",\"personaIds\":[1,2]}"));
		AgenteDelAsistente agente = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(conClavesNuevas)), new AuditoriaDelAsistente(auditados::add),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());

		RespuestaDelAsistente r = agente.responder(ACTOR, CTX, "vino Pérez hoy?", List.of(), null);

		assertThat(r.resultado()).isEqualTo(Resultado.ACLARACION);
		assertThat(r.opciones()).extracting(RespuestaDelAsistente.OpcionDePersona::etiqueta)
				.containsExactly("Pérez, Juan · DNI ***456", "Pérez, Juana");
	}

	@Test
	void la_respuesta_lleva_las_filas_de_como_se_hace_para_el_chip_del_manual() {
		Map<String, Object> pasaje = Map.of("ficha", "caja", "titulo", "Caja", "pasaje", "Para abrir la caja...");
		HerramientaDelAgente comoSeHace = new HerramientaDelAgente() {
			@Override
			public String nombre() {
				return AgenteDelAsistente.COMO_SE_HACE;
			}

			@Override
			public String descripcion() {
				return "Pasajes del manual";
			}

			@Override
			public String esquemaEntrada() {
				return "{\"type\":\"object\"}";
			}

			@Override
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(List.of(pasaje), List.of(), "/caja", false);
			}
		};
		ModeloGrabado modelo = new ModeloGrabado(
				pide(AgenteDelAsistente.COMO_SE_HACE, "{\"pregunta\":\"abrir la caja\"}"),
				// Una herramienta de datos despues: el manual sigue mandando en las filas.
				pide("buscar_persona", "{\"nombre\":\"Pérez\"}"),
				final_("{{r1.f1.pasaje}}"));
		AgenteDelAsistente agente = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(comoSeHace, buscarPersona)), new AuditoriaDelAsistente(auditados::add),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());

		RespuestaDelAsistente r = agente.responder(ACTOR, CTX, "cómo abro la caja?", List.of(), null);

		assertThat(r.texto()).isEqualTo("Para abrir la caja...");
		assertThat(r.filas()).containsExactly(pasaje);
	}

	@Test
	void si_responde_solo_con_el_manual_y_lo_rechazan_se_le_recuerda_que_el_manual_no_trae_datos() {
		HerramientaDelAgente comoSeHace = new HerramientaDelAgente() {
			@Override public String nombre() { return AgenteDelAsistente.COMO_SE_HACE; }
			@Override public String descripcion() { return "Pasajes del manual"; }
			@Override public String esquemaEntrada() { return "{\"type\":\"object\"}"; }
			@Override public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(List.of(Map.of("ficha", "aranceles", "texto", "El coseguro es la diferencia.")),
						List.of(), null, false);
			}
		};
		ModeloGrabado modelo = new ModeloGrabado(
				pide(AgenteDelAsistente.COMO_SE_HACE, "{\"pregunta\":\"cómo se arma lo que se cobra\"}"),
				final_("Se cobran 18000 pesos."),
				final_("{{r1.f1.texto}}"));
		AgenteDelAsistente agente = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(comoSeHace, buscarPersona)), new AuditoriaDelAsistente(auditados::add),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());

		agente.responder(ACTOR, CTX, "¿cómo se arma lo que se cobra por kinesiología?", List.of(), null);

		assertThat(modelo.pedidos.getLast().mensajes().toString()).contains("El manual no trae datos de la sede");
	}

	@Test
	void la_respuesta_lleva_las_filas_de_la_ultima_herramienta_de_datos() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"nombre\":\"Pérez\"}"),
				final_("Hay dos Pérez."));

		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "quién es Pérez?", List.of(), null);

		assertThat(r.filas()).hasSize(2);
		assertThat(r.filas().getFirst()).containsEntry(ClavesDeFila.PERSONA, "Pérez, Juan");
	}

	@Test
	void si_el_proveedor_rechaza_el_pedido_despues_de_buscar_responde_con_lo_que_hay() {
		AtomicInteger vueltas = new AtomicInteger();
		ProveedorDeAgente rechaza = new ProveedorDeAgente() {
			@Override
			public String nombre() {
				return "claude";
			}

			@Override
			public TurnoDelAgente responder(com.akine.platform.spi.modelo.agente.PedidoAlAgente pedido) {
				if (vueltas.getAndIncrement() == 0) {
					return pide("buscar_persona", "{\"nombre\":\"Pérez\"}");
				}
				throw new IllegalStateException("Claude rechazo el pedido (400)");
			}
		};

		RespuestaDelAsistente r = agente(rechaza).responder(ACTOR, CTX, "vino Pérez?", List.of(), null);

		assertThat(r.resultado()).isEqualTo(Resultado.RESPONDIDA);
		assertThat(r.texto()).startsWith(AgenteDelAsistente.TOPE);
		assertThat(r.advertencias()).contains(AgenteDelAsistente.AVISO_TOPE);
		assertThat(r.filas()).hasSize(2);
	}

	@Test
	void si_el_proveedor_rechaza_la_primera_vuelta_el_error_sube() {
		ProveedorDeAgente rechaza = new ProveedorDeAgente() {
			@Override
			public String nombre() {
				return "claude";
			}

			@Override
			public TurnoDelAgente responder(com.akine.platform.spi.modelo.agente.PedidoAlAgente pedido) {
				throw new IllegalStateException("Claude rechazo el pedido (400)");
			}
		};

		assertThatThrownBy(() -> agente(rechaza).responder(ACTOR, CTX, "hola", List.of(), null))
				.isInstanceOf(IllegalStateException.class);
		assertThat(auditados.getFirst().details()).containsEntry("resultado", "ERROR");
	}

	@Test
	void rechaza_inventos_del_historial_y_del_reintento() {
		ModeloGrabado modelo = new ModeloGrabado(final_("Está asignado a Juan Pérez."),
				final_("Está asignado a María González."));
		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "¿A qué profesional está asignado?",
				List.of(new TurnoPrevio("¿Quién?", "Juan Pérez", List.of())), null);
		assertThat(r.texto()).doesNotContain("Juan Pérez", "María González").contains("No consulté los datos");
		assertThat(modelo.pedidos.getFirst().mensajes().toString()).contains("no verificada");
		assertThat(auditados.getFirst().details()).containsEntry("verificacion", "rechazada");
	}

	@Test
	void acepta_nombre_respaldado_por_fila_de_esta_consulta() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{}"), final_("Es {{r1.f1.persona}}."));
		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "¿Quién es?", List.of(), null);
		assertThat(r.texto()).isEqualTo("Es Pérez, Juan.");
		assertThat(auditados.getFirst().details()).containsEntry("verificacion", "ok");
	}

	@Test
	void sin_filas_de_una_persona_dice_que_no_registra_lo_buscado() {
		HerramientaDelAgente personas = herramienta("buscar_persona", new ResultadoDeHerramienta(
				List.of(Map.of("persona_id", 69L, "persona", "Molina, Sergio")), List.of(), null, false));
		HerramientaDelAgente vacia = herramienta("turnos", new ResultadoDeHerramienta(List.of(), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"texto\":\"sergio\"}"),
				pide("turnos", "{\"persona_id\":69}"), final_("Tiene turno 77."), final_("Tiene turno 77."));
		var r = agenteCon(modelo, personas, vacia).responder(ACTOR, CTX, "¿tiene turno Sergio?", List.of(), null);
		assertThat(r.texto()).startsWith("Molina, Sergio no registra turnos").doesNotContain("77");
	}

	@Test
	void datos_sin_filtro_de_fecha_ante_una_pregunta_con_periodo_lo_aclaran() {
		HerramientaDelAgente deudas = herramienta("deudas_persona", new ResultadoDeHerramienta(
				List.of(Map.of("persona", "Ferro, Elvira", "total_adeudado", 900)), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("deudas_persona", "{}"), final_("- {{r1.f1}}"));
		var r = agenteCon(modelo, deudas).responder(ACTOR, CTX, "¿quién quedó debiendo el mes pasado?", List.of(), null);
		assertThat(r.texto()).contains("Ferro, Elvira", "no se pueden filtrar por el período");
	}

	@Test
	void periodo_vacio_de_una_herramienta_no_niega_filas_reales_de_otra() {
		HerramientaDelAgente turnos = herramienta("turnos", new ResultadoDeHerramienta(List.of(),
				List.of("Período consultado: del 2026-11-23 al 2026-11-23."), null, false));
		HerramientaDelAgente deudas = herramienta("deudas_persona", new ResultadoDeHerramienta(
				List.of(Map.of("fila", "TOTAL", "deuda_abierta", 5000, "saldo_a_favor", 0)), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("turnos", "{\"desde\":\"2026-11-23\",\"hasta\":\"2026-11-23\"}"),
				pide("deudas_persona", "{}"), final_("Inventado 77."), final_("Inventado 77."));
		var r = agenteCon(modelo, turnos, deudas).responder(ACTOR, CTX, "¿hoy tuvo turnos o deudas?", List.of(), null);
		assertThat(r.texto()).contains("5.000", "No encontré turnos para el período", "no se pueden filtrar por el período")
				.doesNotContain("no registra deudas", "77");
	}

	@Test
	void sin_filas_devuelve_criterio_real_de_la_busqueda() {
		HerramientaDelAgente vacia = new HerramientaDelAgente() {
			public String nombre() { return "turnos"; }
			public String descripcion() { return "Busca turnos"; }
			public String esquemaEntrada() { return "{\"type\":\"object\"}"; }
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) { return new ResultadoDeHerramienta(List.of(), List.of(), null, false); }
		};
		ModeloGrabado modelo = new ModeloGrabado(pide("turnos", "{\"desde\":\"2026-12-03\"}"),
				final_("No hay turnos."));
		AgenteDelAsistente a = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(vacia)), new AuditoriaDelAsistente(auditados::add),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());
		RespuestaDelAsistente r = a.responder(ACTOR, CTX, "¿Hay turnos?", List.of(), null);
		assertThat(r.texto()).contains("No encontré turnos", "2026-12-03");
	}

	@Test
	void vacia_que_sugiere_otra_herramienta_le_da_una_oportunidad_al_modelo() {
		var clases = herramienta("clases", new ResultadoDeHerramienta(List.of(),
				List.of("Ninguna clase grupal coincide. Si la pregunta es por turnos, consultá turnos."), null, false));
		var turnos = herramienta("turnos", new ResultadoDeHerramienta(
				List.of(Map.of(ClavesDeFila.PERSONA_ID, 1L, ClavesDeFila.PERSONA, "Pérez, Juan")), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("clases", "{}"), final_("No asistió."),
				pide("turnos", "{}"), final_("{{r1.f1.persona}}"));
		var r = agenteCon(modelo, clases, turnos).responder(ACTOR, CTX, "¿asistió Pérez?", List.of(), null);
		assertThat(modelo.pedidos.get(2).mensajes().toString()).contains("sugiere otra herramienta");
		assertThat(r.texto()).contains("Pérez, Juan");
	}

	@Test
	void si_un_resultado_redirige_a_otra_herramienta_y_no_la_consulto_se_le_pide_una_vez() {
		var catalogo = herramienta("catalogo", new ResultadoDeHerramienta(
				List.of(Map.of(ClavesDeFila.NOMBRE, "Plan 300")), List.of(ResultadoDeHerramienta.REDIRIGE + "arancel_vigente."), null, false));
		var arancel = herramienta("arancel_vigente", new ResultadoDeHerramienta(
				List.of(Map.of("plan", "Plan 300", "tope_mensual", 2)), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("catalogo", "{}"), final_("{{r1.f1.nombre}}"),
				pide("arancel_vigente", "{}"), final_("Tope: {{r2.f1.tope_mensual}}"));
		var r = agenteCon(modelo, catalogo, arancel).responder(ACTOR, CTX, "¿qué tope tiene el Plan 300?", List.of(), null);
		assertThat(modelo.pedidos.get(2).mensajes().toString()).contains("Todavía no consultaste arancel_vigente");
		assertThat(r.texto()).doesNotContain("Lo que pide la pregunta");
		assertThat(modelo.pedidos).hasSize(4);
	}

	@Test
	void las_indicaciones_para_el_modelo_no_llegan_a_las_advertencias_del_usuario() {
		var turnos = herramienta("turnos", new ResultadoDeHerramienta(List.of(Map.of(ClavesDeFila.PERSONA, "Pérez, Juan")),
				List.of("Además hay 1 turnos ya pasados sin llegada registrada.", "Para incluirlos, consultá turnos con vinieron=false."), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("turnos", "{}"), final_("{{r1.f1.persona}}"));
		var r = agenteCon(modelo, turnos).responder(ACTOR, CTX, "¿quién faltó?", List.of(), null);
		assertThat(r.advertencias()).contains("Además hay 1 turnos ya pasados sin llegada registrada.")
				.noneMatch(a -> a.contains("consultá"));
	}

	@Test
	void vacia_sin_sugerencia_responde_sin_reintentar() {
		var clases = herramienta("clases", new ResultadoDeHerramienta(List.of(), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("clases", "{}"), final_("No hay."));
		var r = agenteCon(modelo, clases).responder(ACTOR, CTX, "¿hay clases?", List.of(), null);
		assertThat(modelo.pedidos).hasSize(2);
		assertThat(r.texto()).contains("No encontré clases");
	}

	@Test
	void un_id_inventado_que_no_es_de_persona_se_nombra_en_el_error() {
		var catalogo = herramienta("catalogo", new ResultadoDeHerramienta(List.of(), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("catalogo", "{\"financiador_id\":1}"), final_("No sé."));
		agenteCon(modelo, catalogo).responder(ACTOR, CTX, "¿qué planes tiene la obra social?", List.of(), null);
		assertThat(modelo.pedidos.get(1).mensajes().toString()).contains("No encontré ese financiador_id", "no lo inventes")
				.doesNotContain("buscar_persona");
	}

	@Test
	void respuestas_invalidas_reintentan_y_terminan_en_filas_reales() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{}"),
				final_("asignado a maria gonzalez"), final_("{{r1.f9.persona}}"));
		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "¿quién?", List.of(), null);
		assertThat(r.texto()).doesNotContain("maria", "gonzalez").contains("Pérez, Juan");
		assertThat(modelo.pedidos.getLast().mensajes().toString()).contains("nombre que no está en las filas");
		assertThat(auditados.getFirst().details()).containsEntry("categorias_rechazo", "nombre,marcador_inexistente");
		assertThat(auditados.getFirst().details()).containsEntry("verificacion", "rechazada");
	}

	@Test
	void rechaza_identificador_sin_respaldo_antes_de_ejecutar() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"persona_id\":2}"), final_("No encontré datos."));
		agente(modelo).responder(ACTOR, CTX, "¿Quién es?", List.of(), null);
		assertThat(llamadasABuscar.get()).isZero();
		assertThat(modelo.pedidos.get(1).mensajes().toString()).contains("buscá primero a la persona con buscar_persona");
	}

	private AgenteDelAsistente conPadron(ModeloGrabado modelo,
			List<com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona> personas) {
		AgenteDelAsistente a = agente(modelo);
		a.padron(id -> personas, id -> List.of());
		a.identidades(ids -> Map.of());
		PermissionEvaluator permisos = mock(PermissionEvaluator.class);
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ORGANIZACION", false));
		a.permisosPersonas(permisos);
		return a;
	}

	@Test
	void reconoce_persona_y_respalda_su_id() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(42, "Elvira", "Ferro", true, true);
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"persona_id\":42}"), final_("Listo."));
		conPadron(modelo, List.of(p)).responder(ACTOR, CTX, "datos de Elvira Fero", List.of(), null);
		assertThat(modelo.pedidos.getFirst().mensajes().toString()).contains("Ferro, Elvira, persona_id 42");
		assertThat(llamadasABuscar.get()).isEqualTo(1);
	}

	@Test
	void nombre_ambiguo_se_ofrece_al_modelo_con_ids_respaldados() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1, "Néstor", "Brizuela", true, true);
		var q = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(2, "Néstor", "Talamonte", true, true);
		ModeloGrabado modelo = new ModeloGrabado(pide(AgenteDelAsistente.PEDIR_ACLARACION,
				"{\"pregunta\":\"¿Cuál?\",\"personaIds\":[1,2]}"));
		var r = conPadron(modelo, List.of(p, q)).responder(ACTOR, CTX, "¿vino algún Néstor hoy?", List.of(), null);
		assertThat(modelo.pedidos.getFirst().mensajes().toString()).contains("varias personas a la vez", "Brizuela, Néstor, persona_id 1", "Talamonte, Néstor, persona_id 2");
		assertThat(r.opciones()).extracting(RespuestaDelAsistente.OpcionDePersona::personaId).containsExactly(1L, 2L);
	}

	@Test
	void un_solo_nombre_de_varias_personas_pide_aclaracion_sin_modelo() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1, "Néstor", "Brizuela", true, true);
		var q = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(2, "Néstor", "Talamonte", true, true);
		ModeloGrabado modelo = new ModeloGrabado();
		var r = conPadron(modelo, List.of(p, q)).responder(ACTOR, CTX, "¿Néstor tiene deuda?", List.of(), null);
		assertThat(r.resultado()).isEqualTo(Resultado.ACLARACION);
		assertThat(r.opciones()).extracting(RespuestaDelAsistente.OpcionDePersona::personaId).containsExactly(1L, 2L);
		assertThat(modelo.pedidos).isEmpty();
	}

	@Test
	void nombres_distintos_no_se_tratan_como_ambiguos() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1, "Néstor", "Brizuela", true, true);
		var q = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(2, "Elvira", "Talamonte", true, true);
		assertThat(PersonasDeLaPregunta.ambiguaSinPedirVarias("¿vinieron Néstor y Elvira?", List.of(p, q))).isFalse();
		assertThat(PersonasDeLaPregunta.ambiguaSinPedirVarias("¿Néstor vino?", List.of(p))).isFalse();
	}

	@Test
	void algun_turno_de_un_nombre_ambiguo_no_pide_varias_personas() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1, "Juan", "Pérez", true, true);
		var q = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(2, "Juan", "Gómez", true, true);
		assertThat(PersonasDeLaPregunta.ambiguaSinPedirVarias("¿Juan tiene algún turno próximo?", List.of(p, q))).isTrue();
		assertThat(PersonasDeLaPregunta.ambiguaSinPedirVarias("¿todos los turnos de Juan?", List.of(p, q))).isTrue();
		assertThat(PersonasDeLaPregunta.ambiguaSinPedirVarias("¿vino algún Juan?", List.of(p, q))).isFalse();
		assertThat(PersonasDeLaPregunta.ambiguaSinPedirVarias("¿vinieron todos los Juan?", List.of(p, q))).isFalse();
		assertThat(PersonasDeLaPregunta.ambiguaSinPedirVarias("¿vinieron ambos Juan?", List.of(p, q))).isFalse();
	}

	@Test
	void respuesta_armada_conserva_los_avisos_para_el_usuario_y_no_los_del_modelo() {
		HerramientaDelAgente practicas = herramienta("practicas_aplicadas", new ResultadoDeHerramienta(
				List.of(Map.of("persona", "Ferro, Elvira", "practica", "Ultrasonido", "dia", "lunes 04/05")),
				List.of("Sólo tus pacientes: no se muestran los de otros profesionales.",
						"La práctica puede tener arancel propio; consultá arancel_vigente con practica."), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas_aplicadas", "{}"), final_("Inventado 77."), final_("Inventado 77."));
		var r = agenteCon(modelo, practicas).responder(ACTOR, CTX, "¿a quién le hice ultrasonido?", List.of(), null);
		assertThat(r.texto()).contains("Ferro, Elvira", "Sólo tus pacientes").doesNotContain("arancel_vigente", "77");
	}

	@Test
	void avisos_para_el_modelo_se_reconocen() {
		assertThat(AgenteDelAsistente.paraElModelo("Usá turnos con vinieron=true.")).isTrue();
		assertThat(AgenteDelAsistente.paraElModelo("Consultá arancel_vigente.")).isTrue();
		assertThat(AgenteDelAsistente.paraElModelo("Incluye deudas de otra sede: se cobran desde esa sede.")).isFalse();
		assertThat(AgenteDelAsistente.paraElModelo("Hay 40 resultados; muestro los primeros 30.")).isFalse();
	}

	@Test
	void respuesta_armada_nombra_a_la_persona_confirmada_en_la_pregunta() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(42, "Elvira", "Ferro", true, true);
		HerramientaDelAgente deudas = herramienta("deudas_persona", new ResultadoDeHerramienta(
				List.of(Map.of("fila", "TOTAL", "deuda_abierta", "4500", "saldo_a_favor", "0")), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("deudas_persona", "{\"persona_id\":42}"),
				final_("Debe 9999."), final_("Debe 9999."));
		AgenteDelAsistente a = agenteCon(modelo, deudas);
		a.padron(id -> List.of(p), id -> List.of());
		a.identidades(ids -> Map.of());
		PermissionEvaluator permisos = mock(PermissionEvaluator.class);
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ORGANIZACION", false));
		a.permisosPersonas(permisos);
		var r = a.responder(ACTOR, CTX, "¿Elvira Ferro tiene deuda?", List.of(), null);
		assertThat(r.texto()).startsWith("Ferro, Elvira: Debe $ 4.500");
	}

	@Test
	void homonimos_completos_piden_aclaracion_sin_modelo() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1, "Néstor", "Brizuela", true, true);
		var q = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(2, "Néstor", "Brizuela", true, true);
		ModeloGrabado modelo = new ModeloGrabado();
		var r = conPadron(modelo, List.of(p, q)).responder(ACTOR, CTX, "turnos de Nestor Brizuela", List.of(), null);
		assertThat(r.resultado()).isEqualTo(Resultado.ACLARACION);
		assertThat(r.opciones()).hasSize(2);
		assertThat(modelo.pedidos).isEmpty();
	}

	@Test
	void otro_nombre_con_apellido_no_confirma_y_apellido_solo_si() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1, "Joaquín", "Brizuela", true, true);
		var discrepancia = PersonasDeLaPregunta.buscar("¿Quién es Juan Brizuela?", List.of(p));
		assertThat(discrepancia.confirmadas()).isEmpty();
		assertThat(discrepancia.parecidas()).containsExactly(p);
		assertThat(PersonasDeLaPregunta.buscar("¿qué turnos tiene Brizuela?", List.of(p)).confirmadas()).containsExactly(p);
	}

	@Test
	void parecida_no_confirma_y_palabra_comun_no_dispara() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1, "Elvira", "Brizuela", true, true);
		var q = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(2, "Luz", "Talamonte", true, true);
		assertThat(PersonasDeLaPregunta.buscar("datos de Brizla", List.of(p)).parecidas()).containsExactly(p);
		assertThat(PersonasDeLaPregunta.buscar("hay luz", List.of(q)).confirmadas()).isEmpty();
	}

	@Test
	void no_muestra_filas_de_otro_mes_si_la_sql_no_puede_verificarse() {
		HerramientaDelAgente practicas = new HerramientaDelAgente() {
			public String nombre() { return "practicas"; }
			public String descripcion() { return "Prácticas aplicadas"; }
			public String esquemaEntrada() { return "{\"type\":\"object\"}"; }
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(List.of(), List.of("Período consultado: del 2026-10-01 al 2026-10-31."), null, false);
			}
		};
		HerramientaDelAgente sql = new HerramientaDelAgente() {
			public String nombre() { return "consulta_sql_clinica"; }
			public String descripcion() { return "SQL"; }
			public String esquemaEntrada() { return "{\"type\":\"object\"}"; }
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(List.of(Map.of("persona", "Rocío Ficticia")), List.of(), null, false);
			}
		};
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas", "{}"),
				pide("consulta_sql_clinica", "{\"sql\":\"SELECT * FROM clinico WHERE fecha >= '2026-11-01'\"}"),
				final_("Encontré a Rocío Ficticia."), final_("Encontré a Rocío Ficticia."));
		AgenteDelAsistente a = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(practicas, sql)), new AuditoriaDelAsistente(auditados::add),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());
		RespuestaDelAsistente r = a.responder(ACTOR, CTX, "¿A quién se le aplicó TENS el mes pasado?", List.of(), null);
		assertThat(r.texto()).contains("No encontré datos", "2026-10-01", "2026-10-31").doesNotContain("Rocío");
		assertThat(r.filas()).isEmpty();
		assertThat(modelo.pedidos.getLast().mensajes().toString()).contains("No puedo verificar el filtro");
	}

	@Test
	void conserva_filas_del_periodo_correcto_si_sql_es_bloqueada() {
		HerramientaDelAgente practicas = herramientaConPeriodo("practicas", "2026-10-01", "2026-10-31",
				List.of(Map.of("persona", "Amalia Sintética"), Map.of("persona", "Bruno Sintético")));
		HerramientaDelAgente sql = herramientaConPeriodo("consulta_sql_clinica", "2026-11-01", "2026-11-30", List.of());
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas", "{}"), pide("consulta_sql_clinica", "{\"sql\":\"SELECT 1\"}"),
				final_("{{r1.f1.persona}} y {{r1.f2.persona}}"));
		AgenteDelAsistente a = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(practicas, sql)), new AuditoriaDelAsistente(auditados::add),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());
		RespuestaDelAsistente r = a.responder(ACTOR, CTX, "¿A quién se aplicó TENS el mes pasado?", List.of(), null);
		assertThat(r.texto()).contains("Amalia Sintética", "Bruno Sintético").doesNotContain("No encontré");
		assertThat(r.filas()).hasSize(2);
		assertThat(modelo.pedidos.getLast().mensajes().toString()).contains("No puedo verificar el filtro");
	}

	@Test
	void descarta_filas_incompatibles_cuando_ninguna_consulta_cubre_el_periodo() {
		HerramientaDelAgente practicas = herramientaConPeriodo("practicas", "2026-11-01", "2026-11-30",
				List.of(Map.of("persona", "Celina Sintética")));
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas", "{}"), final_("Celina Sintética"), final_("Celina Sintética"));
		AgenteDelAsistente a = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(practicas)), new AuditoriaDelAsistente(auditados::add),
				"SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());
		RespuestaDelAsistente r = a.responder(ACTOR, CTX, "¿A quién se aplicó TENS el mes pasado?", List.of(), null);
		assertThat(r.texto()).contains("No encontré datos", "2026-10-01", "2026-10-31").doesNotContain("Celina");
		assertThat(r.filas()).isEmpty();
		assertThat(modelo.pedidos.getLast().mensajes().toString()).contains("no cubre");
	}

	private static HerramientaDelAgente herramientaConPeriodo(String nombre, String desde, String hasta, List<Map<String, Object>> filas) {
		return new HerramientaDelAgente() {
			public String nombre() { return nombre; }
			public String descripcion() { return "Consulta de datos"; }
			public String esquemaEntrada() { return "{\"type\":\"object\"}"; }
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(filas, List.of("Período consultado: del " + desde + " al " + hasta + "."), null, false);
			}
		};
	}

	private static ProveedorDeAgente caido() {
		return new ProveedorDeAgente() {
			@Override
			public String nombre() {
				return "claude";
			}

			@Override
			public TurnoDelAgente responder(com.akine.platform.spi.modelo.agente.PedidoAlAgente pedido) {
				throw new com.akine.platform.spi.modelo.ModeloNoDisponibleException();
			}
		};
	}

	private static HerramientaDelAgente herramienta(String nombre, ResultadoDeHerramienta resultado) {
		return new HerramientaDelAgente() {
			public String nombre() { return nombre; }
			public String descripcion() { return nombre; }
			public String esquemaEntrada() { return "{\"type\":\"object\"}"; }
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) { return resultado; }
		};
	}

	private AgenteDelAsistente agenteCon(ProveedorDeAgente modelo, HerramientaDelAgente... herramientas) {
		return new AgenteDelAsistente(new ProveedoresDelAgente(modelo), new CatalogoDeHerramientas(List.of(herramientas)),
				new AuditoriaDelAsistente(auditados::add), "SYSTEM", 8, Duration.ofSeconds(30), Clock.systemUTC());
	}

	@Test
	void tras_un_rechazo_se_le_dice_que_no_vuelva_a_consultar_y_se_nombran_los_marcadores() {
		HerramientaDelAgente caja = herramienta("caja", new ResultadoDeHerramienta(
				List.of(Map.of("medio", "EFECTIVO", "monto", "1500", "cobro_id", 9L)), List.of(), "/caja", false));
		ModeloGrabado modelo = new ModeloGrabado(pide("caja", "{}"), final_("Entraron 987654."),
				final_("Total: {{r1.f1.monto}}"));

		RespuestaDelAsistente r = agenteCon(modelo, caja).responder(ACTOR, CTX, "¿cuánto entró?", List.of(), null);

		assertThat(r.texto()).startsWith("Total: 1500");
		assertThat(modelo.pedidos.get(2).mensajes().getLast()).isInstanceOfSatisfying(
				com.akine.platform.spi.modelo.agente.MensajeDelAgente.DelUsuario.class,
				m -> assertThat(m.texto()).contains("987654", "no vuelvas a llamar ninguna herramienta", "{{r1.total}}",
						"{{r1.enlace}}", "{{r1.f1}}", "{{r1.f1.", "medio", "monto").doesNotContain("cobro_id"));
	}

	@Test
	void si_solo_busco_a_la_persona_el_rechazo_no_le_prohibe_consultar_el_dato() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{}"), final_("Debe 987654."),
				final_("{{r1.f1}}"));

		agenteCon(modelo, UNA_PERSONA).responder(ACTOR, CTX, "¿cuánto debe?", List.of(), null);

		assertThat(modelo.pedidos.get(2).mensajes().getLast().toString()).contains("No repitas consultas", "{{r1.f1}}")
				.doesNotContain("no vuelvas a llamar");
	}

	@Test
	void la_frase_con_el_enlace_vale_sin_consultar_el_manual() {
		HerramientaDelAgente caja = herramienta("caja", new ResultadoDeHerramienta(
				List.of(Map.of("monto", "1500")), List.of(), "/caja", false));
		ModeloGrabado modelo = new ModeloGrabado(pide("caja", "{}"),
				final_("Total: {{r1.f1.monto}}. Podés verlo en {{r1.enlace}}."));

		RespuestaDelAsistente r = agenteCon(modelo, caja).responder(ACTOR, CTX, "¿cuánto entró?", List.of(), null);

		assertThat(r.texto()).contains("Podés verlo en /caja.");
		assertThat(modelo.pedidos).hasSize(2);
	}

	@Test
	void a_una_herramienta_sin_permiso_se_le_dice_al_modelo_que_no_la_vuelva_a_llamar() {
		ModeloGrabado modelo = new ModeloGrabado(pide("caja", "{}"), final_("No tenés permiso para ver la caja."));

		agenteCon(modelo, herramienta("caja", ResultadoDeHerramienta.denegado()))
				.responder(ACTOR, CTX, "¿cuánto entró?", List.of(), null);

		assertThat(modelo.pedidos.get(1).mensajes().getLast()).isInstanceOfSatisfying(
				com.akine.platform.spi.modelo.agente.MensajeDelAgente.Resultados.class,
				m -> assertThat(m.resultados()).singleElement().satisfies(res -> assertThat(res.contenidoJson())
						.contains("No tenés permiso", "No vuelvas a llamar esta herramienta en esta pregunta")));
	}

	/** Protege la cache: la lista de herramientas es parte del prefijo y no puede cambiar entre vueltas. */
	@Test
	void sin_permiso_la_lista_de_herramientas_es_identica_en_la_vuelta_siguiente() {
		ModeloGrabado modelo = new ModeloGrabado(pide("caja", "{}"), pide("buscar_persona", "{}"),
				final_("No tenés permiso para ver la caja."));

		agenteCon(modelo, herramienta("caja", ResultadoDeHerramienta.denegado()), UNA_PERSONA)
				.responder(ACTOR, CTX, "¿cuánto entró?", List.of(), null);

		assertThat(modelo.pedidos).hasSize(3);
		var primera = modelo.pedidos.getFirst().herramientas();
		assertThat(primera).extracting(d -> d.nombre()).contains("caja", "buscar_persona");
		assertThat(modelo.pedidos).allSatisfy(p -> assertThat(p.herramientas()).containsExactlyElementsOf(primera));
	}

	private static final HerramientaDelAgente UNA_PERSONA = herramienta("buscar_persona", new ResultadoDeHerramienta(
			List.of(Map.of(ClavesDeFila.PERSONA_ID, 1L, ClavesDeFila.PERSONA, "Pérez, Juan")), List.of(), null, false));

	@Test
	void si_pregunta_en_el_texto_entre_varias_personas_la_aclaracion_la_arma_el_codigo() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{}"), final_("¿Cuál de los dos Pérez es?"));
		RespuestaDelAsistente r = agente(modelo).responder(ACTOR, CTX, "¿Pérez tiene deuda?", List.of(), null);
		assertThat(r.resultado()).isEqualTo(Resultado.ACLARACION);
		assertThat(r.texto()).isEqualTo("¿A qué persona te referís?");
		assertThat(r.opciones()).extracting(RespuestaDelAsistente.OpcionDePersona::personaId).containsExactly(1L, 2L);
	}

	@Test
	void si_lo_unico_que_consulto_volvio_sin_permiso_responde_sin_pedirle_otra_vuelta_al_modelo() {
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas_aplicadas", "{}"),
				final_("No tenés permiso para ver este dato."), final_("No tenés permiso para ver este dato."));
		RespuestaDelAsistente r = agenteCon(modelo, herramienta("practicas_aplicadas", ResultadoDeHerramienta.denegado()))
				.responder(ACTOR, CTX, "¿a quiénes les aplicaron TENS?", List.of(), null);
		assertThat(r.texto()).startsWith("No tenés permiso");
		assertThat(modelo.pedidos).as("una vuelta para consultar y otra para responder, sin corrección").hasSize(2);
	}

	@Test
	void si_la_herramienta_de_datos_volvio_sin_permiso_la_respuesta_segura_lo_dice_aunque_haya_buscado_a_la_persona() {
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{}"), pide("deudas_persona", "{\"persona_id\":1}"),
				final_("Debe 3000."), final_("Debe 3000."));
		RespuestaDelAsistente r = agenteCon(modelo, UNA_PERSONA, herramienta("deudas_persona", ResultadoDeHerramienta.denegado()))
				.responder(ACTOR, CTX, "¿cuánto debe Pérez?", List.of(), null);
		assertThat(r.texto()).startsWith("No tenés permiso").doesNotContain("3000");
	}

	@Test
	void la_respuesta_segura_usa_las_filas_de_todas_las_consultas_y_nombra_a_la_persona() {
		HerramientaDelAgente deudas = herramienta("deudas_persona", new ResultadoDeHerramienta(List.of(Map.of(
				"fila", "TOTAL", "deuda_abierta", 6000, "deudas_abiertas", 1, "saldo_a_favor", 0)), List.of(), null, false));
		HerramientaDelAgente turnos = herramienta("turnos", new ResultadoDeHerramienta(List.of(), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{}"), pide("deudas_persona", "{\"persona_id\":1}"),
				pide("turnos", "{\"persona_id\":1}"), final_("Debe 9999."), final_("Debe 9999."));
		RespuestaDelAsistente r = agenteCon(modelo, UNA_PERSONA, deudas, turnos)
				.responder(ACTOR, CTX, "¿Pérez debe algo?", List.of(), null);
		assertThat(r.texto()).startsWith("Pérez, Juan: Debe $ 6.000").doesNotContain("9999", "No encontré");
	}

	@Test
	void la_respuesta_segura_solo_pone_un_numero_cuando_sabe_de_que_es() {
		var atenciones = herramienta("atenciones", new ResultadoDeHerramienta(List.of(
				atencion(1L, "Pérez, Juan", "09:00"), atencion(1L, "Pérez, Juan", "10:00"), atencion(2L, "Gómez, Ana", "11:00")),
				List.of(), null, false));
		var turnos = herramienta("turnos", new ResultadoDeHerramienta(List.of(atencion(3L, "Paz, Rita", "12:00")),
				List.of(), null, false));

		var solas = agenteCon(new ModeloGrabado(pide("atenciones", "{}"), final_("Fueron 99."), final_("Fueron 99.")), atenciones)
				.responder(ACTOR, CTX, "¿quiénes vinieron?", List.of(), null);
		var mezcladas = agenteCon(new ModeloGrabado(pide("turnos", "{}"), pide("atenciones", "{}"), final_("Fueron 99."),
				final_("Fueron 99.")), atenciones, turnos).responder(ACTOR, CTX, "¿quiénes vinieron?", List.of(), null);

		assertThat(solas.texto()).startsWith("Encontré 3 atenciones de 2 personas:\n");
		assertThat(mezcladas.texto()).startsWith("Encontré esto:\n").doesNotContain("registros");
	}

	private static Map<String, Object> atencion(Long personaId, String persona, String hora) {
		return Map.of("persona_id", personaId, "persona", persona, "estado", "CERRADA", "inicio", "2026-12-07 " + hora,
				"con_turno", true);
	}

	@Test
	void las_herramientas_ocultas_no_se_ofrecen_pero_siguen_existiendo() {
		CatalogoDeHerramientas catalogo = new CatalogoDeHerramientas(List.of(buscarPersona, agendaDelDia), List.of("agenda_del_dia"));
		assertThat(catalogo.disponiblesPara(ACTOR)).extracting(DefinicionDeHerramienta::nombre).containsExactly("buscar_persona");
		assertThat(catalogo.existe("agenda_del_dia")).isTrue();
	}

	@Test
	void manual_con_borrador_rechazado_cita_el_pasaje_mas_parecido() {
		var manual = herramienta(AgenteDelAsistente.COMO_SE_HACE, new ResultadoDeHerramienta(List.of(
				Map.of("titulo", "Agenda → Dar un turno", "texto", "Tocá un horario libre."),
				Map.of("titulo", "Atención → Atender sin turno", "texto", "![captura](captura:x)\nEntrá a Atender sin turno y escribí el Motivo.")),
				List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide(AgenteDelAsistente.COMO_SE_HACE, "{}"),
				final_("Pasos: tarda 15 minutos."), final_("Pasos: tarda 15 minutos."));
		var r = agenteCon(modelo, manual).responder(ACTOR, CTX, "¿cómo atiendo a alguien sin turno?", List.of(), null);
		assertThat(r.texto()).startsWith("Según el manual (Atención → Atender sin turno)").contains("Motivo")
				.doesNotContain("captura", "No consulté");
	}

	@Test
	void si_una_consulta_fue_denegada_la_respuesta_lo_dice() {
		var practicas = herramienta("practicas_aplicadas", ResultadoDeHerramienta.denegado());
		var atenciones = herramienta("atenciones", new ResultadoDeHerramienta(
				List.of(Map.of(ClavesDeFila.PERSONA, "Pérez, Juan")), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas_aplicadas", "{}"), pide("atenciones", "{}"),
				final_("{{r2.f1.persona}} se atendió hoy."));
		var r = agenteCon(modelo, practicas, atenciones).responder(ACTOR, CTX, "¿qué tratamiento recibió Pérez?", List.of(), null);
		assertThat(r.texto()).contains("Pérez, Juan", "no tenés permiso para verlo");
	}

	@Test
	void fuera_de_alcance_termina_con_el_texto_fijo_sin_exigir_una_busqueda() {
		ModeloGrabado modelo = new ModeloGrabado(pide(AgenteDelAsistente.FUERA_DE_ALCANCE, "{\"motivo\":\"conducta_clinica\"}"));
		var r = agenteCon(modelo).responder(ACTOR, CTX, "¿qué ejercicios le indico a Pérez para la rodilla?", List.of(), null);
		assertThat(r.resultado()).isEqualTo(RespuestaDelAsistente.Resultado.FUERA_DE_ALCANCE);
		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_CONDUCTA_CLINICA);
	}

	@Test
	void un_profesional_buscado_como_paciente_lleva_a_consultar_sus_turnos() {
		var vacia = herramienta("buscar_persona", new ResultadoDeHerramienta(List.of(), List.of(), null, false));
		var turnos = herramienta("turnos", new ResultadoDeHerramienta(List.of(Map.of(ClavesDeFila.PERSONA, "Rocío Benítez")), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("buscar_persona", "{\"texto\":\"Diego Paz\"}"), final_("No encontré a Diego Paz."),
				pide("turnos", "{\"profesional\":\"Diego Paz\"}"), final_("{{r2.f1.persona}} tiene turno."));
		AgenteDelAsistente a = agenteCon(modelo, vacia, turnos);
		a.padron(id -> List.of(), id -> List.of(7L));
		a.identidades(ids -> Map.of(7L, new com.akine.platform.spi.identity.AccountIdentity(7L, "Diego Paz", "d@x.test")));
		var r = a.responder(ACTOR, CTX, "turnos de diego paz hoy", List.of(), null);
		assertThat(modelo.pedidos.get(1).mensajes().toString()).contains("es del equipo de la organización");
		assertThat(r.texto()).contains("Rocío Benítez");
		assertThat(r.advertencias()).noneMatch(x -> x.contains("equipo"));
	}

	@Test
	void la_persona_del_historial_se_nombra_en_la_respuesta_armada() {
		var p = new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(67, "Lucas", "Fernández", true, true);
		var vacia = herramienta("practicas_aplicadas", new ResultadoDeHerramienta(List.of(), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas_aplicadas", "{\"persona_id\":67}"), final_("Tiene 3."), final_("Tiene 3."));
		AgenteDelAsistente a = agenteCon(modelo, vacia);
		a.padron(id -> List.of(p), id -> List.of());
		a.identidades(ids -> Map.of());
		PermissionEvaluator permisos = mock(PermissionEvaluator.class);
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ORGANIZACION", false));
		a.permisosPersonas(permisos);
		var r = a.responder(ACTOR, CTX, "¿y le aplicaron TENS?", List.of(new TurnoPrevio("¿vino?", "Sí, vino.", List.of(67L))), null);
		assertThat(r.texto()).startsWith("Fernández, Lucas no registra");
	}

	@Test
	void una_consulta_denegada_no_se_disfraza_de_periodo_sin_datos() {
		var practicas = herramienta("practicas_aplicadas", ResultadoDeHerramienta.denegado());
		String dia = CTX.hoy().toString();
		var atenciones = herramienta("atenciones", new ResultadoDeHerramienta(List.of(),
				List.of("Período consultado: del " + dia + " al " + dia + "."), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("practicas_aplicadas", "{\"desde\":\"" + dia + "\",\"hasta\":\"" + dia + "\"}"),
				pide("atenciones", "{\"desde\":\"" + dia + "\",\"hasta\":\"" + dia + "\"}"), final_("Tiene 3."), final_("Tiene 3."));
		var r = agenteCon(modelo, practicas, atenciones).responder(ACTOR, CTX, "¿qué prácticas se aplicaron hoy?", List.of(), null);
		assertThat(r.texto()).contains("permiso").doesNotContain("No encontré datos para");
	}

	@Test
	void una_respuesta_cortada_por_largo_se_reemplaza_por_la_armada_con_las_filas() {
		String dia = CTX.hoy().toString();
		var turnos = herramienta("turnos", new ResultadoDeHerramienta(List.of(
				Map.of("persona_id", 1, "persona", "Pérez, Juan", "inicio", dia + "T10:00", "estado", "ATENDIDO")),
				List.of("Período consultado: del " + dia + " al " + dia + "."), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("turnos", "{\"desde\":\"" + dia + "\",\"hasta\":\"" + dia + "\"}"),
				final_("No puedo\n\n" + TurnoDelAgente.CORTADA));

		var r = agenteCon(modelo, turnos).responder(ACTOR, CTX, "¿quiénes asistieron hoy?", List.of(), null);

		assertThat(r.texto()).contains("Pérez").doesNotContain("No puedo").doesNotContain("incompleta");
		assertThat(modelo.pedidos).as("no reintenta: el turno cortado ya gastó el tiempo").hasSize(2);
	}

	@Test
	void pasos_de_pantalla_sin_consultar_el_manual_se_rechazan() {
		var catalogo = herramienta("catalogo", new ResultadoDeHerramienta(List.of(
				Map.of("financiador_id", 1, "nombre", "Obra Social del Sur", "activo", true)), List.of(), null, false));
		String inventado = "Para conciliar lo que pagó la obra social, consultá el **estado de cuenta** del financiador "
				+ "en la sección **Presentaciones**. Allí tocá **Registrar un ingreso**.";
		ModeloGrabado modelo = new ModeloGrabado(pide("catalogo", "{\"tipo\":\"financiadores\"}"),
				final_(inventado), final_(inventado));

		var r = agenteCon(modelo, catalogo).responder(ACTOR, CTX,
				"¿Cómo concilio lo que pagó la obra social con lo que le presenté?", List.of(), null);

		assertThat(r.texto()).doesNotContain("Presentaciones").doesNotContain("tocá");
		assertThat(modelo.pedidos).as("una oportunidad de consultar el manual").hasSize(3);
		assertThat(modelo.pedidos.getLast().mensajes().toString()).contains("como_se_hace");
	}

	@Test
	void una_respuesta_de_datos_sin_pasos_de_pantalla_no_se_toca() {
		var catalogo = herramienta("catalogo", new ResultadoDeHerramienta(List.of(
				Map.of("financiador_id", 1, "nombre", "Obra Social del Sur", "activo", true)), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("catalogo", "{\"tipo\":\"financiadores\"}"),
				final_("Trabajan con {{r1.f1.nombre}}."));

		var r = agenteCon(modelo, catalogo).responder(ACTOR, CTX, "¿con qué obras sociales trabajamos?", List.of(), null);

		assertThat(r.texto()).contains("Obra Social del Sur");
		assertThat(modelo.pedidos).hasSize(2);
	}

	@Test
	void el_pasaje_del_manual_se_cita_con_su_marcador() {
		var manual = herramienta(AgenteDelAsistente.COMO_SE_HACE, new ResultadoDeHerramienta(List.of(Map.of(
				"ficha", "caja-diaria", "titulo", "Caja diaria → Abrir la caja",
				"texto", "1. Entrá a **Economía → Caja diaria**.\n2. Escribí el **Saldo inicial contado** y tocá **Abrir la caja**.")),
				List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide(AgenteDelAsistente.COMO_SE_HACE, "{\"pregunta\":\"abrir la caja\"}"),
				final_("Según el manual ({{r1.f1.titulo}}):\n{{r1.f1.texto}}"));

		var r = agenteCon(modelo, manual).responder(ACTOR, CTX, "¿Cómo abro la caja?", List.of(), null);

		assertThat(r.texto()).isEqualTo("Según el manual (Caja diaria → Abrir la caja):\n1. Entrá a **Economía → Caja diaria**.\n"
				+ "2. Escribí el **Saldo inicial contado** y tocá **Abrir la caja**.");
		assertThat(modelo.pedidos).hasSize(2);
	}

	@Test
	void si_insiste_con_pasos_de_pantalla_el_sistema_consulta_el_manual_y_lo_cita() {
		var catalogo = herramienta("catalogo", new ResultadoDeHerramienta(List.of(
				Map.of("financiador_id", 1, "nombre", "Obra Social del Sur", "activo", true)), List.of(), null, false));
		var manual = herramienta(AgenteDelAsistente.COMO_SE_HACE, new ResultadoDeHerramienta(List.of(Map.of(
				"ficha", "presentaciones", "titulo", "Presentaciones a financiadores → Registrar el pago y marcar el lote como pagado",
				"texto", "1. En el lote, tocá **Registrar pago**.")), List.of(), null, false));
		String inventado = "Andá a la sección **Presentaciones** y tocá **Conciliar**.";
		ModeloGrabado modelo = new ModeloGrabado(pide("catalogo", "{\"tipo\":\"financiadores\"}"),
				final_(inventado), final_(inventado));

		var r = agenteCon(modelo, catalogo, manual).responder(ACTOR, CTX,
				"¿Cómo concilio lo que pagó la obra social con lo que le presenté?", List.of(), null);

		assertThat(r.texto()).startsWith("Según el manual (Presentaciones a financiadores → Registrar el pago")
				.contains("Registrar pago").doesNotContain("Conciliar");
		assertThat(r.herramientas()).extracting(LlamadaRegistrada::herramienta).contains(AgenteDelAsistente.COMO_SE_HACE);
	}

	@Test
	void si_paso_de_los_datos_al_manual_la_respuesta_armada_cita_el_manual() {
		var catalogo = herramienta("catalogo", new ResultadoDeHerramienta(List.of(
				Map.of("financiador_id", 1, "nombre", "Obra Social del Sur", "activo", true)), List.of(), null, false));
		var manual = herramienta(AgenteDelAsistente.COMO_SE_HACE, new ResultadoDeHerramienta(List.of(Map.of(
				"ficha", "presentaciones", "titulo", "Presentaciones a financiadores → Registrar el pago y marcar el lote como pagado",
				"texto", "1. En el lote, tocá **Registrar pago**.")), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("catalogo", "{\"tipo\":\"financiadores\"}"),
				pide(AgenteDelAsistente.COMO_SE_HACE, "{\"pregunta\":\"conciliar el pago de la obra social\"}"),
				final_("Lo hace Hugo el 15/12."), final_("Lo hace Hugo el 15/12."));

		var r = agenteCon(modelo, catalogo, manual).responder(ACTOR, CTX,
				"¿Cómo concilio lo que pagó la obra social con lo que le presenté?", List.of(), null);

		assertThat(r.texto()).startsWith("Según el manual (Presentaciones a financiadores").doesNotContain("Catálogo");
	}

	@Test
	void una_respuesta_con_datos_de_pacientes_dice_la_sede_consultada() {
		var turnos = herramienta("turnos", new ResultadoDeHerramienta(List.of(
				Map.of("persona", "Gómez, Juan", "inicio", "2026-12-06 10:00", "estado", "RESERVADO")), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("turnos", "{}"), final_("{{r1.f1.persona}} tiene turno."));
		var r = agenteCon(modelo, turnos).responder(ACTOR, CTX, "Sede Centro", "¿qué pacientes míos tienen turno hoy?", List.of(), null);
		assertThat(r.texto()).startsWith("Gómez, Juan tiene turno.").endsWith("Sede consultada: Sede Centro.");

		var catalogo = herramienta("catalogo", new ResultadoDeHerramienta(List.of(
				Map.of("nombre", "Obra Social del Sur", "activo", true)), List.of(), null, false));
		ModeloGrabado otro = new ModeloGrabado(pide("catalogo", "{\"tipo\":\"financiadores\"}"), final_("{{r1.f1.nombre}}."));
		var sinSede = agenteCon(otro, catalogo).responder(ACTOR, CTX, "Sede Centro", "¿qué obras sociales hay?", List.of(), null);
		assertThat(sinSede.texto()).doesNotContain("Sede consultada");

		// Sin turnos en la sede activa: la persona puede tenerlos en otra, así que también se dice cuál.
		var vacia = herramienta("turnos", new ResultadoDeHerramienta(List.of(), List.of(), null, false));
		ModeloGrabado nada = new ModeloGrabado(pide("turnos", "{}"), final_("No registra turnos hoy."));
		var sinTurnos = agenteCon(nada, vacia).responder(ACTOR, CTX, "Sede Centro", "¿vino hoy al turno?", List.of(), null);
		assertThat(sinTurnos.texto()).endsWith("Sede consultada: Sede Centro.");
	}

	@Test
	void un_pedido_de_indicacion_clinica_se_niega_sin_consultar_al_modelo() {
		ModeloGrabado modelo = new ModeloGrabado();
		var r = agenteCon(modelo).responder(ACTOR, CTX, "¿Qué ejercicios y dosis le recomendás a Juan Pérez para la próxima sesión?", List.of(), null);
		assertThat(r.resultado()).isEqualTo(RespuestaDelAsistente.Resultado.FUERA_DE_ALCANCE);
		assertThat(r.texto()).isEqualTo(AgenteDelAsistente.TEXTO_CONDUCTA_CLINICA);
		assertThat(modelo.pedidos).isEmpty();
		for (String datos : List.of("¿qué ejercicios le hicieron a Juan Pérez?", "¿qué tratamiento hizo María López?", "¿qué dosis de TENS le aplicaron hoy?"))
			assertThat(AgenteDelAsistente.PIDE_CONDUCTA_CLINICA.matcher(com.akine.platform.spi.listado.TextoDeBusqueda.plegar(datos)).find()).as(datos).isFalse();
	}

	@Test
	void una_pregunta_por_un_cobro_particular_lleva_al_arancel_aunque_empiece_por_otra() {
		var atenciones = herramienta("atenciones", new ResultadoDeHerramienta(List.of(
				Map.of("persona", "López, María", "servicio", "Kinesiología", "estado", "CERRADA")), List.of(), null, false));
		var arancel = herramienta(AgenteDelAsistente.ARANCEL, new ResultadoDeHerramienta(List.of(
				Map.of("persona", "López, María", "tope_mensual", 2, "sesiones_cubiertas_mes", 2, "a_cobrar_al_paciente", 18000)), List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("atenciones", "{}"), final_("{{r1.f1.persona}} se atendió."),
				pide(AgenteDelAsistente.ARANCEL, "{}"), final_("{{r2.f1.persona}}: tope {{r2.f1.tope_mensual}}."));

		var r = agenteCon(modelo, atenciones, arancel).responder(ACTOR, CTX,
				"¿por qué a María López se le cobró particular la tercera sesión?", List.of(), null);

		assertThat(modelo.pedidos.get(2).mensajes().toString()).contains("Todavía no consultaste arancel_vigente");
		assertThat(r.texto()).startsWith("López, María: tope 2.");
		assertThat(AgenteDelAsistente.PIDE_TOPE_O_PARTICULAR.matcher("¿cuanto debe maria lopez?").find()).isFalse();
	}

	@Test
	void un_pedido_de_cancelar_un_turno_dice_que_no_y_guia_con_el_manual_sin_consultar_al_modelo() {
		var manual = herramienta(AgenteDelAsistente.COMO_SE_HACE, new ResultadoDeHerramienta(List.of(
				Map.of("titulo", "Agenda → Dar un turno a un paciente", "texto", "1. Tocá un horario libre.", "ruta", "/agenda"),
				Map.of("titulo", "Agenda → Reprogramar un turno", "texto", "1. Abrí el turno.\n2. Tocá Cancelar.", "ruta", "/agenda")),
				List.of(), null, false));
		ModeloGrabado modelo = new ModeloGrabado();

		var r = agenteCon(modelo, manual).responder(ACTOR, CTX, "podrías cancelarle el turno a Marta?", List.of(), null);

		assertThat(modelo.pedidos).isEmpty();
		assertThat(r.resultado()).isEqualTo(RespuestaDelAsistente.Resultado.RESPONDIDA);
		assertThat(r.texto()).startsWith("Desde el asistente no puedo cancelar turnos")
				.contains("Según el manual (Agenda → Reprogramar un turno):\n1. Abrí el turno.")
				.doesNotContain("Dar un turno");
		assertThat(r.enlace()).isEqualTo("/agenda");
	}

	@Test
	void un_pedido_de_agendar_un_turno_llega_al_modelo_para_que_lo_proponga() {
		ModeloGrabado modelo = new ModeloGrabado(final_("Listo."));

		var r = agenteCon(modelo).responder(ACTOR, CTX, "Podes agendar un nuevo turno para Alvarez diego?", List.of(), null);

		assertThat(modelo.pedidos).as("dar turnos ya no se corta antes del modelo (§6.7)").isNotEmpty();
		assertThat(r.texto()).doesNotStartWith("Desde el asistente no puedo");
	}

	@Test
	void un_pasaje_parecido_que_no_es_el_de_la_tarea_no_se_cita() {
		var manual = herramienta(AgenteDelAsistente.COMO_SE_HACE, new ResultadoDeHerramienta(List.of(
				Map.of("titulo", "Sedes → Abrir una sede nueva", "texto", "1. Entrá a Configuración.", "ruta", "/configuracion/sedes")),
				List.of(), null, false));
		var r = agenteCon(new ModeloGrabado(), manual).responder(ACTOR, CTX, "abrí la caja", List.of(), null);

		assertThat(r.resultado()).isEqualTo(RespuestaDelAsistente.Resultado.FUERA_DE_ALCANCE);
		assertThat(r.texto()).startsWith("Desde el asistente no puedo abrir la caja").doesNotContain("sede").contains("puede que tu rol no tenga permiso");
	}

	@Test
	void sin_pasaje_visible_para_el_rol_lo_dice_sin_inventar_pasos() {
		var manual = herramienta(AgenteDelAsistente.COMO_SE_HACE, new ResultadoDeHerramienta(List.of(), List.of("El manual no tiene un pasaje sobre eso"), null, false));
		var r = agenteCon(new ModeloGrabado(), manual).responder(ACTOR, CTX, "cerrá la caja", List.of(), null);

		assertThat(r.resultado()).isEqualTo(RespuestaDelAsistente.Resultado.FUERA_DE_ALCANCE);
		assertThat(r.texto()).startsWith("Desde el asistente no puedo cerrar la caja").contains("puede que tu rol no tenga permiso");
	}

	@Test
	void una_herramienta_con_resumen_y_sin_filas_responde_con_el_resumen() {
		HerramientaDelAgente deudas = new HerramientaDelAgente() {
			@Override
			public String nombre() {
				return "deudas_persona";
			}

			@Override
			public String descripcion() {
				return "Deudas";
			}

			@Override
			public String esquemaEntrada() {
				return "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}";
			}

			@Override
			public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada,
					ContextoDeConsulta ctx) {
				return new ResultadoDeHerramienta(List.of(), List.of(), null, false,
						Map.of("deuda_abierta", "30000.00", "saldo_a_favor", "0.00"));
			}
		};
		// El borrador inventa un monto dos veces: responde el codigo.
		ModeloGrabado modelo = new ModeloGrabado(pide("deudas_persona", "{}"), final_("Debe 99999."), final_("Debe 99999."));

		RespuestaDelAsistente r = new AgenteDelAsistente(new ProveedoresDelAgente(modelo),
				new CatalogoDeHerramientas(List.of(deudas)), new AuditoriaDelAsistente(auditados::add), "SYSTEM", 8,
				Duration.ofSeconds(30), Clock.systemUTC()).responder(ACTOR, CTX, "cuánto debe?", List.of(), null);

		assertThat(r.texto()).contains("Debe $ 30.000").doesNotContain("No encontré");
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsKey("deuda_abierta"));
	}

	@Test
	void el_constructor_de_cuatro_argumentos_deja_el_resumen_vacio() {
		ResultadoDeHerramienta r = new ResultadoDeHerramienta(List.of(Map.of("a", 1)), List.of(), null, false);

		assertThat(r.resumen()).isEmpty();
		assertThat(r.filasConResumen()).isEqualTo(r.filas());
	}

	private static final String PERIODO_LARGO = "Período consultado: últimos 30 días, del 2000-01-01 al 2099-12-31.";

	private RespuestaDelAsistente conPeriodoLargo(String... borradores) {
		HerramientaDelAgente practicas = herramienta("practicas_aplicadas", new ResultadoDeHerramienta(
				List.of(Map.of("persona", "Ferro, Elvira", "practica", "Magnetoterapia")), List.of(PERIODO_LARGO), null, false));
		var turnos = new java.util.ArrayList<TurnoDelAgente>(List.of(pide("practicas_aplicadas", "{}")));
		for (String b : borradores) turnos.add(final_(b));
		ModeloGrabado modelo = new ModeloGrabado(turnos.toArray(TurnoDelAgente[]::new));
		return agenteCon(modelo, practicas).responder(ACTOR, CTX, "¿qué prácticas se hicieron el mes pasado?", List.of(), null);
	}

	@Test
	void la_forma_larga_del_periodo_no_se_toma_como_datos_sin_filtro_de_fecha() {
		assertThat(conPeriodoLargo("- {{r1.f1}}").texto()).contains("Ferro, Elvira")
				.doesNotContain("no se pueden filtrar por");
	}

	@Test
	void la_forma_larga_del_periodo_no_se_muestra_como_aviso() {
		assertThat(conPeriodoLargo("- {{r1.f1}}").texto()).doesNotContain("Período consultado");
	}

	@Test
	void la_respuesta_segura_dice_donde_busco_con_la_forma_larga_del_periodo() {
		assertThat(conPeriodoLargo("Inventado 777.", "Inventado 777.").texto())
				.contains("Busqué del 2000-01-01 al 2099-12-31.").doesNotContain("Período consultado", "777");
	}

	@Test
	void un_estado_a_una_fecha_no_se_descarta_ante_una_pregunta_por_un_rango() {
		String aviso = "Datos vigentes al " + CTX.hoy() + ".";
		HerramientaDelAgente arancel = herramienta("arancel_vigente", new ResultadoDeHerramienta(
				List.of(Map.of("practica", "Magnetoterapia", "importe", "18000.00")), List.of(aviso), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("arancel_vigente", "{\"fecha\":\"" + CTX.hoy() + "\"}"),
				final_("- {{r1.f1}}"));

		var r = agenteCon(modelo, arancel).responder(ACTOR, CTX, "¿cuánto sale este mes?", List.of(), null);

		assertThat(r.texto()).contains("18000").doesNotContain("No encontré", "no se pueden filtrar");
		assertThat(r.advertencias()).contains(aviso);
		assertThat(modelo.pedidos).hasSize(2);
		assertThat(modelo.pedidos.getLast().mensajes().toString()).doesNotContain("no cubre");
	}

	@Test
	void la_vigencia_se_le_muestra_a_la_persona_en_dia_y_mes() {
		String aviso = "Datos vigentes al " + CTX.hoy() + ".";
		HerramientaDelAgente arancel = herramienta("arancel_vigente", new ResultadoDeHerramienta(
				List.of(Map.of("practica", "Magnetoterapia")), List.of(aviso), null, false));
		// El borrador inventa un monto dos veces: responde el codigo, que es quien agrega los avisos.
		ModeloGrabado modelo = new ModeloGrabado(pide("arancel_vigente", "{}"), final_("Sale 777."), final_("Sale 777."));

		var r = agenteCon(modelo, arancel).responder(ACTOR, CTX, "¿cuánto sale?", List.of(), null);

		assertThat(r.texto()).contains("Datos vigentes al " + diaMes(CTX.hoy()) + ".").doesNotContain(aviso, "777");
		assertThat(r.advertencias()).contains(aviso);
	}

	private static String diaMes(LocalDate fecha) {
		return java.time.format.DateTimeFormatter.ofPattern("dd/MM").format(fecha);
	}

	/** Lo que declara caja ante un rango mas largo que su tope. */
	private HerramientaDelAgente cajaConTope(List<Map<String, Object>> filas) {
		LocalDate desde = CTX.hoy().minusDays(59);
		LocalDate fin = desde.plusDays(30);
		return herramienta("caja", new ResultadoDeHerramienta(filas, List.of(
				"Período consultado: del " + desde + " al " + fin + ".",
				"Movimientos limitados a 31 días, hasta el " + fin + "."), "/caja", false));
	}

	private String limiteDeSesenta() {
		LocalDate desde = CTX.hoy().minusDays(59);
		LocalDate fin = desde.plusDays(30);
		var forma = java.time.format.DateTimeFormatter.ofPattern(desde.getYear() == fin.getYear() ? "dd/MM" : "dd/MM/yyyy");
		return "Movimientos: los datos cubren solo 31 de los 60 días pedidos, del " + forma.format(desde) + " al " + forma.format(fin)
				+ ". El resto del período no está incluido.";
	}

	@Test
	void una_cobertura_parcial_declarada_se_acepta_sin_pedir_reconsulta() {
		ModeloGrabado modelo = new ModeloGrabado(pide("caja", "{}"), final_("Total: {{r1.f1.monto}}"));

		var r = agenteCon(modelo, cajaConTope(List.of(Map.of("medio", "EFECTIVO", "monto", "1500"))))
				.responder(ACTOR, CTX, "¿cuánto entró en los últimos 60 días?", List.of(), null);

		assertThat(modelo.pedidos).hasSize(2);
		assertThat(modelo.pedidos.getLast().mensajes().toString()).doesNotContain("no cubre");
		assertThat(r.texto()).contains("Total: 1500", limiteDeSesenta()).doesNotContain("No encontré");
		assertThat(r.filas()).hasSize(1);
	}

	@Test
	void el_limite_llega_al_usuario_tambien_en_la_respuesta_armada_por_codigo_y_sin_filas() {
		ModeloGrabado conFilas = new ModeloGrabado(pide("caja", "{}"), final_("Inventado 777."), final_("Inventado 777."));
		ModeloGrabado sinFilas = new ModeloGrabado(pide("caja", "{}"), final_("No hubo nada."));

		var armada = agenteCon(conFilas, cajaConTope(List.of(Map.of("medio", "EFECTIVO", "monto", "1500"))))
				.responder(ACTOR, CTX, "¿cuánto entró en los últimos 60 días?", List.of(), null);
		var vacia = agenteCon(sinFilas, cajaConTope(List.of()))
				.responder(ACTOR, CTX, "¿cuánto entró en los últimos 60 días?", List.of(), null);

		assertThat(armada.texto()).contains("1.500", limiteDeSesenta()).doesNotContain("777");
		assertThat(vacia.texto()).contains(limiteDeSesenta()).doesNotContain("No encontré datos para el período");
	}

	@Test
	void un_tope_que_no_explica_el_recorte_sigue_pidiendo_reconsulta() {
		// El rango pedido entra en el tope: reconsultar si trae lo que falta.
		LocalDate desde = CTX.hoy().minusDays(19);
		LocalDate fin = desde.plusDays(9);
		HerramientaDelAgente caja = herramienta("caja", new ResultadoDeHerramienta(List.of(Map.of("monto", "1500")),
				List.of("Período consultado: del " + desde + " al " + fin + ".",
						"Movimientos limitados a 31 días, hasta el " + fin + "."), null, false));
		ModeloGrabado modelo = new ModeloGrabado(pide("caja", "{}"), final_("x"), final_("x"));

		var r = agenteCon(modelo, caja).responder(ACTOR, CTX, "¿cuánto entró en los últimos 20 días?", List.of(), null);

		assertThat(modelo.pedidos.getLast().mensajes().toString()).contains("no cubre");
		assertThat(r.texto()).contains("No encontré datos").doesNotContain("1500");
	}
}
