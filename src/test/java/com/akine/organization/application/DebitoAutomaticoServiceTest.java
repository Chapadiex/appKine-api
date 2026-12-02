package com.akine.organization.application;

import com.akine.organization.domain.SubscriptionStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Cuando cae el primer cobro del debito automatico (diseno §5.2). */
class DebitoAutomaticoServiceTest {

	private static final Instant AHORA = Instant.parse("2026-12-01T15:00:00Z");

	@Test
	void inicio_es_pagado_hasta_si_esta_vigente() {
		Instant pagado = AHORA.plus(Duration.ofDays(20));
		assertThat(DebitoAutomaticoService.inicioDelDebito(SubscriptionStatus.ACTIVA, null, pagado, AHORA))
				.isEqualTo(pagado);
	}

	@Test
	void inicio_es_fin_de_prueba_en_prueba_vigente() {
		Instant prueba = AHORA.plus(Duration.ofDays(9));
		assertThat(DebitoAutomaticoService.inicioDelDebito(SubscriptionStatus.PRUEBA, prueba, null, AHORA))
				.isEqualTo(prueba);
	}

	@Test
	void inicio_es_ahora_si_vencida() {
		assertThat(DebitoAutomaticoService.inicioDelDebito(SubscriptionStatus.ACTIVA, null,
				AHORA.minus(Duration.ofDays(2)), AHORA)).isEqualTo(AHORA);
		assertThat(DebitoAutomaticoService.inicioDelDebito(SubscriptionStatus.PRUEBA,
				AHORA.minus(Duration.ofDays(1)), null, AHORA)).isEqualTo(AHORA);
	}
}
