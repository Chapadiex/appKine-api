package com.akine.clinical.application;

import com.akine.clinical.domain.Diagnostico;
import com.akine.clinical.domain.port.ClinicalRepositoryPorts.DiagnosticoRepositoryPort;
import com.akine.organization.spi.PermissionGuard;
import com.akine.platform.spi.audit.AuditTrail;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El catalogo de diagnosticos: lo que se ofrece, el alta que no duplica y el alta concurrente. */
class DiagnosticoServiceTest {

	private static final OperatingActor ACTOR = new OperatingActor(7L, false, 3L, 11L);

	private final DiagnosticoRepositoryPort diagnosticos = mock(DiagnosticoRepositoryPort.class);
	private final PermissionGuard permissionGuard = mock(PermissionGuard.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private final DiagnosticoService service = new DiagnosticoService(diagnosticos, permissionGuard, auditTrail);

	@Test
	void ofrece_los_globales_y_los_del_centro() {
		when(diagnosticos.visibles(3L)).thenReturn(List.of(conId(new Diagnostico(null, "Lumbalgia"), 1L),
				conId(new Diagnostico(3L, "Tendinopatia del corredor"), 2L)));

		assertThat(service.visibles(ACTOR))
				.extracting(DiagnosticoService.DiagnosticoView::nombre, DiagnosticoService.DiagnosticoView::propia)
				.containsExactly(org.assertj.core.groups.Tuple.tuple("Lumbalgia", false),
						org.assertj.core.groups.Tuple.tuple("Tendinopatia del corredor", true));
	}

	@Test
	void un_nombre_que_ya_existe_sin_tildes_ni_mayusculas_devuelve_el_existente() {
		Diagnostico existente = conId(new Diagnostico(null, "Lumbalgia"), 1L);
		when(diagnosticos.buscarVisiblePorNormalizado(3L, "lumbalgia")).thenReturn(Optional.of(existente));

		DiagnosticoService.Alta alta = service.agregar(ACTOR, "  LUMBÁLGIA ");

		assertThat(alta.creada()).isFalse();
		assertThat(alta.diagnostico().nombre()).isEqualTo("Lumbalgia");
		verify(diagnosticos, never()).saveAndFlush(any());
		verify(auditTrail, never()).record(any());
	}

	@Test
	void un_nombre_nuevo_se_guarda_del_centro_y_se_audita() {
		when(diagnosticos.buscarVisiblePorNormalizado(eq(3L), any())).thenReturn(Optional.empty());
		when(diagnosticos.saveAndFlush(any())).thenAnswer(invocacion -> conId(invocacion.getArgument(0), 9L));

		DiagnosticoService.Alta alta = service.agregar(ACTOR, "Tendinopatia   del corredor");

		assertThat(alta.creada()).isTrue();
		assertThat(alta.diagnostico().nombre()).isEqualTo("Tendinopatia del corredor");
		assertThat(alta.diagnostico().propia()).isTrue();
		verify(permissionGuard).requirePermission(any());
		verify(auditTrail).record(any());
	}

	@Test
	void dos_altas_iguales_a_la_vez_la_perdedora_es_conflicto() {
		when(diagnosticos.buscarVisiblePorNormalizado(eq(3L), any())).thenReturn(Optional.empty());
		when(diagnosticos.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_diagnostico_nombre"));

		assertThatThrownBy(() -> service.agregar(ACTOR, "Lumbalgia"))
				.isInstanceOf(OptimisticLockingFailureException.class);
	}

	@Test
	void sin_contexto_no_lee_ni_agrega() {
		OperatingActor sinContexto = new OperatingActor(7L, false, null, null);

		assertThatThrownBy(() -> service.visibles(sinContexto)).isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> service.agregar(sinContexto, "Lumbalgia")).isInstanceOf(AccessDeniedException.class);
	}

	/** Sin JPA el id queda en null: se lo pone a mano, como lo haria la base. */
	private static Diagnostico conId(Diagnostico diagnostico, long id) {
		ReflectionTestUtils.setField(diagnostico, "id", id);
		return diagnostico;
	}

	@Test
	void un_nombre_vacio_o_demasiado_largo_no_es_un_diagnostico() {
		assertThatThrownBy(() -> new Diagnostico(3L, "   ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Diagnostico(3L, "x".repeat(201))).isInstanceOf(IllegalArgumentException.class);
	}
}
