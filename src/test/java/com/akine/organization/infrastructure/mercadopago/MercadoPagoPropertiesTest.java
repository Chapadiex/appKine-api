package com.akine.organization.infrastructure.mercadopago;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La configuracion de Mercado Pago lleva dos secretos (el token de acceso y el de la firma de las
 * notificaciones): si alguien la escribe en un log, no pueden salir.
 */
class MercadoPagoPropertiesTest {

	@Test
	@DisplayName("El texto de la configuracion nunca muestra el token de acceso ni el secreto de la firma")
	void no_muestra_los_secretos() {
		MercadoPagoProperties propiedades = new MercadoPagoProperties(true, "https://api.mercadopago.com",
				"TEST-valor-sintetico-del-token", "valor-sintetico-de-la-firma", "https://akine.test/notificaciones",
				"https://akine.test", Duration.ofSeconds(5), Duration.ofSeconds(10));

		assertThat(propiedades.toString())
				.doesNotContain("TEST-valor-sintetico-del-token")
				.doesNotContain("valor-sintetico-de-la-firma")
				.contains("enabled=true", "accessToken=***", "webhookSecret=***", "publicWebUrl=https://akine.test");
	}

	@Test
	@DisplayName("Un secreto sin cargar se distingue de uno cargado sin mostrarlo")
	void distingue_el_secreto_vacio() {
		MercadoPagoProperties propiedades = new MercadoPagoProperties(false, "https://api.mercadopago.com", null,
				"  ", null, null, Duration.ofSeconds(5), Duration.ofSeconds(10));

		assertThat(propiedades.toString()).contains("accessToken=(vacio)", "webhookSecret=(vacio)");
		assertThat(MercadoPagoProperties.vacio(null)).isTrue();
		assertThat(MercadoPagoProperties.vacio(" ")).isTrue();
		assertThat(MercadoPagoProperties.vacio("x")).isFalse();
	}
}
