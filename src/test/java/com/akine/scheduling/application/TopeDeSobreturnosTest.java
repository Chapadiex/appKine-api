package com.akine.scheduling.application;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.resource.spi.DisponibilidadDirectory;
import com.akine.resource.spi.EspacioDirectory;
import com.akine.scheduling.domain.PoliticaDeAgenda;
import com.akine.scheduling.domain.exception.SobreturnoTopeAlcanzadoException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.PoliticaDeAgendaRepositoryPort;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import com.akine.scheduling.spi.OcupacionDePersona;
import com.akine.scheduling.spi.OcupacionExternaProbe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * RQ-CAL-04: el tope de sobreturnos por franja que fija la sede (politica de agenda, V56). Sin politica
 * no hay limite; con tope cero no se admite ninguno; con tope N se cuentan los que ya se cruzan.
 */
class TopeDeSobreturnosTest {

	private static final long ORG_ID = 1L;
	private static final long SEDE_ID = 7L;
	private static final long OFERTA_ID = 42L;
	private static final Instant INICIO = Instant.parse("2026-12-04T12:00:00Z");
	private static final Instant FIN = INICIO.plus(Duration.ofMinutes(45));

	private final TurnoRepositoryPort turnos = mock(TurnoRepositoryPort.class);
	private final PoliticaDeAgendaRepositoryPort politicas = mock(PoliticaDeAgendaRepositoryPort.class);
	private final OfertaSnapshot oferta = mock(OfertaSnapshot.class);
	private RevalidadorDeSlot revalidador;

	@BeforeEach
	void setUp() {
		// Una oferta sin profesional ni box: lo unico que queda por decidir es el tope.
		given(oferta.id()).willReturn(OFERTA_ID);
		revalidador = new RevalidadorDeSlot(
				turnos, mock(OfertaDirectory.class), mock(DisponibilidadDirectory.class),
				mock(EspacioDirectory.class), mock(OcupacionExternaProbe.class), mock(AgendaDelProfesional.class),
				mock(OcupacionDePersona.class), politicas);
	}

	@Test
	@DisplayName("sin politica guardada, o con tope nulo, el sobreturno pasa sin contar nada")
	void sin_tope() {
		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.empty());
		assertThatCode(() -> revalidador.evaluarSinLock(sobreturno(null))).doesNotThrowAnyException();

		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.of(politica(null)));
		assertThatCode(() -> revalidador.evaluarSinLock(sobreturno(null))).doesNotThrowAnyException();

		verify(turnos, never()).contarSobreturnosQueCruzan(
				anyLong(), anyLong(), anyLong(), anyLong(), any(), any(), anyLong());
	}

	@Test
	@DisplayName("con tope cero la sede no admite sobreturnos")
	void tope_cero() {
		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.of(politica(0)));

		assertThatThrownBy(() -> revalidador.evaluarSinLock(sobreturno(null)))
				.isInstanceOfSatisfying(SobreturnoTopeAlcanzadoException.class,
						rechazo -> assertThat(rechazo.getTope()).isZero())
				.hasMessage("La sede no admite sobreturnos");
	}

	@Test
	@DisplayName("con tope N pasa mientras haya menos de N que se crucen, sin contar el turno que se mueve")
	void tope_n() {
		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.of(politica(2)));
		given(turnos.contarSobreturnosQueCruzan(ORG_ID, SEDE_ID, OFERTA_ID, -1L, INICIO, FIN, 301L)).willReturn(1L);
		assertThatCode(() -> revalidador.evaluarSinLock(sobreturno(301L))).doesNotThrowAnyException();

		given(turnos.contarSobreturnosQueCruzan(ORG_ID, SEDE_ID, OFERTA_ID, -1L, INICIO, FIN, -1L)).willReturn(2L);
		assertThatThrownBy(() -> revalidador.evaluarSinLock(sobreturno(null)))
				.isInstanceOfSatisfying(SobreturnoTopeAlcanzadoException.class,
						rechazo -> assertThat(rechazo.getTope()).isEqualTo(2));
	}

	@Test
	@DisplayName("un turno comun no mira la politica")
	void turno_comun() {
		assertThatCode(() -> revalidador.evaluarSinLock(new RevalidadorDeSlot.Pedido(
				ORG_ID, SEDE_ID, sede(), oferta, INICIO, FIN, null, null, null, false)))
				.isInstanceOf(RuntimeException.class);
		verify(politicas, never()).findDeLaSede(anyLong(), anyLong());
	}

	private RevalidadorDeSlot.Pedido sobreturno(Long turnoExcluidoId) {
		return new RevalidadorDeSlot.Pedido(
				ORG_ID, SEDE_ID, sede(), oferta, INICIO, FIN, null, turnoExcluidoId, null, true);
	}

	private static PoliticaDeAgenda politica(Integer tope) {
		return new PoliticaDeAgenda(ORG_ID, SEDE_ID, tope, 40L, Instant.now());
	}

	private static ConsultorioSnapshot sede() {
		return new ConsultorioSnapshot(SEDE_ID, ORG_ID, "Sede", "UTC", true);
	}
}
