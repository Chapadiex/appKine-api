package com.akine.organization.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionCobroTest {

	private static final ZoneId CORDOBA = ZoneId.of("America/Argentina/Cordoba");

	@Test
	@DisplayName("en prueba, el cobro arranca cuando termina y conserva los dias que quedan")
	void enPrueba_conservaLosDiasQueQuedan() {
		Instant ahora = Instant.parse("2026-12-05T10:00:00Z");
		Instant pruebaHasta = Instant.parse("2026-12-30T10:00:00Z");

		SubscriptionCobro.Periodo p = SubscriptionCobro.periodo(null, pruebaHasta, ahora, 12, CORDOBA);

		assertThat(p.desde()).isEqualTo(pruebaHasta);
		assertThat(p.hasta()).isEqualTo(Instant.parse("2027-12-30T10:00:00Z"));
	}

	@Test
	@DisplayName("una prueba ya vencida no extiende nada: el cobro arranca hoy")
	void pruebaYaVencida_arrancaHoy() {
		Instant ahora = Instant.parse("2026-12-05T10:00:00Z");

		SubscriptionCobro.Periodo p = SubscriptionCobro.periodo(
				null, Instant.parse("2026-11-30T10:00:00Z"), ahora, 1, CORDOBA);

		assertThat(p.desde()).isEqualTo(ahora);
	}

	@Test
	@DisplayName("un pagado_hasta futuro posterior a la prueba gana sobre ella")
	void pagadoHastaFuturo_ganaSobrePrueba() {
		Instant ahora = Instant.parse("2026-12-05T10:00:00Z");
		Instant pagadoHasta = Instant.parse("2027-01-15T10:00:00Z");

		SubscriptionCobro.Periodo p = SubscriptionCobro.periodo(
				pagadoHasta, Instant.parse("2026-12-30T10:00:00Z"), ahora, 1, CORDOBA);

		assertThat(p.desde()).isEqualTo(pagadoHasta);
	}
}
