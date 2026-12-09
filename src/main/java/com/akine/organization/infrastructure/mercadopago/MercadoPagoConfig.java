package com.akine.organization.infrastructure.mercadopago;

import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.application.VerificadorDeNotificacion;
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
	public PasarelaDePago mercadoPagoPasarela(MercadoPagoProperties properties,
			org.springframework.beans.factory.ObjectProvider<com.akine.platform.spi.tenant.EnlacesPublicos> enlaces) {
		exigir(properties.accessToken(), "AKINE_MP_ACCESS_TOKEN");
		exigir(properties.notificationUrl(), "AKINE_MP_NOTIFICATION_URL");
		exigir(properties.publicWebUrl(), "AKINE_PUBLIC_WEB_URL");
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
		requestFactory.setReadTimeout(properties.readTimeout());
		return new MercadoPagoPasarela(RestClient.builder().requestFactory(requestFactory), properties,
				enlaces.getIfAvailable());
	}

	/** Apagado, el default: las operaciones de pago responden 404. */
	@Bean
	@ConditionalOnProperty(name = "akine.pago.mercadopago.enabled", havingValue = "false", matchIfMissing = true)
	public PasarelaDePago pasarelaApagada() {
		return new PasarelaApagada();
	}

	/**
	 * Firma de las notificaciones. Sin {@code AKINE_MP_WEBHOOK_SECRET} la firma no se verifica y
	 * la notificacion se procesa igual (spec §6.2: la seguridad real es volver a consultar el pago).
	 */
	@Bean
	public VerificadorDeNotificacion firmaDeNotificacion(MercadoPagoProperties properties) {
		return new FirmaDeNotificacion(properties.webhookSecret());
	}

	private static void exigir(String valor, String variable) {
		if (MercadoPagoProperties.vacio(valor)) {
			throw new IllegalStateException("El pago con Mercado Pago esta prendido y falta " + variable);
		}
	}
}
