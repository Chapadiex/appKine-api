package com.akine.organization.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.akine.organization.application.ConsultorioView;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La busqueda de sedes (q) compara contra lo que la tabla muestra, no solo contra el nombre. */
class BusquedaDeSedesTest {

	private static ConsultorioView sede(boolean activa, String motivo) {
		return new ConsultorioView(1L, 1L, "Sede Centro", "America/Argentina/Buenos_Aires", 30,
				null, null, null, null, null, activa, activa ? null : Instant.now(), motivo, 0L);
	}

	@Test
	@DisplayName("encuentra por nombre, zona horaria, intervalo y estado sin distinguir mayusculas ni acentos")
	void encuentra_por_lo_visible() {
		ConsultorioView activa = sede(true, null);

		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(activa, "CENTRO")).isTrue();
		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(activa, "buenos aires")).isTrue();
		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(activa, "turnos de 30")).isTrue();
		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(activa, "activa")).isTrue();
		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(activa, "dada de baja")).isFalse();
		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(activa, null)).isTrue();
	}

	@Test
	@DisplayName("una sede dada de baja se encuentra por su estado y por el motivo de la baja")
	void encuentra_la_baja() {
		ConsultorioView baja = sede(false, "Cierre del local");

		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(baja, "dada de baja")).isTrue();
		assertThat(OrganizationController.coincideConLoQueMuestraLaTabla(baja, "cierre")).isTrue();
	}
}
