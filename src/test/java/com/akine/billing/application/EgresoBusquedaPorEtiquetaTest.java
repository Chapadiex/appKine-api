package com.akine.billing.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** La busqueda por texto de egresos tambien encuentra el estado y la categoria como se muestran. */
class EgresoBusquedaPorEtiquetaTest {

	@Test
	void sinTextoNoFiltraPorEtiqueta() {
		assertThat(EgresoService.codigosPorEtiqueta(null, EgresoService.ETIQUETAS_DE_ESTADO)).isNull();
		assertThat(EgresoService.codigosPorEtiqueta("  ", EgresoService.ETIQUETAS_DE_ESTADO)).isNull();
	}

	@Test
	void encuentraElEstadoSinMayusculasNiAcentos() {
		assertThat(EgresoService.codigosPorEtiqueta("PAGADO", EgresoService.ETIQUETAS_DE_ESTADO))
				.isEqualTo("PAGADO");
		assertThat(EgresoService.codigosPorEtiqueta("a pagar", EgresoService.ETIQUETAS_DE_ESTADO))
				.isEqualTo("CONFIRMADO");
	}

	@Test
	void encuentraLaCategoriaPorSuEtiqueta() {
		assertThat(EgresoService.codigosPorEtiqueta("honorarios", EgresoService.ETIQUETAS_DE_CATEGORIA))
				.isEqualTo("HONORARIOS_PROFESIONALES");
		assertThat(EgresoService.codigosPorEtiqueta("LUZ", EgresoService.ETIQUETAS_DE_CATEGORIA))
				.isEqualTo("SERVICIOS");
	}

	@Test
	void sinCoincidenciaDevuelveVacioYNoNull() {
		assertThat(EgresoService.codigosPorEtiqueta("zzz", EgresoService.ETIQUETAS_DE_ESTADO)).isEmpty();
	}
}
