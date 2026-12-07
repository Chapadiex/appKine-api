package com.akine.organization.application;

import com.akine.organization.application.PrecioService.CargaDePrecios;
import com.akine.organization.application.PrecioService.CargaDePrecios.EscalonNuevo;
import com.akine.organization.application.PrecioService.CargaDePrecios.PrecioNuevo;
import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.Plan;
import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.port.PlanRepositoryPort;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Carga de la tanda de precios en dolares (plan x combinacion de servicios + IA) y del tipo de cambio. */
class PrecioServiceTest {

	private final PrecioRepositoryPort precios = mock(PrecioRepositoryPort.class);
	private final PlanRepositoryPort planes = mock(PlanRepositoryPort.class);
	private final PrecioService service = new PrecioService(precios, planes, mock(CotizadorDeSuscripcion.class),
			mock(ContratacionService.class), mock(AuditTrail.class));
	private final TipoDeCambioService tiposDeCambio = new TipoDeCambioService(precios, mock(AuditTrail.class));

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

	private static PrecioNuevo plan(String codigo, CombinacionDeServicios servicios) {
		return new PrecioNuevo(ConceptoDePrecio.PLAN, codigo, servicios, new BigDecimal("20.00"));
	}

	private static PrecioNuevo ia() {
		return new PrecioNuevo(ConceptoDePrecio.ADICIONAL, "IA", null, new BigDecimal("15.00"));
	}

	/** Las tres combinaciones de cada plan y la IA. */
	private static List<PrecioNuevo> completa(String... codigos) {
		List<PrecioNuevo> lista = new ArrayList<>();
		for (String c : codigos) {
			for (CombinacionDeServicios s : CombinacionDeServicios.values()) {
				lista.add(plan(c, s));
			}
		}
		lista.add(ia());
		return lista;
	}

	private static CargaDePrecios carga(Instant desde, List<PrecioNuevo> precios) {
		return new CargaDePrecios(precios, List.of(new EscalonNuevo(3, new BigDecimal("5"))), desde);
	}

