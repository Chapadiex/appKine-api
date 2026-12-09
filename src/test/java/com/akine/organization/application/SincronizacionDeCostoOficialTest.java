package com.akine.organization.application;

import com.akine.organization.domain.port.IaConsumoRepositoryPort;
import com.akine.organization.domain.port.IaTareaLockPort;
import com.akine.organization.domain.port.IaWorkspaceRepositoryPort;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic.CostoDiarioDeWorkspace;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** La sincronizacion del costo oficial, con la Admin API simulada: nunca se llama a Anthropic. */
class SincronizacionDeCostoOficialTest {

	private static final Instant AHORA = Instant.parse("2026-12-07T12:00:00Z");
	private final AdminDeAnthropic admin = mock(AdminDeAnthropic.class);
	private final IaWorkspaceRepositoryPort workspaces = mock(IaWorkspaceRepositoryPort.class);
	private final IaConsumoRepositoryPort consumo = mock(IaConsumoRepositoryPort.class);
	private final IaTareaLockPort lock = mock(IaTareaLockPort.class);
	private final SincronizacionDeCostoOficial sync = new SincronizacionDeCostoOficial(admin, workspaces, consumo, lock,
			Clock.fixed(AHORA, ZoneOffset.UTC));

	@Test
	void sin_admin_key_no_corre_ni_toma_el_lock() {
		when(admin.configurada()).thenReturn(false);

		assertThat(sync.sincronizar()).isZero();

		verifyNoInteractions(lock, consumo);
		verify(admin, never()).costoPorWorkspace(any(), any());
	}

	@Test
	void guarda_el_costo_de_cada_workspace_registrado_en_su_centro_y_descarta_los_ajenos() {
		when(admin.configurada()).thenReturn(true);
		when(lock.tomar(eq("ia-costo-oficial"), any(), eq(AHORA), any())).thenReturn(true);
		when(workspaces.centrosPorWorkspace()).thenReturn(Map.of("wrkspc_a", 7L));
		LocalDate dia = LocalDate.of(2026, 12, 5);
		when(admin.costoPorWorkspace(LocalDate.of(2026, 11, 7), LocalDate.of(2026, 12, 8))).thenReturn(List.of(
				new CostoDiarioDeWorkspace("wrkspc_a", dia, new BigDecimal("1.5")),
				new CostoDiarioDeWorkspace("wrkspc_ajeno", dia, new BigDecimal("9"))));

		assertThat(sync.sincronizar()).isEqualTo(1);

		verify(consumo).guardarOficial(7L, dia, new BigDecimal("1.5"), AHORA);
		verify(consumo, never()).guardarOficial(eq(0L), any(), any(), any());
		verify(lock).soltar(eq("ia-costo-oficial"), any());
	}

	@Test
	void si_otro_nodo_tiene_el_lock_no_llama_a_anthropic() {
		when(admin.configurada()).thenReturn(true);
		when(lock.tomar(any(), any(), any(), any())).thenReturn(false);

		assertThat(sync.sincronizar()).isZero();

		verify(admin, never()).costoPorWorkspace(any(), any());
		verify(lock, never()).soltar(any(), any());
	}

	@Test
	void si_anthropic_falla_no_lanza_no_guarda_y_suelta_el_lock() {
		when(admin.configurada()).thenReturn(true);
		when(lock.tomar(any(), any(), any(), any())).thenReturn(true);
		when(admin.costoPorWorkspace(any(), any())).thenThrow(
				new AdminDeAnthropicException(AdminDeAnthropicException.Motivo.SIN_RESPUESTA, "sin respuesta"));

		assertThat(sync.sincronizar()).isZero();

		verify(consumo, never()).guardarOficial(anyLong(), any(), any(), any());
		verify(lock).soltar(any(), any());
	}
}
