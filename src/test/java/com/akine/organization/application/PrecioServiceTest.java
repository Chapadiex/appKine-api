package com.akine.organization.application;

import com.akine.organization.application.PrecioService.CargaDePrecios;
import com.akine.organization.application.PrecioService.CargaDePrecios.EscalonNuevo;
import com.akine.organization.application.PrecioService.CargaDePrecios.PrecioNuevo;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.Plan;
import com.akine.organization.domain.port.PlanRepositoryPort;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PrecioServiceTest {

	private final PrecioRepositoryPort precios = mock(PrecioRepositoryPort.class);
	private final PlanRepositoryPort planes = mock(PlanRepositoryPort.class);
	private final PrecioService service = new PrecioService(precios, planes, mock(CotizadorDeSuscripcion.class),
			mock(ContratacionService.class), mock(AuditTrail.class));

	private void planesOfrecidos(String... codigos) {
		List<Plan> lista = new ArrayList<>();
		for (String c : codigos) {
			Plan plan = mock(Plan.class);
			when(plan.getCode()).thenReturn(c);
			when(plan.isOfrecido()).thenReturn(true);
			lista.add(plan);
		}
		when(planes.findAllByActiveTrueOrderByCodeAsc()).thenReturn(lista);
	}

	private static PrecioNuevo precio(ConceptoDePrecio concepto, String codigo) {
		return new PrecioNuevo(concepto, codigo, new BigDecimal("1000.00"));
	}

	private static CargaDePrecios carga(Instant desde, PrecioNuevo... precios) {
		return new CargaDePrecios(List.of(precios), List.of(new EscalonNuevo(3, new BigDecimal("5"))), desde);
	}

	@Test
	void tandaCompleta_seInserta() {
		planesOfrecidos("BASE");

		service.cargar(carga(null, precio(ConceptoDePrecio.PLAN, "BASE"),
				precio(ConceptoDePrecio.SEGUNDO_SERVICIO, null), precio(ConceptoDePrecio.ADICIONAL, "IA")), 1L);

		verify(precios).bloquearCargas();
		verify(precios).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void incompleteBatch400() {
		planesOfrecidos("BASE", "CRECIMIENTO");

		assertThatThrownBy(() -> service.cargar(carga(null, precio(ConceptoDePrecio.PLAN, "BASE"),
				precio(ConceptoDePrecio.SEGUNDO_SERVICIO, null), precio(ConceptoDePrecio.ADICIONAL, "IA")), 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("CRECIMIENTO");
		verify(precios, never()).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void unknownPlanCode400() {
		planesOfrecidos("BASE");

		assertThatThrownBy(() -> service.cargar(carga(null, precio(ConceptoDePrecio.PLAN, "BASE"),
				precio(ConceptoDePrecio.PLAN, "BSAE"),
				precio(ConceptoDePrecio.SEGUNDO_SERVICIO, null), precio(ConceptoDePrecio.ADICIONAL, "IA")), 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("BSAE");
		verify(precios, never()).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void retroactiveVigencia400() {
		planesOfrecidos("BASE");
		Instant ayer = Instant.now().minus(1, ChronoUnit.DAYS);

		assertThatThrownBy(() -> service.cargar(carga(ayer, precio(ConceptoDePrecio.PLAN, "BASE"),
				precio(ConceptoDePrecio.SEGUNDO_SERVICIO, null), precio(ConceptoDePrecio.ADICIONAL, "IA")), 1L))
				.isInstanceOf(IllegalArgumentException.class);
		verify(precios, never()).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void vigenciaYaCargada_400() {
		planesOfrecidos("BASE");
		when(precios.existeVigenteDesde(any())).thenReturn(true);

		assertThatThrownBy(() -> service.cargar(carga(null, precio(ConceptoDePrecio.PLAN, "BASE"),
				precio(ConceptoDePrecio.SEGUNDO_SERVICIO, null), precio(ConceptoDePrecio.ADICIONAL, "IA")), 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("vigencia");
	}
}