	@Test
	void tandaCompleta_nueveMasIa_seInserta() {
		planesOfrecidos("BASE", "CRECIMIENTO", "RED");

		PrecioService.PreciosVigentes cargados = service.cargar(carga(null, completa("BASE", "CRECIMIENTO", "RED")), 1L);

		assertThat(cargados.precios()).hasSize(10);
		verify(precios).bloquearCargas();
		verify(precios).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void faltaUnaCombinacion_400ConLoQueFalta() {
		planesOfrecidos("BASE", "CRECIMIENTO");
		List<PrecioNuevo> sinUna = new ArrayList<>(completa("BASE", "CRECIMIENTO"));
		sinUna.removeIf(p -> "CRECIMIENTO".equals(p.codigo()) && p.servicios() == CombinacionDeServicios.AMBOS);

		assertThatThrownBy(() -> service.cargar(carga(null, sinUna), 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("PLAN CRECIMIENTO AMBOS");
		verify(precios, never()).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void planDesconocido_400() {
		planesOfrecidos("BASE");
		List<PrecioNuevo> conIntruso = new ArrayList<>(completa("BASE"));
		conIntruso.add(plan("BSAE", CombinacionDeServicios.AMBOS));

		assertThatThrownBy(() -> service.cargar(carga(null, conIntruso), 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("BSAE");
		verify(precios, never()).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void vigenciaRetroactiva_400() {
		planesOfrecidos("BASE");
		Instant ayer = Instant.now().minus(1, ChronoUnit.DAYS);

		assertThatThrownBy(() -> service.cargar(carga(ayer, completa("BASE")), 1L))
				.isInstanceOf(IllegalArgumentException.class);
		verify(precios, never()).insertarTanda(any(), any(), anyLong());
	}

	/** Plan e IA por 12 meses al tipo de cambio maximo tienen que entrar en el NUMERIC(12,2) del total en pesos. */
	@Test
	void precioPorEncimaDelTope_400() {
		planesOfrecidos("BASE");
		List<PrecioNuevo> conEnorme = new ArrayList<>(completa("BASE"));
		conEnorme.set(0, new PrecioNuevo(ConceptoDePrecio.PLAN, "BASE", CombinacionDeServicios.ACTIVIDADES,
				PrecioService.MONTO_MAXIMO.add(new BigDecimal("0.01"))));

		assertThatThrownBy(() -> service.cargar(carga(null, conEnorme), 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("4000.00");
		assertThat(PrecioService.MONTO_MAXIMO.multiply(BigDecimal.valueOf(2 * 12))
				.multiply(TipoDeCambioService.ARS_POR_USD_MAXIMO))
				.isLessThanOrEqualTo(new BigDecimal("9999999999.99"));
	}

	/** Cada dato invalido de la tanda es 400 con su mensaje, y nada llega a la base. */
	@Test
	void datosInvalidos_400() {
		planesOfrecidos("BASE");
		PrecioNuevo base = plan("BASE", CombinacionDeServicios.KINESIOLOGIA);
		List<EscalonNuevo> escalones = List.of(new EscalonNuevo(3, BigDecimal.ONE));

		rechaza(new CargaDePrecios(List.of(), escalones, null), "Falta cargar los precios");
		rechaza(carga(null, List.of(new PrecioNuevo(null, null, null, BigDecimal.TEN))), "Falta el concepto");
		rechaza(carga(null, List.of(base, base, ia())), "repetido");
		rechaza(carga(null, List.of(plan(null, CombinacionDeServicios.AMBOS), ia())), "codigo del plan");
		rechaza(carga(null, List.of(plan("BASE", null), ia())), "combinacion de servicios");
		rechaza(carga(null, List.of(base, new PrecioNuevo(ConceptoDePrecio.ADICIONAL, "OTRO", null, BigDecimal.TEN))),
				"Adicional desconocido");
		rechaza(carga(null, List.of(base, new PrecioNuevo(ConceptoDePrecio.ADICIONAL, "IA",
				CombinacionDeServicios.AMBOS, BigDecimal.TEN))), "no lleva servicios");
		rechaza(new CargaDePrecios(completa("BASE"), List.of(new EscalonNuevo(1, BigDecimal.ONE)), null),
				"entre 2 y 12");
		rechaza(new CargaDePrecios(completa("BASE"), List.of(new EscalonNuevo(3, new BigDecimal("51"))), null),
				"de 0 a 50");
		rechaza(new CargaDePrecios(completa("BASE"),
				List.of(new EscalonNuevo(3, BigDecimal.ONE), new EscalonNuevo(3, BigDecimal.TEN)), null), "repetido");
		verify(precios, never()).insertarTanda(any(), any(), anyLong());
	}

	@Test
	void sinEscalones_dejaUnEscalonEnCero() {
		planesOfrecidos("BASE");

		PrecioService.PreciosVigentes cargados = service.cargar(new CargaDePrecios(completa("BASE"), null, null), 1L);

		assertThat(cargados.escalones()).singleElement().satisfies(e -> {
			assertThat(e.mesesDesde()).isEqualTo(2);
			assertThat(e.porcentaje()).isZero();
		});
	}

	private void rechaza(CargaDePrecios carga, String mensaje) {
		assertThatThrownBy(() -> service.cargar(carga, 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining(mensaje);
	}

	@Test
	void vigenciaYaCargada_400() {
		planesOfrecidos("BASE");
		when(precios.existeVigenteDesde(any())).thenReturn(true);

		assertThatThrownBy(() -> service.cargar(carga(null, completa("BASE")), 1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("vigencia");
	}

	@Test
	void vigentes_traeElTipoDeCambio_oNuloSiNoHay() {
		when(precios.preciosVigentes(any())).thenReturn(List.of());
		when(precios.escalonesVigentes(any())).thenReturn(List.of());
		when(precios.tipoDeCambioVigente(any())).thenReturn(Optional.empty());

		assertThat(service.vigentes(Instant.now()).tipoDeCambio()).isNull();
	}

	// --- Tipo de cambio -----------------------------------------------------------------------------

	@Test
	void tipoDeCambio_seCargaConElLockYQuedaConDosDecimales() {
		TipoDeCambio cargado = tiposDeCambio.cargar(new BigDecimal("1200.5"), null, 7L);

		assertThat(cargado.arsPorUsd().toPlainString()).isEqualTo("1200.50");
		assertThat(cargado.cargadoPor()).isEqualTo(7L);
		verify(precios).bloquearCargasDeTipoDeCambio();
		verify(precios).insertarTipoDeCambio(any());
	}

	@Test
	void tipoDeCambio_invalido_retroactivo_oRepetido_400() {
		Instant ayer = Instant.now().minus(1, ChronoUnit.DAYS);

		assertThatThrownBy(() -> tiposDeCambio.cargar(BigDecimal.ZERO, null, 1L))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mayor a cero");
		assertThatThrownBy(() -> tiposDeCambio.cargar(new BigDecimal("100000.01"), null, 1L))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("100000.00");
		assertThatThrownBy(() -> tiposDeCambio.cargar(new BigDecimal("1200.001"), null, 1L))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos decimales");
		assertThatThrownBy(() -> tiposDeCambio.cargar(new BigDecimal("1200"), ayer, 1L))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retroactivo");
		when(precios.existeTipoDeCambioDesde(any())).thenReturn(true);
		assertThatThrownBy(() -> tiposDeCambio.cargar(new BigDecimal("1200"), null, 1L))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("vigencia");
		verify(precios, never()).insertarTipoDeCambio(any());
	}

	@Test
	void cotizacionDeInternet_igualALaVigente_noCargaNada() {
		TipoDeCambio vigente = new TipoDeCambio(new BigDecimal("1645.00"), Instant.now().minusSeconds(60), 7L);
		when(precios.tipoDeCambioVigente(any())).thenReturn(Optional.of(vigente));

		var resultado = tiposDeCambio.registrarCotizacion(cotizacion("1645"), null);

		assertThat(resultado.actualizado()).isFalse();
		assertThat(resultado.vigente()).isEqualTo(vigente);
		verify(precios).bloquearCargasDeTipoDeCambio();
		verify(precios, never()).insertarTipoDeCambio(any());
	}

	@Test
	void cotizacionDeInternet_distinta_cargaUnoAutomaticoSinCuenta() {
		when(precios.tipoDeCambioVigente(any()))
				.thenReturn(Optional.of(new TipoDeCambio(new BigDecimal("1200.00"), Instant.now().minusSeconds(60), 7L)));

		var resultado = tiposDeCambio.registrarCotizacion(cotizacion("1645.5"), null);

		assertThat(resultado.actualizado()).isTrue();
		assertThat(resultado.vigente().arsPorUsd().toPlainString()).isEqualTo("1645.50");
		assertThat(resultado.vigente().origen()).isEqualTo(TipoDeCambio.Origen.AUTOMATICO);
		assertThat(resultado.vigente().cargadoPor()).isNull();
		verify(precios).insertarTipoDeCambio(resultado.vigente());
	}

	@Test
	void cotizacionDeInternet_fueraDeRango_esFuenteNoDisponible() {
		assertThatThrownBy(() -> tiposDeCambio.registrarCotizacion(cotizacion("0"), null))
				.isInstanceOf(TipoDeCambioNoDisponibleException.class);
		verify(precios, never()).insertarTipoDeCambio(any());
	}

	private static FuenteDeTipoDeCambio.CotizacionPublicada cotizacion(String venta) {
		return new FuenteDeTipoDeCambio.CotizacionPublicada(new BigDecimal(venta), null, "prueba");
	}
}
