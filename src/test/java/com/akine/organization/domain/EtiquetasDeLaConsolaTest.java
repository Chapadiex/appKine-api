package com.akine.organization.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EtiquetasDeLaConsolaTest {

	@Test
	@DisplayName("el plan se traduce del nombre comercial o la sigla al codigo guardado")
	void planes() {
		assertThat(EtiquetasDeLaConsola.planesPorTexto("INICIAL")).contains("BASE", "BASICO");
		assertThat(EtiquetasDeLaConsola.planesPorTexto("consultorio")).containsExactly("CRECIMIENTO");
		assertThat(EtiquetasDeLaConsola.planesPorTexto("CE")).contains("RED");
		assertThat(EtiquetasDeLaConsola.planesPorTexto("zzz")).containsExactly(EtiquetasDeLaConsola.NINGUNO);
		assertThat(EtiquetasDeLaConsola.planesPorTexto(null)).containsExactly(EtiquetasDeLaConsola.NINGUNO);
	}

	@Test
	@DisplayName("los estados se traducen sin distinguir mayusculas ni tildes")
	void estados() {
		assertThat(EtiquetasDeLaConsola.porTexto(EtiquetasDeLaConsola.ESTADO_DE_PEDIDO, "CANCELADO POR EL CENTRO"))
				.containsExactly(PedidoDeCambioDePlan.Estado.CANCELADO);
		assertThat(EtiquetasDeLaConsola.porTexto(EtiquetasDeLaConsola.SEDES, "mas de tres"))
				.containsExactly(SolicitudDePrueba.Sedes.MAS_DE_TRES);
		assertThat(EtiquetasDeLaConsola.porTexto(EtiquetasDeLaConsola.ESTADO_DE_INTENTO, "zzz")).isEmpty();
		assertThat(EtiquetasDeLaConsola.porTexto(EtiquetasDeLaConsola.ESTADO_DE_INTENTO, null)).isEmpty();
	}
}
