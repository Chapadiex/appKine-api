package com.akine.organization.infrastructure.cambio;

import com.akine.organization.application.FuenteDeTipoDeCambio;
import com.akine.organization.application.TipoDeCambioNoDisponibleException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;

/**
 * Cablea la {@link FuenteDeTipoDeCambio} segun {@code akine.tipo-de-cambio.enabled} (06/12/2026).
 * Apagada, el boton responde 503 y el job no corre.
 */
@Configuration
@EnableConfigurationProperties(TipoDeCambioProperties.class)
public class TipoDeCambioConfig {

	@Bean
	public FuenteDeTipoDeCambio fuenteDeTipoDeCambio(TipoDeCambioProperties properties) {
		if (!properties.enabled()) {
			return () -> {
				throw new TipoDeCambioNoDisponibleException("La consulta del tipo de cambio esta apagada");
			};
		}
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
		requestFactory.setReadTimeout(properties.timeout());
		return new DolarApiFuente(RestClient.builder().requestFactory(requestFactory), properties);
	}
}
