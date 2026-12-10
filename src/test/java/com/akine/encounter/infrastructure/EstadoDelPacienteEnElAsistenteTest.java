package com.akine.encounter.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.clinical.spi.HistoriaClinicaDirectory;
import com.akine.encounter.application.EvolucionDelCasoService;
import com.akine.encounter.application.EvolucionDelCasoView;
import com.akine.encounter.application.EvolucionDelPacienteService;
import com.akine.encounter.application.EvolucionDelPacienteService.CasoResumido;
import com.akine.encounter.application.EvolucionDelPacienteService.ResumenDeLaPersona;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Caso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.ResumenDeCaso;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ItemParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.SesionLeida;
import com.akine.encounter.domain.evolucion.UmbralesDeEvolucion;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.organization.spi.DenialKind;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EstadoDelPacienteEnElAsistenteTest {

	private static final long ORG = 7L;
	private static final long SEDE = 3L;
	private static final long PERSONA = 20L;
	private static final long HISTORIA = 70L;
	private static final long MI_MEMBERSHIP = 500L;
	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Cordoba");
	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, ORG, SEDE, "PROFESIONAL");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 12, 10), ZONA, null);
	private static final LocalDate DIA = LocalDate.of(2026, 11, 2);

	private final EvolucionDelPacienteService paciente = mock(EvolucionDelPacienteService.class);
	private final EvolucionDelCasoService caso = mock(EvolucionDelCasoService.class);
	private final HistoriaClinicaDirectory historias = mock(HistoriaClinicaDirectory.class);
	private final ConsultorioMembershipDirectory memberships = mock(ConsultorioMembershipDirectory.class);
	private final PermissionEvaluator evaluador = mock(PermissionEvaluator.class);

	private EstadoDelPacienteEnElAsistente herramienta(boolean pestana) {
		return new EstadoDelPacienteEnElAsistente(paciente, caso, historias, memberships, evaluador,
				new ConfiguracionDeEvolucion(false, UmbralesDeEvolucion.porDefecto(), pestana));
	}

	private void conPermiso(boolean concedido) {
		when(evaluador.evaluate(any())).thenReturn(concedido ? PermissionDecision.concedida("CONSULTORIO", false)
				: PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
	}

	private static ResumenDeCaso resumen(long casoId, String estado, Integer dolorInicial, Integer dolorFinal) {
		Instant abierto = Instant.parse("2026-11-01T12:00:00Z");
		return new ResumenDeCaso(new Caso(casoId, (int) casoId, estado, "dx libre", abierto,
				"CERRADO".equals(estado) ? Instant.parse("2026-11-30T12:00:00Z") : null,
				"CERRADO".equals(estado) ? "motivo libre" : null),
				"Rodilla derecha", "DERECHA", 6, dolorInicial, dolorFinal, null, List.of(), null);
	}

	private static SesionLeida sesion(long id, LocalDate fecha, Long profesional) {
		return new SesionLeida(id, (int) id, fecha, true, 5, "Rodilla derecha", "MEJOR", "BUENA", List.of(),
				profesional, null, false);
	}

	private static EvolucionDelCasoView vista(long casoId) {
		AnalisisDeEvolucion analisis = new AnalisisDeEvolucion(4, 4, DIA, DIA.plusDays(20),
				new AnalisisDeEvolucion.Indicadores(null, null, null,
						List.of(new AnalisisDeEvolucion.SerieDeMedicion(50L, "ROM", "ROM de rodilla", "°", "DERECHA",
								"SUBE", false, new AnalisisDeEvolucion.Serie(List.of(), new BigDecimal("90"),
										new BigDecimal("120"), new BigDecimal("30")))),
						new AnalisisDeEvolucion.Adherencia(8, 2, 2, 0, 0, 25),
						new AnalisisDeEvolucion.Frecuencia(4, new BigDecimal("1.5"), 2), List.of()),
				List.of());
		LecturaDelCaso lectura = new LecturaDelCaso("Rodilla derecha",
				List.of(sesion(1, DIA, MI_MEMBERSHIP), sesion(2, DIA.plusDays(7), 600L),
						sesion(3, DIA.plusDays(14), MI_MEMBERSHIP), sesion(4, DIA.plusDays(20), 600L)),
				new LecturaDelCaso.CambioDelDolor(LecturaDelCaso.Estado.SIN_CAMBIO, 4, new BigDecimal("6.0"),
						new BigDecimal("5.5"), 6, 5, new BigDecimal("4.0"), "Sin cambio importante"),
				List.of(), List.of(),
				List.of(new LecturaDelCaso.LecturaDeMedida(50L, "DERECHA", "ROM de rodilla", BigDecimal.ZERO,
						new BigDecimal("150"), DIA, DIA.plusDays(14), 1, LecturaDelCaso.Estado.MEJORA, "Mejora",
						"MOVILIDAD", null, new LecturaDelCaso.MetaDeMedida(new BigDecimal("130"),
								LocalDate.of(2026, 12, 20)))),
				List.of(new ItemParaHoy("SESION_DEL_PLAN", "Sesión 4 de 10 del plan", false, 4, 10, null, false),
						new ItemParaHoy("AUTORIZACIONES", "Autorización: quedan 2 autorizadas", true, 2, null, null,
								false),
						new ItemParaHoy("REEVALUAR", "Reevaluar hoy", true),
						new ItemParaHoy("TURNO_HOY", "Turno hoy 18:00 con vos", false, null, null,
								LocalTime.of(18, 0), true)),
				null, "RODILLA", "DERECHA",
				List.of(new LecturaDelCaso.ActividadLeida(9L, "Subir escaleras", 1,
						new AnalisisDeEvolucion.Serie(List.of(), new BigDecimal("3"), new BigDecimal("7"),
								new BigDecimal("4")),
						new LecturaDelCaso.LecturaDeMedida(9L, "NO_APLICA", "Subir escaleras", BigDecimal.ZERO,
								BigDecimal.TEN, DIA, DIA.plusDays(20), 0, LecturaDelCaso.Estado.MEJORA,
								"Mejora (3 → 7/10)", "FUNCION", null, null))));
		return new EvolucionDelCasoView(casoId, (int) casoId, "ACTIVO", "dx libre", "objetivo libre", analisis,
				List.of(), null, List.of(), false, lectura);
	}

	private void conCasos(ResumenDeCaso... casos) {
		when(historias.idsDePersona(ORG, PERSONA)).thenReturn(List.of(HISTORIA));
		when(paciente.resumen(any(), eq(SEDE), eq(HISTORIA), anyString())).thenReturn(new ResumenDeLaPersona(
				HISTORIA, java.util.Arrays.stream(casos).map(r -> new CasoResumido(r, null)).toList(), ZONA));
		when(memberships.findTodasDeLaCuenta(ORG, 11L)).thenReturn(List.of(
				new ConsultorioMembershipSnapshot(MI_MEMBERSHIP, 11L, ORG, SEDE, "PROFESIONAL", "ACTIVA",
						Instant.EPOCH, null, true, true),
				new ConsultorioMembershipSnapshot(900L, 11L, ORG, 99L, "PROFESIONAL", "ACTIVA",
						Instant.EPOCH, null, true, true)));
	}

	@Test
	void describe_la_herramienta_diferida() {
		EstadoDelPacienteEnElAsistente h = herramienta(true);
		assertThat(h.nombre()).isEqualTo("estado_del_paciente");
		assertThat(h.diferida()).isTrue();
		assertThat(h.esquemaEntrada()).contains("persona_id", "caso_id", "\"additionalProperties\":false");
		assertThat(h.descripcion()).contains("no aconseja");
	}

	@Test
	void disponible_solo_con_hc_read_y_la_pestana_prendida() {
		conPermiso(true);
		assertThat(herramienta(true).disponiblePara(ACTOR)).isTrue();
		assertThat(herramienta(false).disponiblePara(ACTOR)).isFalse();
		assertThat(herramienta(true).disponiblePara(new ActorDelAsistente(11L, false, ORG, null, "PROFESIONAL")))
				.isFalse();
		conPermiso(false);
		assertThat(herramienta(true).disponiblePara(ACTOR)).isFalse();
	}

	@Test
	void sin_permiso_no_consulta_nada() {
		conPermiso(false);

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX);

		assertThat(r.sinPermiso()).isTrue();
		assertThat(r.filas()).isEmpty();
		verifyNoInteractions(paciente, caso, historias);
	}

	@Test
	void sin_persona_falla_la_entrada() {
		conPermiso(true);
		assertThatThrownBy(() -> herramienta(true).ejecutar(ACTOR, Map.of(), CTX))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void la_puerta_clinica_rechaza_y_devuelve_sin_permiso() {
		conPermiso(true);
		when(historias.idsDePersona(ORG, PERSONA)).thenReturn(List.of(HISTORIA));
		when(paciente.resumen(any(), eq(SEDE), eq(HISTORIA), anyString()))
				.thenThrow(new AccessDeniedException("justificacion"));

		assertThat(herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX).sinPermiso()).isTrue();
	}

	@Test
	void persona_sin_historia_no_se_encuentra() {
		conPermiso(true);
		when(historias.idsDePersona(ORG, PERSONA)).thenReturn(List.of());

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).containsExactly("No encontré esa persona");
	}

	@Test
	void persona_sin_casos_en_la_sede() {
		conPermiso(true);
		conCasos();

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).containsExactly("La persona no tiene casos en la sede activa");
		assertThat(r.enlace()).isEqualTo("/historia-clinica/personas/20/evolucion");
		verify(caso, never()).analizar(any(), any(Long.class), any(Long.class), any());
	}

	@Test
	void caso_abierto_con_cifras_conmigo_y_sin_texto_clinico() {
		conPermiso(true);
		conCasos(resumen(41L, "ACTIVO", 6, 5), resumen(30L, "CERRADO", 8, 2));
		when(caso.analizar(any(), eq(SEDE), eq(41L), anyString())).thenReturn(vista(41L));

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX);

		assertThat(r.enlace()).isEqualTo("/historia-clinica/personas/20/evolucion");
		assertThat(r.filas()).extracting(f -> f.get("tipo"))
				.containsExactly("CASO_ABIERTO", "MEDIDA", "MEDIDA", "CASO_ANTERIOR");
		Map<String, Object> abierto = r.filas().getFirst();
		assertThat(abierto)
				.containsEntry("caso_id", 41L).containsEntry("problema", "Rodilla derecha")
				.containsEntry("lado", "DERECHA").containsEntry("abierto_el", "2026-11-01")
				.containsEntry("dolor_inicio", 6).containsEntry("dolor_hoy", 5)
				.containsEntry("dolor_cambio", "SIN_CAMBIO")
				.containsEntry("citas", 8).containsEntry("inasistencias", 2)
				.containsEntry("sesiones_por_semana", new BigDecimal("1.5"))
				.containsEntry("sesiones_por_semana_del_plan", 2)
				.containsEntry("plan_activo", true).containsEntry("sesion_del_plan", 4)
				.containsEntry("sesiones_del_plan", 10)
				.containsEntry("autorizaciones_restantes", 2)
				.containsEntry("reevaluacion_pendiente", true)
				.containsEntry("turno_hoy", true).containsEntry("turno_hoy_hora", "18:00")
				.containsEntry("turno_hoy_con_vos", true)
				.containsEntry("sesiones_conmigo", 2).containsEntry("sesiones_del_caso", 4)
				.containsEntry("ultima_conmigo", "2026-11-16");
		assertThat(abierto).containsEntry("zona", "RODILLA");
		// Meta: llegar a 130 desde 120, que sube: faltan 10; vence el 20/12, a 10 dias de hoy.
		assertThat(r.filas().get(1)).containsEntry("actividad", false).containsEntry("grupo", "MOVILIDAD")
				.containsEntry("meta_valor", new BigDecimal("130")).containsEntry("meta_fecha", "2026-12-20")
				.containsEntry("meta_faltan", new BigDecimal("10")).containsEntry("meta_dias_restantes", 10);
		assertThat(r.filas().get(2)).containsEntry("actividad", true).containsEntry("medida", "Subir escaleras")
				.containsEntry("unidad", "/10").containsEntry("valor_inicial", new BigDecimal("3"))
				.containsEntry("valor_final", new BigDecimal("7")).containsEntry("lectura", "MEJORA")
				.doesNotContainKey("meta_valor");
		assertThat(r.filas().get(1)).containsEntry("medida", "ROM de rodilla").containsEntry("lectura", "MEJORA")
				.containsEntry("valor_inicial", new BigDecimal("90")).containsEntry("valor_final", new BigDecimal("120"))
				.containsEntry("sesiones_desde_ultima_toma", 1);
		assertThat(r.filas().get(3)).containsEntry("estado_caso", "CERRADO").containsEntry("anio", 2026)
				.containsEntry("cerrado_el", "2026-11-30").containsEntry("dolor_inicio", 8)
				.containsEntry("dolor_final", 2);
		// Sin texto clinico libre: ni diagnostico, ni objetivo, ni motivo de cierre, ni textos de la lectura.
		assertThat(r.filas()).allSatisfy(f -> assertThat(f.values()).doesNotContain(
				"dx libre", "objetivo libre", "motivo libre", "Reevaluar hoy", "Sin cambio importante",
				"Mejora (3 → 7/10)"));
		// Un caso cerrado no se analiza: alcanza con el resumen.
		verify(caso, never()).analizar(any(), eq(SEDE), eq(30L), anyString());
	}

	@Test
	void sin_sesiones_conmigo_lo_dice_en_cero() {
		conPermiso(true);
		conCasos(resumen(41L, "ACTIVO", 6, 5));
		when(memberships.findTodasDeLaCuenta(ORG, 11L)).thenReturn(List.of());
		when(caso.analizar(any(), eq(SEDE), eq(41L), anyString())).thenReturn(vista(41L));

		Map<String, Object> abierto = herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX)
				.filas().getFirst();

		assertThat(abierto).containsEntry("sesiones_conmigo", 0).containsEntry("sesiones_del_caso", 4)
				.containsEntry("ultima_conmigo", null);
	}

	@Test
	void con_caso_pedido_mira_solo_ese() {
		conPermiso(true);
		conCasos(resumen(41L, "ACTIVO", 6, 5), resumen(42L, "ACTIVO", 7, 7));
		when(caso.analizar(any(), eq(SEDE), eq(42L), anyString())).thenReturn(vista(42L));

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR,
				Map.of("persona_id", PERSONA, "caso_id", 42), CTX);

		assertThat(r.filas()).first().satisfies(f -> assertThat(f).containsEntry("caso_id", 42L));
		verify(caso, never()).analizar(any(), eq(SEDE), eq(41L), anyString());
	}

	@Test
	void caso_pedido_de_otra_persona_o_sede_no_aparece() {
		conPermiso(true);
		conCasos(resumen(41L, "ACTIVO", 6, 5));

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR,
				Map.of("persona_id", PERSONA, "caso_id", 99), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).containsExactly("Ese caso no es de esta persona en la sede activa");
	}

	@Test
	void analiza_hasta_cinco_casos_abiertos_y_avisa() {
		conPermiso(true);
		conCasos(resumen(41L, "ACTIVO", 6, 5), resumen(42L, "ACTIVO", 6, 5), resumen(43L, "ACTIVO", 6, 5),
				resumen(44L, "ACTIVO", 6, 5), resumen(45L, "ACTIVO", 6, 5), resumen(46L, "ACTIVO", 6, 5));
		when(caso.analizar(any(), eq(SEDE), any(Long.class), anyString())).thenAnswer(inv -> vista(inv.getArgument(2)));

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX);

		assertThat(r.filas()).filteredOn(f -> "CASO_ABIERTO".equals(f.get("tipo"))).hasSize(5);
		assertThat(r.advertencias()).containsExactly("Tiene 6 casos abiertos; muestro los primeros 5");
		verify(caso, never()).analizar(any(), eq(SEDE), eq(46L), anyString());
	}

	@Test
	void usa_la_sede_del_actor() {
		conPermiso(true);
		conCasos(resumen(41L, "ACTIVO", 6, 5));
		when(caso.analizar(any(), eq(SEDE), eq(41L), anyString())).thenReturn(vista(41L));

		herramienta(true).ejecutar(ACTOR, Map.of("persona_id", PERSONA), CTX);

		verify(paciente).resumen(org.mockito.ArgumentMatchers.argThat(a -> a.consultorioId() == SEDE
				&& a.contextOrganizationId() == ORG && a.accountId() == 11L), eq(SEDE), eq(HISTORIA), anyString());
	}
}
