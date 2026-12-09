package com.akine.scheduling.application;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionGuard;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.scheduling.domain.TipoEventoTurno;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.domain.TurnoEvento;
import com.akine.scheduling.domain.exception.TurnoConAtencionCerradaException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoEventoRepositoryPort;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.TurnoRepositoryPort;
import com.akine.scheduling.spi.AtencionProbe;
import com.akine.scheduling.spi.PrepagoDeTurnoProbe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CambioDePracticaDelTurnoTest {

	private static final long ORG = 1L;
	private static final long SEDE = 2L;
	private static final long TURNO = 50L;
	private static final long OFERTA_EVAL = 10L;
	private static final long OFERTA_SESION = 11L;
	private static final long PRACTICA_EVAL = 1L;
	private static final long PRACTICA_SESION = 2L;

	@Mock private TurnoRepositoryPort turnos;
	@Mock private TurnoEventoRepositoryPort eventos;
	@Mock private OfertaDirectory ofertas;
	@Mock private ConsultorioDirectory consultorios;
	@Mock private PermissionGuard permissionGuard;
	@Mock private AtencionProbe atenciones;
	@Mock private PrepagoDeTurnoProbe prepagos;

	private final OperatingActor actor = new OperatingActor(9L, false, ORG, SEDE);
	private CambioDePracticaDelTurnoService service;
	private Turno turno;

	@BeforeEach
	void preparar() {
		service = new CambioDePracticaDelTurnoService(turnos, eventos, ofertas, consultorios, permissionGuard,
				atenciones, prepagos, mock(AgendaDelProfesional.class), mock(AuditTrail.class));
		Instant inicio = Instant.now().plus(Duration.ofDays(1));
		turno = new Turno(ORG, SEDE, OFERTA_EVAL, 7L, 31L, null, inicio, inicio.plus(Duration.ofMinutes(45)),
				9L, Instant.now(), null, null);
		turno.fijarPractica(PRACTICA_EVAL);
		ReflectionTestUtils.setField(turno, "id", TURNO);

		given(consultorios.find(ORG, SEDE)).willReturn(Optional.of(
				new ConsultorioSnapshot(SEDE, ORG, "Sede", "America/Argentina/Cordoba", true)));
		given(permissionGuard.requirePermission(any())).willReturn(PermissionDecision.concedida("BRANCH", false));
		given(turnos.findByIdInScope(ORG, SEDE, TURNO)).willReturn(Optional.of(turno));
		given(turnos.saveAndFlush(any())).willAnswer(invocacion -> invocacion.getArgument(0));
		given(atenciones.atencionesDe(anyLong(), any())).willReturn(Map.of());
		given(ofertas.find(ORG, SEDE, OFERTA_SESION)).willReturn(Optional.of(practicaDeSede(OFERTA_SESION, PRACTICA_SESION)));
	}

	@Test
	void reservar_copia_la_practica_de_la_oferta() {
		Turno nuevo = new Turno(ORG, SEDE, OFERTA_SESION, 7L, 31L, null, Instant.now(),
				Instant.now().plusSeconds(60), 9L, Instant.now(), null, null);
		nuevo.fijarPractica(practicaDeSede(OFERTA_SESION, PRACTICA_SESION).practicaId());

		assertThat(nuevo.getPracticaId()).isEqualTo(PRACTICA_SESION);
	}

	@Test
	void cambiar_practica_cambia_oferta_y_practica_juntas() {
		service.cambiar(actor, SEDE, TURNO, OFERTA_SESION, 0L);

		assertThat(turno.getOfertaId()).isEqualTo(OFERTA_SESION);
		assertThat(turno.getPracticaId()).isEqualTo(PRACTICA_SESION);
		ArgumentCaptor<TurnoEvento> evento = ArgumentCaptor.forClass(TurnoEvento.class);
		verify(eventos).registrar(evento.capture());
		assertThat(evento.getValue().getTipo()).isEqualTo(TipoEventoTurno.PRACTICA_CAMBIADA);
	}

	@Test
	void cambiar_practica_de_un_turno_cobrado_es_409() {
		given(prepagos.prepagosDe(anyLong(), any())).willReturn(Map.of(TURNO,
				new PrepagoDeTurnoProbe.PrepagoDeTurno(TURNO, 9L, java.math.BigDecimal.TEN, java.math.BigDecimal.TEN, "ARS")));

		assertThatThrownBy(() -> service.cambiar(actor, SEDE, TURNO, OFERTA_SESION, 0L))
				.isInstanceOf(TurnoConAtencionCerradaException.class)
				.hasMessageContaining("ya se cobro");
		assertThat(turno.getPracticaId()).isEqualTo(PRACTICA_EVAL);
		verify(turnos, never()).saveAndFlush(any());
	}

	@Test
	void cambiar_practica_con_sesion_cerrada_es_409() {
		given(atenciones.atencionesDe(anyLong(), any()))
				.willReturn(Map.of(TURNO, new AtencionProbe.AtencionDeTurno(70L, true)));

		assertThatThrownBy(() -> service.cambiar(actor, SEDE, TURNO, OFERTA_SESION, 0L))
				.isInstanceOf(TurnoConAtencionCerradaException.class);
		assertThat(turno.getPracticaId()).isEqualTo(PRACTICA_EVAL);
		verify(turnos, never()).saveAndFlush(any());
	}

	@Test
	void cambiar_a_una_oferta_de_otra_sede_es_400() {
		given(ofertas.find(ORG, SEDE, 99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.cambiar(actor, SEDE, TURNO, 99L, 0L))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(turno.getOfertaId()).isEqualTo(OFERTA_EVAL);
	}

	private static OfertaSnapshot practicaDeSede(long ofertaId, long practicaId) {
		return new OfertaSnapshot(ofertaId, ORG, SEDE, null, "Practica", 45, 1, false, true, false, false, true,
				LocalDate.now().minusYears(1), null, true, practicaId);
	}
}
