package com.akine.organization.infrastructure.mercadopago;

import com.akine.organization.application.PasarelaDePago;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;

/**
 * Cablea la {@link PasarelaDePago} segun {@code akine.pago.mercadopago.enabled} (27/11/2026), con
 * el mismo patron que {@code OrganizationGeoConfig}.
 */
@Configuration
@EnableConfigurationProperties(MercadoPagoProperties.class)
public class MercadoPagoConfig {

	/**
	 * Prendido: Mercado Pago de verdad. Sin access token, URL de notificacion o URL publica del
	 * frontend la aplicacion no arranca: un pago que no puede confirmarse es peor que no ofrecerlo.
	 */
	@Bean
	@ConditionalOnProperty(name = "akine.pago.mercadopago.enabled", havingValue = "true")
	public PasarelaDePago mercadoPagoPasarela(MercadoPagoProperties properties) {
		exigir(properties.accessToken(), "AKINE_MP_ACCESS_TOKEN");
		exigir(properties.notificationUrl(), "AKINE_MP_NOTIFICATION_URL");
		exigir(properties.publicWebUrl(), "AKINE_PUBLIC_WEB_URL");
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
		requestFactory.setReadTimeout(properties.readTimeout());
		return new MercadoPagoPasarela(RestClient.builder().requestFactory(requestFactory), properties);
	}

	/** Apagado, el default: las operaciones de pago responden 404. */
	@Bean
	@ConditionalOnProperty(name = "akine.pago.mercadopago.enabled", havingValue = "false", matchIfMissing = true)
	public PasarelaDePago pasarelaApagada() {
		return new PasarelaApagada();
	}

	private static void exigir(String valor, String variable) {
		if (MercadoPagoProperties.vacio(valor)) {
			throw new IllegalStateException("El pago con Mercado Pago esta prendido y falta " + variable);
		}
	}
}
