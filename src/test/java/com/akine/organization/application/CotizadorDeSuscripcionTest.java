package com.akine.organization.application;

import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CotizadorDeSuscripcionTest {

	private static final Instant AHORA = Instant.parse("2026-12-01T12:00:00Z");

	private final PrecioRepositoryPort repo = mock(PrecioRepositoryPort.class);
	private final CotizadorDeSuscripcion cotizador = new CotizadorDeSuscripcion(repo);

	private void precios(String plan, String segundo, String ia, int[][] escalones) {
		List<Precio> precios = new ArrayList<>();
		precios.add(new Precio(ConceptoDePrecio.PLAN, "BASE", new BigDecimal(plan), AHORA));
		if (segundo != null) {
			precios.add(new Precio(ConceptoDePrecio.SEGUNDO_SERVICIO, null, new BigDecimal(segundo), AHORA));
		}
		if (ia != null) {
			precios.add(new Precio(ConceptoDePrecio.ADICIONAL, "IA", new BigDecimal(ia), AHORA));
		}
		List<DescuentoPorMeses> tramos = new ArrayList<>();
		for (int[] e : escalones) {
			tramos.add(new DescuentoPorMeses(e[0], BigDecimal.valueOf(e[1]), AHORA));
		}
		when(repo.preciosVigentes(any())).thenReturn(precios);
		when(repo.escalonesVigentes(any())).thenReturn(tramos);
	}

	private Cotizacion cotizar(Set<Servicio> servicios, Set<Adicional> adicionales, int meses) {
		return cotizador.cotizar("BASE", servicios, adicionales, meses, AHORA);
	}

	private static void igual(BigDecimal real, String esperado) {
		assertThat(real).isEqualByComparingTo(esperado);
	}

	@Test
	void unServicioSinIa_unMes() {
		precios("30000.00", null, null, new int[][] {});

		Cotizacion c = cotizar(EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.noneOf(Adicional.class), 1);

		igual(c.total(), "30000.00");
		igual(c.mensual(), "30000.00");
		igual(c.porcentajeDescuento(), "0");
		assertThat(c.desglose()).hasSize(1);
	}

	@Test
	void dosServiciosConIa_doceMeses_conEscalones() {
		precios("30000.00", "15000.00", "20000.00", new int[][] {{3, 5}, {6, 10}, {12, 15}});

		Cotizacion c = cotizar(EnumSet.allOf(Servicio.class), EnumSet.of(Adicional.IA), 12);

		igual(c.mensual(), "65000.00");
		igual(c.subtotal(), "780000.00");
		igual(c.porcentajeDescuento(), "15");
		igual(c.descuento(), "117000.00");
		igual(c.total(), "663000.00");
		assertThat(c.desglose()).extracting(LineaDeCotizacion::concepto)
				.containsExactly(ConceptoDePrecio.PLAN, ConceptoDePrecio.SEGUNDO_SERVICIO, ConceptoDePrecio.ADICIONAL);
	}

	@Test
	void sieteMeses_tomaEscalonDeSeis() {
		precios("30000.00", null, null, new int[][] {{3, 5}, {6, 10}, {12, 15}});

		Cotizacion c = cotizar(EnumSet.of(Servicio.ACTIVIDADES), EnumSet.noneOf(Adicional.class), 7);

		igual(c.porcentajeDescuento(), "10");
	}

	@Test
	void redondeoHalfUp() {
		precios("33333.33", null, null, new int[][] {{3, 5}});

		Cotizacion c = cotizar(EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.noneOf(Adicional.class), 3);

		// 99999.99 x 0.95 = 94999.9905
		assertThat(c.total().toPlainString()).isEqualTo("94999.99");
		// El descuento es lo que falta para el total redondeado: el desglose suma al centavo.
		assertThat(c.descuento().toPlainString()).isEqualTo("5000.00");
		assertThat(c.subtotal().subtract(c.descuento())).isEqualByComparingTo(c.total());
	}

	@Test
	void faltaPrecioDeIa_lanzaPrecioNoDefinido() {
		precios("30000.00", null, null, new int[][] {});

		assertThatThrownBy(() -> cotizar(EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.of(Adicional.IA), 1))
				.isInstanceOfSatisfying(PrecioNoDefinidoException.class, e -> {
					assertThat(e.getConcepto()).isEqualTo(ConceptoDePrecio.ADICIONAL);
					assertThat(e.getCodigo()).isEqualTo("IA");
				});
	}
}
