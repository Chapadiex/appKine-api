package com.akine.organization.infrastructure;

import com.akine.organization.application.IaDelDespliegue;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Lee el unico interruptor de despliegue que queda para las funciones de IA, el de la biblioteca. Es
 * la misma propiedad que usa {@code knowledge}: se lee como texto de configuracion, sin importar
 * ese modulo.
 */
@Configuration
@org.springframework.boot.context.properties.EnableConfigurationProperties(com.akine.organization.application.IaProperties.class)
public class IaDelDespliegueConfig {

	@Bean
	IaDelDespliegue iaDelDespliegue(
			@Value("${akine.biblioteca.enabled:false}") boolean biblioteca) {
		return new IaDelDespliegue(biblioteca);
	}
}
