package com.akine.platform.infrastructure.cifrado;

import com.akine.platform.spi.cifrado.CifradorDeSecretos;
import com.akine.platform.spi.cifrado.FabricaDeCifradores;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Cableado de {@link FabricaDeCifradores} (AES-256-GCM). */
@Configuration
public class CifradoDeSecretosConfig {

	@Bean
	public FabricaDeCifradores fabricaDeCifradores() {
		return new FabricaDeCifradores() {
			@Override
			public CifradorDeSecretos para(String claveDelDespliegue, String proposito) {
				return new CifradorAesGcm(claveDelDespliegue, proposito);
			}

			@Override
			public CifradorDeSecretos inutilizable() {
				return CifradorAesGcm.inutilizable();
			}
		};
	}
}
