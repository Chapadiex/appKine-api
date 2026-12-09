package com.akine.platform.infrastructure.modelo.agente;

import com.akine.platform.spi.modelo.FabricaDeModelos;

/** {@link FabricaDeModelos} sobre el SDK de Anthropic; el tope de tokens es el del despliegue. */
class FabricaDeModelosClaude implements FabricaDeModelos {

	private final long maxTokens;

	FabricaDeModelosClaude(AgenteProperties properties) {
		this.maxTokens = properties.claude().maxTokens();
	}

	@Override
	public ModeloDeLenguajeConCierre conClave(String claveDeApi, String modelo, String effort) {
		return new ModeloDeLenguajeClaude(claveDeApi, modelo, effort, maxTokens);
	}
}
