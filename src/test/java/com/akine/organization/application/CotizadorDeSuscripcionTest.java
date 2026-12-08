package com.akine.organization.application;

import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.exception.PrecioNoDefinidoException;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** La matriz de precios en dolares del 28/11/2026 (spec §16) y el cobro en pesos al tipo de cambio. */
class CotizadorDeSuscripcionTest {

	private static final Instant AHORA = Instant.parse("2026-12-01T12:00:00Z");

	private final PrecioRepositoryPort repo = mock(PrecioRepositoryPort.class);
	private final CotizadorDeSuscripcion cotizador = new CotizadorDeSuscripcion(repo);

	/** La matriz del usuario: Inicial / Consultorio / Centro x Actividades / Kinesiologia / Ambos, IA +15. */
	private void matriz(String tipoDeCambio, int[][] escalones) {
		List<Precio> precios = new ArrayList<>();
		plan(precios, "BASE", "10", "15", "20");
		plan(precios, "CRECIMIENTO", "30", "50", "65");
		plan(precios, "RED", "60", "100", "120");
		precios.add(new Precio(ConceptoDePrecio.ADICIONAL, "IA", null, new BigDecimal("15.00"), AHORA));
		precios.add(new Precio(ConceptoDePrecio.ADICIONAL, "IA_PROPIA", null, new BigDecimal("5.00"), AHORA));
		List<DescuentoPorMeses> tramos = new ArrayList<>();
		for (int[] e : escalones) {
			tramos.add(new DescuentoPorMeses(e[0], BigDecimal.valueOf(e[1]), AHORA));
		}
		when(repo.preciosVigentes(any())).thenReturn(precios);
		when(repo.escalonesVigentes(any())).thenReturn(tramos);
		when(repo.tipoDeCambioVigente(any())).thenReturn(tipoDeCambio == null ? Optional.empty()
				: Optional.of(new TipoDeCambio(new BigDecimal(tipoDeCambio), AHORA, 1L)));
	}

	private static void plan(List<Precio> precios, String plan, String actividades, String kinesiologia,
			String ambos) {
		precios.add(new Precio(ConceptoDePrecio.PLAN, plan, CombinacionDeServicios.ACTIVIDADES,
				new BigDecimal(actividades), AHORA));
		precios.add(new Precio(ConceptoDePrecio.PLAN, plan, CombinacionDeServicios.KINESIOLOGIA,
				new BigDecimal(kinesiologia), AHORA));
		precios.add(new Precio(ConceptoDePrecio.PLAN, plan, CombinacionDeServicios.AMBOS,
				new BigDecimal(ambos), AHORA));
	}

	private Cotizacion cotizar(String plan, Set<Servicio> servicios, Set<Adicional> adicionales, int meses) {
		return cotizador.cotizar(plan, servicios, adicionales, meses, AHORA);
	}

	private static void igual(BigDecimal real, String esperado) {
		assertThat(real).isEqualByComparingTo(esperado);
	}

