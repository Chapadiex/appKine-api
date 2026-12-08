package com.akine.notification.domain;

import java.util.List;

/**
 * Un mail listo para entregar.
 *
 * <p>Es EFIMERO por contrato: se construye en memoria en el momento del envio y no se
 * persiste. Es el unico lugar de todo el modulo donde el enlace seguro existe en claro, y
 * existe solo el tiempo que dura la llamada al adaptador (T-11). Lo mismo vale para los adjuntos
 * (08/12/2026): se arman al enviar y no quedan en el outbox.
 *
 * @param destinatario email destino
 * @param asunto       asunto del mensaje
 * @param cuerpo       texto plano; en 01.02 no hay HTML
 * @param adjuntos     archivos adjuntos; vacio en casi todos los avisos
 */
public record EmailMessage(String destinatario, String asunto, String cuerpo, List<Adjunto> adjuntos) {

	public EmailMessage {
		if (destinatario == null || destinatario.isBlank()) {
			throw new IllegalArgumentException("El mensaje necesita destinatario");
		}
		if (asunto == null || asunto.isBlank()) {
			throw new IllegalArgumentException("El mensaje necesita asunto");
		}
		if (cuerpo == null || cuerpo.isBlank()) {
			throw new IllegalArgumentException("El mensaje necesita cuerpo");
		}
		adjuntos = adjuntos == null ? List.of() : List.copyOf(adjuntos);
	}

	/** Mensaje sin adjuntos. */
	public EmailMessage(String destinatario, String asunto, String cuerpo) {
		this(destinatario, asunto, cuerpo, List.of());
	}

	/** El mismo mensaje con este archivo adjunto. */
	public EmailMessage conAdjunto(Adjunto adjunto) {
		return new EmailMessage(destinatario, asunto, cuerpo, List.of(adjunto));
	}

	/**
	 * Representacion segura para logs: destinatario enmascarado y SIN cuerpo.
	 *
	 * <p>El {@code toString} por defecto de un record imprime todos los campos, y el cuerpo
	 * lleva el enlace. Por eso se sobreescribe: la unica forma de que un mensaje termine
	 * entero en el log es que alguien lo escriba a mano.
	 */
	@Override
	public String toString() {
		return "EmailMessage[destinatario=" + ErrorSanitizer.maskEmail(destinatario)
				+ ", asunto=" + asunto + ", cuerpo=<omitido>, adjuntos=" + adjuntos.size() + "]";
	}

	/**
	 * Un archivo adjunto.
	 *
	 * @param nombre    nombre del archivo que ve quien lo recibe
	 * @param tipoMime  por ejemplo {@code application/pdf}
	 * @param contenido los bytes
	 */
	public record Adjunto(String nombre, String tipoMime, byte[] contenido) {

		@Override
		public String toString() {
			return "Adjunto[" + nombre + ", " + tipoMime + ", " + contenido.length + " bytes]";
		}
	}
}
