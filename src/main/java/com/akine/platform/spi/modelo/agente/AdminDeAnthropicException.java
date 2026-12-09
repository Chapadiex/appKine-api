package com.akine.platform.spi.modelo.agente;

/** Fallo tipado de la Admin API de Anthropic. El mensaje nunca incluye ninguna clave. */
public class AdminDeAnthropicException extends RuntimeException {

	public enum Motivo {
		/** Falta {@code AKINE_ANTHROPIC_ADMIN_KEY}. */
		NO_CONFIGURADA,
		/** 401/403: Anthropic no acepta la clave de administracion. */
		RECHAZADA,
		/** 404: el workspace o la clave no existe. */
		NO_ENCONTRADO,
		/** Otro 4xx: el pedido no es valido (por ejemplo, un nombre de workspace repetido). */
		PEDIDO_INVALIDO,
		/** Red, plazo, 429, 5xx o respuesta ilegible. */
		SIN_RESPUESTA
	}

	private final Motivo motivo;

	public AdminDeAnthropicException(Motivo motivo, String mensaje) {
		super(mensaje);
		this.motivo = motivo;
	}

	public Motivo getMotivo() {
		return motivo;
	}
}