	@Test
	void consultorioAmbosConIa_doceMeses_conEscalones() {
		matriz("1200", new int[][] {{3, 5}, {6, 10}, {12, 15}});

		Cotizacion c = cotizar("CRECIMIENTO", EnumSet.allOf(Servicio.class), EnumSet.of(Adicional.IA), 12);

		igual(c.mensualUsd(), "80.00");
		igual(c.subtotalUsd(), "960.00");
		igual(c.porcentajeDescuento(), "15");
		igual(c.descuentoUsd(), "144.00");
		igual(c.totalUsd(), "816.00");
		igual(c.arsPorUsd(), "1200");
		assertThat(c.totalArs().toPlainString()).isEqualTo("979200.00");
		assertThat(c.tipoDeCambioDesde()).isEqualTo(AHORA);
		assertThat(c.desglose()).extracting(LineaDeCotizacion::concepto, LineaDeCotizacion::servicios)
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple(ConceptoDePrecio.PLAN, CombinacionDeServicios.AMBOS),
						org.assertj.core.groups.Tuple.tuple(ConceptoDePrecio.ADICIONAL, null));
	}

	@Test
	void inicialActividades_unMes_sinEscalones_tipoDeCambioConCentavos() {
		matriz("1234.56", new int[][] {});

		Cotizacion c = cotizar("BASE", EnumSet.of(Servicio.ACTIVIDADES), EnumSet.noneOf(Adicional.class), 1);

		igual(c.mensualUsd(), "10.00");
		igual(c.totalUsd(), "10.00");
		igual(c.porcentajeDescuento(), "0");
		assertThat(c.totalArs().toPlainString()).isEqualTo("12345.60");
		assertThat(c.desglose()).singleElement()
				.extracting(LineaDeCotizacion::servicios).isEqualTo(CombinacionDeServicios.ACTIVIDADES);
	}

	@Test
	void kinesiologiaSola_tomaSuColumna_ySieteMesesTomaElEscalonDeSeis() {
		matriz("1000", new int[][] {{3, 5}, {6, 10}, {12, 15}});

		Cotizacion c = cotizar("RED", EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.noneOf(Adicional.class), 7);

		igual(c.mensualUsd(), "100.00");
		igual(c.porcentajeDescuento(), "10");
		igual(c.totalUsd(), "630.00");
		igual(c.totalArs(), "630000.00");
	}

	@Test
	void redondeoHalfUp_enDolaresYEnPesos() {
		matriz("1234.57", new int[][] {{3, 5}});
		when(repo.preciosVigentes(any())).thenReturn(List.of(new Precio(ConceptoDePrecio.PLAN, "BASE",
				CombinacionDeServicios.KINESIOLOGIA, new BigDecimal("33.33"), AHORA)));

		Cotizacion c = cotizar("BASE", EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.noneOf(Adicional.class), 3);

		// 99.99 x 0.95 = 94.9905 -> 94.99; 94.99 x 1234.57 = 117271.8043 -> 117271.80
		assertThat(c.totalUsd().toPlainString()).isEqualTo("94.99");
		assertThat(c.descuentoUsd().toPlainString()).isEqualTo("5.00");
		assertThat(c.subtotalUsd().subtract(c.descuentoUsd())).isEqualByComparingTo(c.totalUsd());
		assertThat(c.totalArs().toPlainString()).isEqualTo("117271.80");
	}

	@Test
	void sinTipoDeCambio_lanzaPrecioNoDefinido() {
		matriz(null, new int[][] {});

		assertThatThrownBy(() -> cotizar("BASE", EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.noneOf(Adicional.class), 1))
				.isInstanceOfSatisfying(PrecioNoDefinidoException.class,
						e -> assertThat(e.faltaTipoDeCambio()).isTrue());
	}

	@Test
	void faltaElPrecioDeLaCombinacion_lanzaPrecioNoDefinido() {
		matriz("1200", new int[][] {});
		when(repo.preciosVigentes(any())).thenReturn(List.of(new Precio(ConceptoDePrecio.PLAN, "BASE",
				CombinacionDeServicios.KINESIOLOGIA, new BigDecimal("15.00"), AHORA)));

		assertThatThrownBy(() -> cotizar("BASE", EnumSet.allOf(Servicio.class), EnumSet.noneOf(Adicional.class), 1))
				.isInstanceOfSatisfying(PrecioNoDefinidoException.class, e -> {
					assertThat(e.faltaTipoDeCambio()).isFalse();
					assertThat(e.getConcepto()).isEqualTo(ConceptoDePrecio.PLAN);
					assertThat(e.getCodigo()).isEqualTo("BASE");
					assertThat(e.getServicios()).isEqualTo(CombinacionDeServicios.AMBOS);
				});
	}

	@Test
	void faltaPrecioDeIa_lanzaPrecioNoDefinido() {
		matriz("1200", new int[][] {});
		when(repo.preciosVigentes(any())).thenReturn(List.of(new Precio(ConceptoDePrecio.PLAN, "BASE",
				CombinacionDeServicios.KINESIOLOGIA, new BigDecimal("15.00"), AHORA)));

		assertThatThrownBy(() -> cotizar("BASE", EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.of(Adicional.IA), 1))
				.isInstanceOfSatisfying(PrecioNoDefinidoException.class, e -> {
					assertThat(e.getConcepto()).isEqualTo(ConceptoDePrecio.ADICIONAL);
					assertThat(e.getCodigo()).isEqualTo("IA");
					assertThat(e.getServicios()).isNull();
				});
	}

	@Test
	void suma_el_adicional_de_la_ia_con_key_propia() {
		matriz("1000", new int[][] {});

		Cotizacion c = cotizar("CRECIMIENTO", EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.of(Adicional.IA_PROPIA), 1);

		igual(c.mensualUsd(), "55.00");
	}

	@Test
	void la_ia_integrada_y_la_propia_juntas_son_excluyentes() {
		matriz("1000", new int[][] {});

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> cotizar("BASE", EnumSet.of(Servicio.KINESIOLOGIA),
				EnumSet.of(Adicional.IA, Adicional.IA_PROPIA), 1))
				.isInstanceOf(com.akine.organization.spi.NivelesDeIaExcluyentesException.class);
	}
}
