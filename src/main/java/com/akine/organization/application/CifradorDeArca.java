package com.akine.organization.application;

import com.akine.platform.spi.security.CifradorSimetrico;

/**
 * Cifra la clave privada del certificado y el ticket de WSAA de cada centro ({@code akine-arca}).
 * Tipo propio para no chocar con el cifrador de Telegram al inyectar.
 */
public class CifradorDeArca extends CifradorSimetrico {

	public CifradorDeArca(String claveDelDespliegue) {
		super("akine-arca", claveDelDespliegue);
	}

	private CifradorDeArca() {
		super();
	}

	/** Sin clave del despliegue: el modo simulado sin certificado funciona igual. */
	public static CifradorDeArca inutilizable() {
		return new CifradorDeArca();
	}
}
