package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.person.spi.PacienteDirectory;
import com.akine.scheduling.application.FiltroDeTurnos;
import com.akine.scheduling.application.RecepcionService;
import com.akine.scheduling.application.TurnosDeSedeView;
import com.akine.scheduling.application.TurnoDelDiaView;
import com.akine.scheduling.application.TurnoDeCalendarioView;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TurnosParaElAgenteTest {

	private static com.akine.organization.spi.PermissionEvaluator concedido() {
		var evaluador = mock(com.akine.organization.spi.PermissionEvaluator.class);
		when(evaluador.evaluate(any())).thenReturn(com.akine.organization.spi.PermissionDecision.concedida("CONSULTORIO", false));
		return evaluador;
	}

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(1, false, 10L, 20L, "ORG_ADMIN");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(LocalDate.of(2026, 11, 23),
			ZoneId.of("America/Argentina/Cordoba"), null);

	@Test
	void personaDeOtraOrganizacionDaVacioYAdvertencia() {
		RecepcionService recepcion = mock(RecepcionService.class);
		PacienteDirectory pacientes = mock(PacienteDirectory.class);
		when(pacientes.find(anyLong(), anyLong())).thenReturn(Optional.empty());
		var turnos = new TurnosParaElAgente.Turnos(recepcion, pacientes, concedido());

		ResultadoDeHerramienta r = turnos.ejecutar(ACTOR, Map.of("persona_id", 999), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).containsExactly("No encontré esa persona");
		verifyNoInteractions(recepcion);
	}

	@Test
	void vinieronFiltraPresentesEnAtencionYAtendidos() {
		RecepcionService recepcion = mock(RecepcionService.class);
		TurnosDeSedeView vista = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(List.of());
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any()))
				.thenReturn(vista);
		var turnos = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido());

		turnos.ejecutar(ACTOR, Map.of("vinieron", true), CTX);

		ArgumentCaptor<FiltroDeTurnos> filtro = ArgumentCaptor.forClass(FiltroDeTurnos.class);
		verify(recepcion, org.mockito.Mockito.atLeastOnce()).delRango(any(), eq(20L), any(), any(), any(), any(), anyBoolean(), filtro.capture());
		assertThat(filtro.getAllValues().get(0).estados()).containsExactlyInAnyOrder("PRESENTE", "EN_ATENCION", "ATENDIDO");
	}
	@Test
	void horaEnCordobaConDiaCastellano() {
		TurnoDelDiaView turno = mock(TurnoDelDiaView.class);
		when(turno.inicio()).thenReturn(Instant.parse("2026-12-03T18:30:00Z"));
		var fila = TurnosParaElAgente.fila(new TurnoDeCalendarioView(turno, "Profesional"), CTX.zona());
		assertThat(fila).containsEntry("inicio", "2026-12-03 15:30").containsEntry("hora", "15:30").containsEntry("dia", "jueves 03/12");
	}

	@Test
	void personaSinFechasResumeProximosYPasados() {
		RecepcionService recepcion = mock(RecepcionService.class);
		PacienteDirectory pacientes = mock(PacienteDirectory.class);
		when(pacientes.find(anyLong(), anyLong())).thenReturn(Optional.of(mock(com.akine.person.spi.PacienteSnapshot.class)));
		Instant ahora = Instant.now();
		List<TurnoDeCalendarioView> lista = new java.util.ArrayList<>();
		for (int i = -10; i < 10; i++) {
			TurnoDelDiaView turno = mock(TurnoDelDiaView.class);
			when(turno.inicio()).thenReturn(ahora.plusSeconds(i * 3600L));
			when(turno.id()).thenReturn((long) i + 10);
			lista.add(new TurnoDeCalendarioView(turno, "Profesional"));
		}
		TurnosDeSedeView vista = mock(TurnosDeSedeView.class), vacia = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(lista);
		when(vacia.turnos()).thenReturn(List.of());
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any()))
				.thenReturn(vista, vacia, vacia, vacia);
		var r = new TurnosParaElAgente.Turnos(recepcion, pacientes, concedido()).ejecutar(ACTOR, Map.of("persona_id", 5), CTX);
		assertThat(r.filas()).extracting(f -> f.get("turno_id")).containsExactly(11L, 12L, 13L, 14L, 15L, 10L, 9L, 8L);
		assertThat(r.advertencias()).anyMatch(a -> a.contains("20 turnos") && a.contains("próximos 5") && a.contains("últimos 3"));
		assertThat(r.advertencias()).anyMatch(a -> a.contains("Período consultado"));
	}

	@Test
	void personaSinFechasConsultaNoventaDiasAtrasYSesentaAdelante() {
		RecepcionService recepcion = mock(RecepcionService.class);
		PacienteDirectory pacientes = mock(PacienteDirectory.class);
		when(pacientes.find(anyLong(), anyLong())).thenReturn(Optional.of(mock(com.akine.person.spi.PacienteSnapshot.class)));
		TurnosDeSedeView vista = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(List.of());
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(vista);
		new TurnosParaElAgente.Turnos(recepcion, pacientes, concedido()).ejecutar(ACTOR, Map.of("persona_id", 5), CTX);
		ArgumentCaptor<LocalDate> desde = ArgumentCaptor.forClass(LocalDate.class);
		ArgumentCaptor<LocalDate> hasta = ArgumentCaptor.forClass(LocalDate.class);
		verify(recepcion, org.mockito.Mockito.times(4)).delRango(any(), eq(20L), desde.capture(), hasta.capture(), any(), any(), anyBoolean(), any());
		assertThat(desde.getAllValues().get(0)).isEqualTo(CTX.hoy().minusDays(90));
		assertThat(hasta.getAllValues().get(3)).isEqualTo(CTX.hoy().plusDays(61));
	}

	@Test
	void ordenEligeElMasCercanoYFiltroVacioAdvierteOtrosEstados() {
		RecepcionService recepcion = mock(RecepcionService.class);
		TurnoDelDiaView anterior = mock(TurnoDelDiaView.class);
		TurnoDelDiaView posterior = mock(TurnoDelDiaView.class);
		when(anterior.inicio()).thenReturn(Instant.now().minusSeconds(60));
		when(posterior.inicio()).thenReturn(Instant.now().plusSeconds(60));
		TurnosDeSedeView vista = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(List.of(new TurnoDeCalendarioView(anterior, "A"), new TurnoDeCalendarioView(posterior, "B")));
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(vista);
		var herramienta = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido());
		assertThat(herramienta.ejecutar(ACTOR, Map.of("orden", "proximo", "desde", CTX.hoy().toString()), CTX).filas())
				.singleElement().satisfies(f -> assertThat(f).containsEntry("profesional", "B"));
		assertThat(herramienta.ejecutar(ACTOR, Map.of("orden", "ultimo", "desde", CTX.hoy().toString()), CTX).filas())
				.singleElement().satisfies(f -> assertThat(f).containsEntry("profesional", "A"));
		TurnosDeSedeView vacia = mock(TurnosDeSedeView.class);
		when(vacia.turnos()).thenReturn(List.of());
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any()))
				.thenReturn(vacia, vista);
		assertThat(herramienta.ejecutar(ACTOR, Map.of("estado", "RESERVADO"), CTX).advertencias())
				.anyMatch(a -> a.contains("0 con estado RESERVADO") && a.contains("2 turnos"));
	}

	@Test
	void conPersonaYFiltroSinCoincidenciasDevuelveSusTurnosEnOtrosEstados() {
		RecepcionService recepcion = mock(RecepcionService.class);
		PacienteDirectory pacientes = mock(PacienteDirectory.class);
		when(pacientes.find(anyLong(), anyLong())).thenReturn(Optional.of(mock(com.akine.person.spi.PacienteSnapshot.class)));
		TurnoDelDiaView ausente = mock(TurnoDelDiaView.class);
		when(ausente.inicio()).thenReturn(Instant.now().minusSeconds(600));
		when(ausente.estado()).thenReturn("AUSENTE");
		TurnosDeSedeView vacia = mock(TurnosDeSedeView.class);
		when(vacia.turnos()).thenReturn(List.of());
		TurnosDeSedeView vista = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(List.of(new TurnoDeCalendarioView(ausente, "A")));
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(vacia, vista);

		ResultadoDeHerramienta r = new TurnosParaElAgente.Turnos(recepcion, pacientes, concedido()).ejecutar(ACTOR,
				Map.of("persona_id", 5, "vinieron", true, "desde", CTX.hoy().toString(), "hasta", CTX.hoy().toString()), CTX);

		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("estado", "AUSENTE"));
		assertThat(r.advertencias()).anyMatch(a -> a.startsWith("Ningún turno de la persona con estado"));
	}

	@Test
	void noLlegadosIncluyeAusentesYReservasPasadasSinLlegada() {
		var recepcion = mock(RecepcionService.class);
		var vista = mock(TurnosDeSedeView.class);
		Instant ahora = Instant.now();
		var lista = new java.util.ArrayList<TurnoDeCalendarioView>();
		for (int i = 0; i < 5; i++) {
			var turno = mock(TurnoDelDiaView.class);
			when(turno.id()).thenReturn((long) i);
			when(turno.estado()).thenReturn(List.of("AUSENTE", "RESERVADO", "CONFIRMADO", "RESERVADO", "CONFIRMADO").get(i));
			when(turno.inicio()).thenReturn(i == 3 ? ahora.plusSeconds(3600) : ahora.minusSeconds(3600));
			if (i == 4) when(turno.llegadaEn()).thenReturn(ahora.minusSeconds(300));
			lista.add(new TurnoDeCalendarioView(turno, "Profesional"));
		}
		when(vista.turnos()).thenReturn(lista);
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(vista);
		var r = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido())
				.ejecutar(ACTOR, Map.of("vinieron", false, "estado", "AUSENTE"), CTX);
		assertThat(r.filas()).extracting(f -> f.get("turno_id")).containsExactlyInAnyOrder(0L, 1L, 2L);
	}
	@Test
	void ausentesAvisaQueHayReservasPasadasSinLlegada() {
		var recepcion = mock(RecepcionService.class);
		Instant ahora = Instant.now();
		var ausente = mock(TurnoDelDiaView.class);
		when(ausente.estado()).thenReturn("AUSENTE");
		when(ausente.inicio()).thenReturn(ahora.minusSeconds(7200));
		var reservado = mock(TurnoDelDiaView.class);
		when(reservado.estado()).thenReturn("RESERVADO");
		when(reservado.inicio()).thenReturn(ahora.minusSeconds(3600));
		var conAusente = mock(TurnosDeSedeView.class);
		when(conAusente.turnos()).thenReturn(List.of(new TurnoDeCalendarioView(ausente, "Profesional")));
		var conReserva = mock(TurnosDeSedeView.class);
		when(conReserva.turnos()).thenReturn(List.of(new TurnoDeCalendarioView(reservado, "Profesional")));
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(conAusente, conReserva);
		var r = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido())
				.ejecutar(ACTOR, Map.of("estado", "AUSENTE"), CTX);
		assertThat(r.filas()).hasSize(1);
		assertThat(r.advertencias()).contains("Además hay 1 turnos ya pasados, reservados o confirmados, sin llegada registrada.");
	}

	@Test
	void noVinieronMarcaLaAsistenciaDeAusentesYReservasPasadas() {
		var recepcion = mock(RecepcionService.class);
		Instant ahora = Instant.now();
		var ausente = mock(TurnoDelDiaView.class);
		when(ausente.estado()).thenReturn("AUSENTE");
		when(ausente.inicio()).thenReturn(ahora.minusSeconds(7200));
		var reservado = mock(TurnoDelDiaView.class);
		when(reservado.estado()).thenReturn("RESERVADO");
		when(reservado.inicio()).thenReturn(ahora.minusSeconds(3600));
		var vista = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(List.of(new TurnoDeCalendarioView(ausente, "Profesional"),
				new TurnoDeCalendarioView(reservado, "Profesional")));
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(vista);
		var r = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido())
				.ejecutar(ACTOR, Map.of("vinieron", false), CTX);
		assertThat(r.filas()).extracting(f -> f.get("asistencia"))
				.containsExactly("no vino: ausente", "no vino: sin llegada registrada");
		assertThat(r.advertencias()).anyMatch(a -> a.startsWith("Todas estas filas son turnos sin llegada"));
	}

	@Test
	void filtrosSeAplicanAntesDelLimiteYEnConsultaAlternativa() {
		var recepcion = mock(RecepcionService.class);
		var vacia = mock(TurnosDeSedeView.class);
		var filtrada = mock(TurnosDeSedeView.class);
		var turno = mock(TurnoDelDiaView.class);
		when(turno.inicio()).thenReturn(Instant.parse("2026-11-23T12:00:00Z"));
		when(vacia.turnos()).thenReturn(List.of());
		when(filtrada.turnos()).thenReturn(List.of(new TurnoDeCalendarioView(turno, "Profesional")));
		when(recepcion.delRango(any(), anyLong(), any(), any(), eq(17L), eq(23L), anyBoolean(), any()))
				.thenReturn(vacia, filtrada);
		var herramienta = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido());
		var resultado = herramienta.ejecutar(ACTOR, Map.of("profesional_id", 17, "oferta_id", 23, "estado", "PRESENTE"), CTX);
		assertThat(resultado.advertencias()).anyMatch(a -> a.contains("1 turnos en otros estados"));
		verify(recepcion, org.mockito.Mockito.times(2)).delRango(any(), eq(20L), any(), any(), eq(17L), eq(23L), anyBoolean(), any());
	}

	@Test
	void filtraPorNombreDelProfesional() {
		var recepcion = mock(RecepcionService.class);
		var deDiego = mock(TurnoDelDiaView.class);
		when(deDiego.inicio()).thenReturn(Instant.parse("2026-11-23T12:00:00Z"));
		var deLucia = mock(TurnoDelDiaView.class);
		when(deLucia.inicio()).thenReturn(Instant.parse("2026-11-23T13:00:00Z"));
		var vista = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(List.of(new TurnoDeCalendarioView(deDiego, "Diego Paz"), new TurnoDeCalendarioView(deLucia, "Lucía Ferrari")));
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(vista);
		var r = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido())
				.ejecutar(ACTOR, Map.of("profesional", "diego paz"), CTX);
		assertThat(r.filas()).extracting(f -> f.get("profesional")).containsExactly("Diego Paz");
	}


	@Test
	void un_profesional_que_pregunta_por_lo_suyo_ve_solo_su_agenda() {
		RecepcionService recepcion = mock(RecepcionService.class);
		TurnosDeSedeView vista = mock(TurnosDeSedeView.class);
		when(vista.turnos()).thenReturn(List.of());
		when(recepcion.delRango(any(), anyLong(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(vista);
		var memberships = mock(com.akine.organization.spi.ConsultorioMembershipDirectory.class);
		when(memberships.findByAccount(10L, 5L)).thenReturn(List.of(
				new com.akine.organization.spi.ConsultorioMembershipSnapshot(76L, 5L, 10L, 99L, "PROFESIONAL", "ACTIVA", null, null, true, true),
				new com.akine.organization.spi.ConsultorioMembershipSnapshot(77L, 5L, 10L, 20L, "PROFESIONAL", "ACTIVA", null, null, true, true)));
		var turnos = new TurnosParaElAgente.Turnos(recepcion, mock(PacienteDirectory.class), concedido(), memberships);
		var profesional = new ActorDelAsistente(5, false, 10L, 20L, "PROFESIONAL");
		var mio = new ContextoDeConsulta(LocalDate.of(2026, 11, 23), ZoneId.of("America/Argentina/Cordoba"), null, "¿algún paciente mío faltó hoy?");

		var r = turnos.ejecutar(profesional, Map.of("vinieron", false), mio);

		verify(recepcion, org.mockito.Mockito.atLeastOnce()).delRango(any(), eq(20L), any(), any(), eq(77L), any(), anyBoolean(), any());
		assertThat(r.advertencias()).contains(TurnosParaElAgente.Turnos.SOLO_LOS_TUYOS);

		var sede = new ContextoDeConsulta(LocalDate.of(2026, 11, 23), ZoneId.of("America/Argentina/Cordoba"), null, "¿quiénes faltaron hoy?");
		assertThat(turnos.ejecutar(profesional, Map.of("vinieron", false), sede).advertencias()).doesNotContain(TurnosParaElAgente.Turnos.SOLO_LOS_TUYOS);
		assertThat(turnos.ejecutar(ACTOR, Map.of("vinieron", false), mio).advertencias()).doesNotContain(TurnosParaElAgente.Turnos.SOLO_LOS_TUYOS);
	}

	@Test
	void la_fila_nombra_a_la_persona() {
		TurnoDelDiaView turno = mock(TurnoDelDiaView.class);
		when(turno.inicio()).thenReturn(Instant.parse("2026-12-03T18:30:00Z"));
		when(turno.personaNombre()).thenReturn("Quiroga, Pedro");
		assertThat(TurnosParaElAgente.fila(new TurnoDeCalendarioView(turno, "Profesional"), CTX.zona()))
				.containsEntry("persona", "Quiroga, Pedro");
	}
}
