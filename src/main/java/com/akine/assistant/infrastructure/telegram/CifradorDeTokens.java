package com.akine.assistant.infrastructure.telegram;

import com.akine.platform.spi.security.CifradorSimetrico;

/**
 * AES-256-GCM para los tokens de los bots ({@link CifradorSimetrico} con el proposito
 * {@code akine-telegram}, la misma derivacion de siempre: los tokens ya guardados se siguen
 * descifrando). Un token alterado o cifrado con otra clave no se descifra y el bot queda como sin
 * token.
 */
public class CifradorDeTokens extends CifradorSimetrico {

	public CifradorDeTokens(String claveDelDespliegue) {
		super("akine-telegram", claveDelDespliegue);
	}

	private CifradorDeTokens() {
		super();
	}

	/** Con Telegram apagado y sin clave: existe para cablear, y se niega a cifrar. */
	public static CifradorDeTokens inutilizable() {
		return new CifradorDeTokens();
	}
}
