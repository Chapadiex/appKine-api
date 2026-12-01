package com.akine.scheduling.application;

import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.exception.SlotNoDisponibleException;
import com.akine.scheduling.domain.exception.TurnoConAtencionException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Reasignacion en lote (RQ-CAL-01): cada turno queda con el primer candidato que tiene lugar, a la misma
 * hora; sin lugar con ninguno no se toca; un rechazo no deshace los demas.
 */
class ReasignacionEnLoteServiceTest {

	private static final long ORG_ID = 10L;
	private static final long SEDE_ID = 20L;
	private static final long AUSENTE = 71L;
	private static final long GOMEZ = 72L;
	private static final long PEREZ = 73L;
	private static final String MOTIVO = "Licencia del profesional";

	private final CicloDeTurnoService ciclo = mock(CicloDeTurnoService.class);
	private final TurnoRepositoryPort turnos = mock(TurnoRepositoryPort.class);
	private final AvisosDeTurno avisos = mock(AvisosDeTurno.class);
	private final ReasignacionEnLoteService service = new ReasignacionEnLoteService(ciclo, turnos, avisos);
	private final OperatingActor actor = new OperatingActor(40L, false, ORG_ID, SEDE_ID);

	@Test
	@DisplayName("prueba los candidatos en orden, saltea al que ya lo tiene y conserva la hora")
	void primer_candidato_con_lugar() {
		Turno turno = mock(Turno.class, org.mockito.Answers.RETURNS_DEEP_STUBS);
		Instant inicio = Instant.parse("2026-12-04T12:00:00Z");
		prepararTurno(turno, 1L, inicio);
		given(turnos.findByIdInScope(ORG_ID, SEDE_ID, 1L)).willReturn(Optional.of(turno));
		TurnoView movido = TurnoView.de(turno);
		given(ciclo.reprogramar(any(), eq(SEDE_ID), eq(1L), argThat(c -> c != null && c.profesionalId() == GOMEZ)))
				.willThrow(new SlotNoDisponibleException("no atiende"));
		given(ciclo.reprogramar(any(), eq(SEDE_ID), eq(1L), argThat(c -> c != null && c.profesionalId() == PEREZ)))
				.willReturn(movido);
		given(avisos.destinoDe(ORG_ID, 500L)).willReturn(new AvisoAlPaciente(AvisoAlPaciente.SIN_CORREO, "3515550101"));

		var resultados = service.reasignar(actor, SEDE_ID,
				List.of(new ReasignacionEnLoteService.Item(1L, 3L)), List.of(AUSENTE, GOMEZ, PEREZ), MOTIVO);

		assertThat(resultados).singleElement().satisfies(r -> {
			assertThat(r.resultado()).isEqualTo("REASIGNADO");
			assertThat(r.profesionalAnteriorId()).isEqualTo(AUSENTE);
			assertThat(r.aviso().estado()).isEqualTo("SIN_CORREO");
			assertThat(r.aviso().telefono()).isEqualTo("3515550101");
		});
		ArgumentCaptor<ReprogramacionCommand> comando = ArgumentCaptor.forClass(ReprogramacionCommand.class);
		verify(ciclo, org.mockito.Mockito.times(2)).reprogramar(any(), eq(SEDE_ID), eq(1L), comando.capture());
		assertThat(comando.getAllValues())
				.extracting(ReprogramacionCommand::inicio, ReprogramacionCommand::expectedVersion)
				.containsOnly(tuple(inicio, 3L));
		verify(ciclo, never()).reprogramar(any(), eq(SEDE_ID), eq(1L),
				argThat(c -> c != null && c.profesionalId() == AUSENTE));
	}

	@Test
	@DisplayName("sin lugar con ninguno vuelve SIN_LUGAR; un rechazo propio del turno no prueba mas candidatos")
	void sin_lugar_y_rechazo() {
		Turno sinLugar = mock(Turno.class, org.mockito.Answers.RETURNS_DEEP_STUBS);
		prepararTurno(sinLugar, 1L, Instant.parse("2026-12-04T12:00:00Z"));
		Turno atendido = mock(Turno.class, org.mockito.Answers.RETURNS_DEEP_STUBS);
		prepararTurno(atendido, 2L, Instant.parse("2026-12-04T13:00:00Z"));
		given(turnos.findByIdInScope(ORG_ID, SEDE_ID, 1L)).willReturn(Optional.of(sinLugar));
		given(turnos.findByIdInScope(ORG_ID, SEDE_ID, 2L)).willReturn(Optional.of(atendido));
		given(turnos.findByIdInScope(ORG_ID, SEDE_ID, 3L)).willReturn(Optional.empty());
		given(ciclo.reprogramar(any(), eq(SEDE_ID), eq(1L), any()))
				.willThrow(new SlotNoDisponibleException("no atiende"));
		given(ciclo.reprogramar(any(), eq(SEDE_ID), eq(2L), any())).willThrow(new TurnoConAtencionException(2L));

		var resultados = service.reasignar(actor, SEDE_ID, List.of(
				new ReasignacionEnLoteService.Item(1L, 0L),
				new ReasignacionEnLoteService.Item(2L, 0L),
				new ReasignacionEnLoteService.Item(3L, 0L)), List.of(GOMEZ, PEREZ), MOTIVO);

		assertThat(resultados)
				.extracting(ReasignacionEnLoteService.ResultadoDeItem::turnoId,
						ReasignacionEnLoteService.ResultadoDeItem::resultado,
						ReasignacionEnLoteService.ResultadoDeItem::problemType)
				.containsExactly(
						tuple(1L, "SIN_LUGAR", "https://akine.app/problems/slot-no-disponible"),
						tuple(2L, "RECHAZADO", "https://akine.app/problems/turno-con-atencion"),
						tuple(3L, "RECHAZADO", "https://akine.app/problems/not-found"));
		verify(ciclo, org.mockito.Mockito.times(1)).reprogramar(any(), eq(SEDE_ID), eq(2L), any());
	}

	@Test
	@DisplayName("sin candidatos o sin motivo no arranca")
	void validaciones() {
		var items = List.of(new ReasignacionEnLoteService.Item(1L, 0L));
		assertThatThrownBy(() -> service.reasignar(actor, SEDE_ID, items, List.of(), MOTIVO))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.reasignar(actor, SEDE_ID, items, List.of(GOMEZ), " "))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static void prepararTurno(Turno turno, long id, Instant inicio) {
		given(turno.getId()).willReturn(id);
		given(turno.getConsultorioId()).willReturn(SEDE_ID);
		given(turno.getOfertaId()).willReturn(300L);
		given(turno.getPersonaId()).willReturn(500L);
		given(turno.getProfesionalMembershipId()).willReturn(AUSENTE);
		given(turno.getInicio()).willReturn(inicio);
		given(turno.getFin()).willReturn(inicio.plusSeconds(3600));
		given(turno.getEstado()).willReturn(com.akine.scheduling.domain.EstadoTurno.RESERVADO);
	}
}
