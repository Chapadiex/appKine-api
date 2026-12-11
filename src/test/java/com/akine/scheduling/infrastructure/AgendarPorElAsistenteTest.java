package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.PedidoDeAccion;
import com.akine.assistant.spi.PedidoDeAccion.TurnoPedido;
import com.akine.assistant.spi.PropuestaDeAccion;
import com.akine.assistant.spi.ResultadoDeAccion;
import com.akine.assistant.spi.Tarjeta.OpcionDeTarjeta;
import com.akine.assistant.spi.Tarjeta.TarjetaDeTurno;
import com.akine.assistant.spi.TipoDeAccion;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.scheduling.application.AgendaDelProfesional;
import com.akine.scheduling.application.AvisoAlPaciente;
import com.akine.scheduling.application.AvisosDeTurno;
import com.akine.scheduling.application.BusquedaDeDisponibilidad;
import com.akine.scheduling.application.DisponibilidadDeTurnosService;
import com.akine.scheduling.application.DisponibilidadView;
import com.akine.scheduling.application.DisponibilidadView.HorarioDisponibleView;
import com.akine.scheduling.application.ReservaCommand;
import com.akine.scheduling.application.ResultadoDeReserva;
import com.akine.scheduling.application.TurnoService;
import com.akine.scheduling.application.TurnoView;
import com.akine.scheduling.application.ValidacionDeHorarioView.RecursoLibreView;
import com.akine.scheduling.domain.exception.PersonaSinPerfilPacienteException;
import com.akine.scheduling.domain.exception.RecursoOcupadoException;
import com.akine.scheduling.domain.exception.SlotCompletoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** El turno dicho al asistente (AKINE-asistente-acciones §6.7): nunca inventa, y ofrece solo lo libre. */
class AgendarPorElAsistenteTest {

	private static final long ORG = 1L;
	private static final long SEDE = 2L;
	private static final long CUENTA = 3L;
	private static final long PERSONA = 50L;
	private static final long OFERTA = 70L;
	private static final long LAURA = 11L;
	private static final long MARTIN = 12L;
	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Cordoba");
	/** Martes, despues del reloj fijo. */
	private static final LocalDate MARTES = LocalDate.of(2030, 3, 5);
	private static final Clock RELOJ = Clock.fixed(Instant.parse("2030-03-01T15:00:00Z"), ZoneOffset.UTC);
	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(CUENTA, false, ORG, SEDE, "ADMINISTRATIVO");
	private static final OfertaSnapshot KINE = oferta(OFERTA, "Kinesiología", 45);

	private final DisponibilidadDeTurnosService disponibilidad = mock(DisponibilidadDeTurnosService.class);
	private final TurnoService turnos = mock(TurnoService.class);
	private final OfertaDirectory ofertas = mock(OfertaDirectory.class);
	private final ConsultorioDirectory consultorios = mock(ConsultorioDirectory.class);
	private final ConsultorioMembershipDirectory memberships = mock(ConsultorioMembershipDirectory.class);
	private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	private final AgendaDelProfesional agendaDelProfesional = mock(AgendaDelProfesional.class);
	private final AvisosDeTurno avisos = mock(AvisosDeTurno.class);
	private final AgendarPorElAsistente accion = new AgendarPorElAsistente(disponibilidad, turnos, ofertas,
			consultorios, memberships, permisos, agendaDelProfesional, avisos, RELOJ);

