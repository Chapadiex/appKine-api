package com.akine.organization.application;

import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.port.AjustesDeContratacionPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AjustesDeContratacionServiceTest {

	private static final Set<Servicio> KINE = EnumSet.of(Servicio.KINESIOLOGIA);
	private static final Set<Adicional> NINGUNO = EnumSet.noneOf(Adicional.class);

	private final ContratacionService contratacion = mock(ContratacionService.class);
	private final PlanCatalogService planes = mock(PlanCatalogService.class);
	private final AjustesDeContratacionPort ajustes = mock(AjustesDeContratacionPort.class);
	private final AjustesDeContratacionService servicio = new AjustesDeContratacionService(
			contratacion, planes, ajustes, mock(PlatformTransactionManager.class));

	@Test
	@DisplayName("Con fecha futura el cambio queda programado y la contratacion no se toca")
	void con_fecha_futura_programa() {
		given(contratacion.ver(7L)).willReturn(vista("BASE", "Inicial", 3));
		Instant rige = Instant.now().plus(10, ChronoUnit.DAYS);

		servicio.cambiar(7L, "CRECIMIENTO", KINE, NINGUNO, false, 3, rige, new BigDecimal("12.5"), 1L);

		verify(ajustes).programar(eq(7L), eq("CRECIMIENTO"), eq(KINE), eq(NINGUNO), eq(rige),
				eq(new BigDecimal("12.50")), eq(1L), any());
		verify(contratacion, never()).cambiar(anyLong(), anyString(), any(), any(), any(Boolean.class),
				anyLong(), any());
	}

	@Test
	@DisplayName("Programar con la version vieja da 409 y no guarda nada")
	void programar_con_version_vieja() {
		given(contratacion.ver(7L)).willReturn(vista("BASE", "Inicial", 4));

		assertThatThrownBy(() -> servicio.cambiar(7L, "CRECIMIENTO", KINE, NINGUNO, false, 3,
				Instant.now().plus(1, ChronoUnit.DAYS), null, 1L))
				.isInstanceOf(OptimisticLockingFailureException.class);
		verify(ajustes, never()).programar(anyLong(), any(), any(), any(), any(), any(), anyLong(), any());
	}

	@Test
	@DisplayName("Sin fecha el cambio rige ya, cancela el programado y deja el costo como cargo pendiente")
	void sin_fecha_aplica_y_carga_el_costo() {
		given(contratacion.ver(7L)).willReturn(vista("BASE", "Inicial", 3));
		given(contratacion.cambiar(7L, "CRECIMIENTO", KINE, NINGUNO, false, 3L, 1L))
				.willReturn(vista("CRECIMIENTO", "Consultorio", 4));

		servicio.cambiar(7L, "CRECIMIENTO", KINE, NINGUNO, false, 3, null, new BigDecimal("20"), 1L);

		verify(ajustes).cancelarPendiente(eq(7L), any());
		verify(ajustes).registrarCargo(eq(7L), eq("Cambio de contratación: Inicial → Consultorio"),
				eq(new BigDecimal("20.00")), eq(1L), any());
	}

	@Test
	@DisplayName("Sin costo no hay cargo")
	void sin_costo_no_hay_cargo() {
		given(contratacion.ver(7L)).willReturn(vista("BASE", "Inicial", 3));
		given(contratacion.cambiar(7L, "BASE", KINE, NINGUNO, false, 3L, 1L)).willReturn(vista("BASE", "Inicial", 4));

		servicio.cambiar(7L, "BASE", KINE, NINGUNO, false, 3, null, BigDecimal.ZERO, 1L);

		verify(ajustes, never()).registrarCargo(anyLong(), any(), any(), anyLong(), any());
		assertThat(AjustesDeContratacionService.concepto(vista("BASE", "Inicial", 1), vista("BASE", "Inicial", 2)))
				.isEqualTo("Cambio de contratación");
	}

	private static ContratacionView vista(String plan, String nombre, long version) {
		return new ContratacionView(7L, plan, nombre, 1, 2, KINE, NINGUNO, SubscriptionStatus.ACTIVA, null, false,
				true, false, version, null, null, null, Set.of(), 20, ContratacionView.SIN_DEBITO);
	}
}
