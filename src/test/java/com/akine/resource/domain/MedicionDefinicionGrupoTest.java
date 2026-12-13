package com.akine.resource.domain;

import com.akine.resource.spi.GrupoDeMedida;
import com.akine.resource.spi.MedicionTipo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Grupo y referencia de cambio importante de una medida (V94). */
@DisplayName("Grupo y referencia de una medida")
class MedicionDefinicionGrupoTest {

	@Test
	void arrancaEnOtroYSeClasifica() {
		MedicionDefinicion lefs = new MedicionDefinicion(5L, "LEFS_C", "LEFS", null,
				MedicionTipo.ESCALA, "puntos", BigDecimal.ZERO, new BigDecimal("80"));
		assertThat(lefs.getGrupo()).isEqualTo(GrupoDeMedida.OTRO);
		assertThat(lefs.getCambioImportante()).isNull();

		lefs.clasificar(GrupoDeMedida.FUNCION, new BigDecimal("9"));
		assertThat(lefs.getGrupo()).isEqualTo(GrupoDeMedida.FUNCION);
		assertThat(lefs.getCambioImportante()).isEqualByComparingTo("9");

		lefs.clasificar(null, null);
		assertThat(lefs.getGrupo()).isEqualTo(GrupoDeMedida.OTRO);
	}

	@Test
	void laReferenciaEsPositivaYSoloEnNumericas() {
		MedicionDefinicion numerica = new MedicionDefinicion(5L, "ROM", "ROM", null,
				MedicionTipo.NUMERICO, "°", null, null);
		assertThatThrownBy(() -> numerica.clasificar(GrupoDeMedida.MOVILIDAD, BigDecimal.ZERO))
				.isInstanceOf(IllegalArgumentException.class);

		MedicionDefinicion booleana = new MedicionDefinicion(5L, "NEER", "Neer", null,
				MedicionTipo.BOOLEANO, null, null, null);
		assertThatThrownBy(() -> booleana.clasificar(GrupoDeMedida.OTRO, BigDecimal.ONE))
				.isInstanceOf(IllegalArgumentException.class);
		booleana.clasificar(GrupoDeMedida.OTRO, null);
	}
}