	@BeforeEach
	void sede() {
		when(consultorios.find(ORG, SEDE)).thenReturn(Optional.of(new ConsultorioSnapshot(SEDE, ORG, "Centro",
				ZONA.getId(), true, true, null, null, null)));
		when(ofertas.activasDeLaSede(ORG, SEDE)).thenReturn(List.of(KINE, oferta(71L, "Fisioterapia", 30)));
		when(disponibilidad.profesionales(any(), eq(SEDE), eq(OFERTA)))
				.thenReturn(List.of(new RecursoLibreView(LAURA, "Laura Gómez"), new RecursoLibreView(MARTIN, "Martín Ruiz")));
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("SEDE", false));
		when(avisos.destinoDe(ORG, PERSONA)).thenReturn(new AvisoAlPaciente(AvisoAlPaciente.ENCOLADO, null));
	}

	@Test
	void el_horario_pedido_libre_arma_la_tarjeta_con_el_inicio() {
		libres(LAURA, a(9, 0), a(10, 0), a(11, 30));

		PropuestaDeAccion p = accion.preparar(ACTOR, pedido("kinesio", "laura", MARTES, LocalTime.of(10, 0)));

		TarjetaDeTurno t = (TarjetaDeTurno) p.tarjeta();
		assertThat(p.titulo()).isEqualTo("Turno para Strudel, Juan");
		assertThat(p.bloqueos()).isEmpty();
		assertThat(p.avisos()).isEmpty();
		assertThat(t.ofertaId()).isEqualTo(OFERTA);
		assertThat(t.ofertas()).extracting(OpcionDeTarjeta::etiqueta).containsExactly("Kinesiología · 45 min");
		assertThat(t.profesionalId()).isEqualTo(LAURA);
		assertThat(t.fecha()).isEqualTo(MARTES);
		assertThat(t.inicio()).isEqualTo(a(10, 0));
		assertThat(t.horarios()).extracting(OpcionDeTarjeta::etiqueta).containsExactly("09:00", "10:00", "11:30");
		assertThat(t.horarios().get(1).id()).isEqualTo(a(10, 0).toEpochMilli());
		assertThat(t.avisoPorMail()).isTrue();
		assertThat(p.referencias()).containsEntry(PropuestaDeAccion.PERSONA, PERSONA);
		// Se buscan los libres de ESE dia con ese profesional: el mismo motor de la agenda.
		ArgumentCaptor<BusquedaDeDisponibilidad> busqueda = ArgumentCaptor.forClass(BusquedaDeDisponibilidad.class);
		verify(disponibilidad).buscar(any(), eq(SEDE), busqueda.capture());
		assertThat(busqueda.getValue().desde()).isEqualTo(MARTES);
		assertThat(busqueda.getValue().hasta()).isEqualTo(MARTES.plusDays(1));
		assertThat(busqueda.getValue().profesionalId()).isEqualTo(LAURA);
	}

	@Test
	void el_horario_ocupado_no_elige_otro_y_ofrece_los_libres_del_dia() {
		libres(LAURA, a(9, 0), a(11, 30), a(12, 15));

		PropuestaDeAccion p = accion.preparar(ACTOR, pedido("Kinesiología", "Laura", MARTES, LocalTime.of(10, 0)));

		TarjetaDeTurno t = (TarjetaDeTurno) p.tarjeta();
		assertThat(p.bloqueos()).as("no es un bloqueo: es algo para elegir").isEmpty();
		assertThat(t.inicio()).isNull();
		assertThat(t.horaPedida()).isEqualTo("10:00");
		assertThat(t.horarios()).extracting(OpcionDeTarjeta::etiqueta).containsExactly("09:00", "11:30", "12:15");
		assertThat(p.avisos()).singleElement().asString().contains("Las 10:00 que pediste ya están ocupadas");
	}

	@Test
	void sin_dia_o_sin_hora_no_hay_tarjeta_y_se_pide_el_dato() {
		PropuestaDeAccion sinHora = accion.preparar(ACTOR, pedido("kinesio", "laura", MARTES, null));
		PropuestaDeAccion sinDia = accion.preparar(ACTOR, pedido("kinesio", "laura", null, LocalTime.of(10, 0)));
		PropuestaDeAccion nada = accion.preparar(ACTOR, pedido("kinesio", null, null, null));

		assertThat(sinHora.tarjeta()).isNull();
		assertThat(sinHora.sinTarjeta()).contains("la hora");
		assertThat(sinDia.tarjeta()).isNull();
		assertThat(sinDia.sinTarjeta()).contains("el día");
		assertThat(nada.sinTarjeta()).contains("el día y la hora");
		verifyNoInteractions(disponibilidad);
	}

	@Test
	void el_profesional_que_pide_queda_como_quien_atiende() {
		agendaPropia();
		libres(LAURA, a(10, 0));

		PropuestaDeAccion p = accion.preparar(ACTOR, pedido("kinesio", null, MARTES, LocalTime.of(10, 0)));

		TarjetaDeTurno t = (TarjetaDeTurno) p.tarjeta();
		assertThat(p.bloqueos()).isEmpty();
		assertThat(t.profesionalId()).isEqualTo(LAURA);
		assertThat(t.profesionales()).extracting(OpcionDeTarjeta::id).containsExactly(LAURA);
		assertThat(t.inicio()).isEqualTo(a(10, 0));
	}

	@Test
	void el_profesional_que_nombra_a_otro_queda_bloqueado() {
		agendaPropia();

		PropuestaDeAccion p = accion.preparar(ACTOR, pedido("kinesio", "Martín", MARTES, LocalTime.of(10, 0)));

		assertThat(p.bloqueos()).containsExactly(AgendarPorElAsistente.SOLO_TU_AGENDA);
		verify(disponibilidad, never()).buscar(any(), anyLong(), any());
	}

	@Test
	void sin_nombrar_a_nadie_y_con_varios_libres_hay_que_elegir_el_profesional() {
		when(disponibilidad.buscar(any(), eq(SEDE), any())).thenReturn(vista(List.of(
				horario(LAURA, a(10, 0)), horario(MARTIN, a(10, 0)), horario(MARTIN, a(11, 0)))));

		PropuestaDeAccion p = accion.preparar(ACTOR, pedido("kinesio", null, MARTES, LocalTime.of(10, 0)));

		TarjetaDeTurno t = (TarjetaDeTurno) p.tarjeta();
		assertThat(p.bloqueos()).isEmpty();
		assertThat(t.profesionalId()).isNull();
		assertThat(t.profesionales()).extracting(OpcionDeTarjeta::etiqueta).containsExactly("Laura Gómez", "Martín Ruiz");
		assertThat(t.inicio()).isEqualTo(a(10, 0));
	}

	@Test
	void sin_nombrar_a_nadie_y_con_uno_solo_libre_queda_ese() {
		when(disponibilidad.buscar(any(), eq(SEDE), any())).thenReturn(vista(List.of(
				horario(LAURA, a(9, 0)), horario(MARTIN, a(10, 0)))));

		TarjetaDeTurno t = (TarjetaDeTurno) accion.preparar(ACTOR, pedido("kinesio", null, MARTES,
				LocalTime.of(10, 0))).tarjeta();

		assertThat(t.profesionalId()).isEqualTo(MARTIN);
		assertThat(t.inicio()).isEqualTo(a(10, 0));
	}

	@Test
	void un_horario_pasado_es_un_bloqueo() {
		PropuestaDeAccion p = accion.preparar(ACTOR, pedido("kinesio", "laura", LocalDate.of(2030, 2, 26),
				LocalTime.of(10, 0)));

		assertThat(p.bloqueos()).singleElement().asString().contains("ya pasó");
		verify(disponibilidad, never()).buscar(any(), anyLong(), any());
	}

	@Test
	void una_sede_sin_agenda_es_un_bloqueo() {
		when(consultorios.find(ORG, SEDE)).thenReturn(Optional.of(new ConsultorioSnapshot(SEDE, ORG, "Centro",
				ZONA.getId(), true, false, null, null, null)));

		PropuestaDeAccion p = accion.preparar(ACTOR, pedido("kinesio", "laura", MARTES, LocalTime.of(10, 0)));

		assertThat(p.bloqueos()).singleElement().asString().contains("agenda habilitada");
	}

	@Test
	void sin_servicio_dicho_y_con_varios_hay_que_elegirlo() {
		TarjetaDeTurno t = (TarjetaDeTurno) accion.preparar(ACTOR, pedido(null, "laura", MARTES,
				LocalTime.of(10, 0))).tarjeta();

		assertThat(t.ofertaId()).isNull();
		assertThat(t.ofertas()).extracting(OpcionDeTarjeta::etiqueta)
				.containsExactly("Fisioterapia · 30 min", "Kinesiología · 45 min");
		assertThat(t.inicio()).isNull();
	}

	@Test
	void confirmar_reserva_con_la_clave_de_la_accion_y_deja_el_enlace_al_turno() {
		TurnoView turno = mock(TurnoView.class);
		when(turno.id()).thenReturn(812L);
		when(turno.inicio()).thenReturn(a(10, 0));
		when(turno.profesionalId()).thenReturn(LAURA);
		when(turnos.reservar(any(), eq(SEDE), eq(OFERTA), any())).thenReturn(new ResultadoDeReserva(turno, true));

		ResultadoDeAccion r = accion.ejecutar(ACTOR, 99L, tarjeta(a(10, 0), LAURA, "  llega en silla  "));

		assertThat(r.fueConfirmada()).isTrue();
		assertThat(r.texto()).isEqualTo("Turno reservado: martes 05/03 a las 10:00 con Laura Gómez.");
		assertThat(r.enlace()).isEqualTo("/agenda?fecha=2030-03-05&turno=812");
		assertThat(r.referencias()).containsEntry("turnoId", 812L).containsEntry("personaId", PERSONA);
		ArgumentCaptor<ReservaCommand> comando = ArgumentCaptor.forClass(ReservaCommand.class);
		verify(turnos).reservar(any(), eq(SEDE), eq(OFERTA), comando.capture());
		assertThat(comando.getValue().idempotencyKey()).isEqualTo("asistente-accion-99");
		assertThat(comando.getValue().espacioId()).as("el box lo asigna el sistema").isNull();
		assertThat(comando.getValue().esSobreturno()).isFalse();
		assertThat(comando.getValue().observaciones()).isEqualTo("llega en silla");
	}

	@Test
	void los_rechazos_de_la_reserva_vuelven_con_un_texto_legible() {
		when(turnos.reservar(any(), eq(SEDE), eq(OFERTA), any()))
				.thenThrow(new RecursoOcupadoException("profesional"))
				.thenThrow(new SlotCompletoException(1))
				.thenThrow(new PersonaSinPerfilPacienteException(PERSONA));

		assertThat(accion.ejecutar(ACTOR, 1L, tarjeta(a(10, 0), LAURA, null)).texto()).contains("elegí otro horario");
		assertThat(accion.ejecutar(ACTOR, 1L, tarjeta(a(10, 0), LAURA, null)).texto()).contains("se completó");
		ResultadoDeAccion sinPerfil = accion.ejecutar(ACTOR, 1L, tarjeta(a(10, 0), LAURA, null));
		assertThat(sinPerfil.fueConfirmada()).isFalse();
		assertThat(sinPerfil.texto()).contains("perfil de paciente");
	}

	@Test
	void confirmar_sin_horario_o_en_la_agenda_de_otro_no_reserva() {
		agendaPropia();
		when(agendaDelProfesional.esDelActor(any(), eq(ORG), eq(MARTIN))).thenReturn(false);

		assertThat(accion.ejecutar(ACTOR, 1L, tarjeta(null, LAURA, null)).texto()).isEqualTo("Falta elegir el horario.");
		assertThat(accion.ejecutar(ACTOR, 1L, tarjeta(a(10, 0), MARTIN, null)).texto())
				.isEqualTo(AgendarPorElAsistente.SOLO_TU_AGENDA);
		verifyNoInteractions(turnos);
	}

	private void agendaPropia() {
		when(permisos.evaluate(any())).thenReturn(
				PermissionDecision.concedida(PermissionDecision.ALCANCE_ACTIVIDAD_PROPIA, false));
		when(memberships.findByAccount(ORG, CUENTA)).thenReturn(List.of(new ConsultorioMembershipSnapshot(LAURA, CUENTA,
				ORG, SEDE, "PROFESIONAL", "ACTIVE", Instant.parse("2020-01-01T00:00:00Z"), null, true, true)));
	}

	private void libres(long profesionalId, Instant... horarios) {
		when(disponibilidad.buscar(any(), eq(SEDE), any())).thenReturn(vista(java.util.Arrays.stream(horarios)
				.map(h -> horario(profesionalId, h)).toList()));
	}

	private static DisponibilidadView vista(List<HorarioDisponibleView> horarios) {
		return new DisponibilidadView(OFERTA, "Kinesiología", 45, false, ZONA.getId(), MARTES.plusDays(1), false,
				List.of(), horarios);
	}

	private static HorarioDisponibleView horario(long profesionalId, Instant desde) {
		return new HorarioDisponibleView(desde, desde.plusSeconds(45 * 60), profesionalId,
				profesionalId == LAURA ? "Laura Gómez" : "Martín Ruiz", null, null, 1);
	}

	private static TarjetaDeTurno tarjeta(Instant inicio, long profesionalId, String observaciones) {
		return new TarjetaDeTurno(PERSONA, "Strudel, Juan", OFERTA,
				List.of(new OpcionDeTarjeta(OFERTA, "Kinesiología · 45 min")), profesionalId,
				List.of(new OpcionDeTarjeta(LAURA, "Laura Gómez"), new OpcionDeTarjeta(MARTIN, "Martín Ruiz")), MARTES,
				inicio, List.of(), observaciones, "10:00", true);
	}

	private static PedidoDeAccion pedido(String oferta, String profesional, LocalDate fecha, LocalTime hora) {
		return new PedidoDeAccion(TipoDeAccion.TURNO, PERSONA, "Strudel, Juan", null, null, null, null, null, null,
				null, "agendale", MARTES.minusDays(4), ZONA,
				new TurnoPedido(oferta, null, profesional, null, fecha, hora, null));
	}

	private static Instant a(int hora, int minuto) {
		return MARTES.atTime(hora, minuto).atZone(ZONA).toInstant();
	}

	private static OfertaSnapshot oferta(long id, String nombre, int minutos) {
		return new OfertaSnapshot(id, ORG, SEDE, null, nombre, minutos, 1, false, true, false, false, true,
				LocalDate.of(2020, 1, 1), null, true, null);
	}
}
