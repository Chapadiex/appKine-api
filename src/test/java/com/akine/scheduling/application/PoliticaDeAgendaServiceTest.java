package com.akine.scheduling.application;

import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionDecision;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.scheduling.domain.PermissionCodes;
import com.akine.scheduling.domain.PoliticaDeAgenda;
import com.akine.scheduling.domain.exception.ConsultorioNoAccesibleException;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.PoliticaDeAgendaRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Politica de agenda de la sede (RQ-CAL-04): quien la cambia, con que version, y que queda auditado.
 */
class PoliticaDeAgendaServiceTest {

	private static final long ORG_ID = 10L;
	private static final long SEDE_ID = 20L;

	private final PoliticaDeAgendaRepositoryPort politicas = mock(PoliticaDeAgendaRepositoryPort.class);
	private final ConsultorioDirectory consultorios = mock(ConsultorioDirectory.class);
	private final SoporteEnAgenda soporte = mock(SoporteEnAgenda.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private final PoliticaDeAgendaService service =
			new PoliticaDeAgendaService(politicas, consultorios, soporte, auditTrail);
	private final OperatingActor actor = new OperatingActor(40L, false, ORG_ID, SEDE_ID);

	@BeforeEach
	void sedeDelTenant() {
		given(consultorios.find(ORG_ID, SEDE_ID)).willReturn(Optional.of(mock(ConsultorioSnapshot.class)));
		given(soporte.exigir(actor, PermissionCodes.AGENDA_HORARIO, ORG_ID, SEDE_ID))
				.willReturn(PermissionDecision.concedida("CONSULTORIO", false));
		given(politicas.guardar(any())).willAnswer(invocacion -> invocacion.getArgument(0));
	}

	@Test
	@DisplayName("una sede que nunca la guardo no tiene tope y esta en version 0")
	void sin_fila() {
		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.empty());

		var vista = service.ver(actor, SEDE_ID);

		assertThat(vista.maxSobreturnosPorFranja()).isNull();
		assertThat(vista.version()).isZero();
		verify(soporte).exigir(actor, PermissionCodes.TURNO_READ, ORG_ID, SEDE_ID);
	}

	@Test
	@DisplayName("el primer guardado crea la fila y deja el cambio en la auditoria")
	void primer_guardado() {
		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.empty());

		var vista = service.cambiar(actor, SEDE_ID, 2, 0);

		assertThat(vista.maxSobreturnosPorFranja()).isEqualTo(2);
		assertThat(vista.version()).isEqualTo(1);
		ArgumentCaptor<AuditEntry> auditoria = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(auditoria.capture());
		assertThat(auditoria.getValue().eventType()).isEqualTo("POLITICA_DE_AGENDA_CAMBIADA");
		assertThat(auditoria.getValue().previousState()).isEqualTo("SIN_TOPE");
		assertThat(auditoria.getValue().newState()).isEqualTo("2");
	}

	@Test
	@DisplayName("sobre una fila existente cambia el tope; null vuelve a 'sin tope'")
	void cambio_sobre_existente() {
		PoliticaDeAgenda existente = new PoliticaDeAgenda(ORG_ID, SEDE_ID, 2, 40L, Instant.now());
		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.of(existente));

		var vista = service.cambiar(actor, SEDE_ID, null, 1);

		assertThat(vista.maxSobreturnosPorFranja()).isNull();
		assertThat(existente.getMaxSobreturnosPorFranja()).isNull();
	}

	@Test
	@DisplayName("version vieja, alcance propio, tope fuera de rango y sede ajena no guardan nada")
	void rechazos() {
		given(politicas.findDeLaSede(ORG_ID, SEDE_ID)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.cambiar(actor, SEDE_ID, 2, 5))
				.isInstanceOf(OptimisticLockingFailureException.class);
		assertThatThrownBy(() -> service.cambiar(actor, SEDE_ID, 21, 0))
				.isInstanceOf(IllegalArgumentException.class);

		given(soporte.exigir(actor, PermissionCodes.AGENDA_HORARIO, ORG_ID, SEDE_ID))
				.willReturn(PermissionDecision.concedida(PermissionDecision.ALCANCE_ACTIVIDAD_PROPIA, false));
		assertThatThrownBy(() -> service.cambiar(actor, SEDE_ID, 2, 0))
				.isInstanceOf(AccessDeniedException.class);

		given(consultorios.find(ORG_ID, 99L)).willReturn(Optional.empty());
		assertThatThrownBy(() -> service.ver(actor, 99L)).isInstanceOf(ConsultorioNoAccesibleException.class);
		assertThatThrownBy(() -> service.ver(new OperatingActor(40L, false, null, null), SEDE_ID))
				.isInstanceOf(AccessDeniedException.class);

		verify(politicas, never()).guardar(any());
		verify(auditTrail, never()).record(any());
	}
}
