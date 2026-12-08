package com.akine.organization.infrastructure.arca;

import java.net.http.HttpClient;

import com.akine.organization.application.CifradorDeArca;
import com.akine.organization.domain.port.ArcaSimuladaNumeroPort;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Cableado de ARCA: el cifrador de secretos y los dos servicios (simulado y SOAP). */
@Configuration
@EnableConfigurationProperties(ArcaProperties.class)
public class ArcaConfig {

	/** Sin clave propia, la del JWT, como Telegram. Sin ninguna, solo funciona el simulado sin certificado. */
	@Bean
	public CifradorDeArca cifradorDeArca(ArcaProperties properties,
			@Value("${akine.security.jwt.secret:}") String secretoJwt) {
		String clave = properties.claveCifrado() == null || properties.claveCifrado().isBlank()
				? secretoJwt : properties.claveCifrado();
		return clave == null || clave.isBlank() ? CifradorDeArca.inutilizable() : new CifradorDeArca(clave);
	}

	@Bean
	public ArcaSimulada arcaSimulada(ArcaSimuladaNumeroPort numeros) {
		return new ArcaSimulada(numeros);
	}

	@Bean
	public ArcaSoap arcaSoap(ArcaProperties properties) {
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
		requestFactory.setReadTimeout(properties.timeout());
		return new ArcaSoap(RestClient.builder().requestFactory(requestFactory).build(), properties);
	}
}
