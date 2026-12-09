package com.akine.platform.infrastructure.modelo;

import com.akine.platform.spi.modelo.ModeloDeLenguaje;
import com.akine.platform.spi.modelo.ModelosPorCentro;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Con {@code akine.ia.modelo-de-prueba=true} todos los centros usan un mismo {@link ModeloDeLenguajeDePrueba},
 * sin mirar plan ni credencial. Lo usan los tests de integracion, que lo programan; nunca va prendido en un
 * despliegue.
 */
@Configuration
@ConditionalOnProperty(name = "akine.ia.modelo-de-prueba", havingValue = "true")
public class ModelosPorCentroDePrueba {

	@Bean
	public ModeloDeLenguajeDePrueba modeloDeLenguajeDePrueba() {
		return new ModeloDeLenguajeDePrueba();
	}

	@Bean
	public ModelosPorCentro modelosDeIaDePrueba(ModeloDeLenguajeDePrueba modelo) {
		return new ModelosPorCentro() {
			@Override
			public ModeloDeLenguaje para(Long organizationId) {
				return modelo;
			}
		};
	}
}
