package com.akine.notification.spi;

import java.util.Optional;

/**
 * Quien arma el archivo adjunto de una notificacion que lo lleva (08/12/2026: la factura del cobro).
 *
 * <p>Mismo criterio que {@link SecureLinkResolver}: <b>el archivo no se guarda en el outbox</b>. La
 * fila lleva solo una referencia opaca ({@code referenciaTokenId}, en este caso el id del
 * comprobante) y el modulo dueno lo genera en el momento del envio. Asi el outbox no crece con PDFs
 * y un reintento manda el mismo documento.
 *
 * <p>Lo implementa el modulo dueno del hecho ({@code billing} para la factura); {@code notification}
 * no depende de el, y el ciclo de modulos no se cierra.
 */
public interface AdjuntoDeNotificacion {

	/**
	 * El archivo de esa notificacion, o vacio si este implementador no la atiende o el documento ya
	 * no existe.
	 *
	 * @param tipo           tipo de la notificacion
	 * @param organizationId tenant de la fila del outbox
	 * @param referencia     la referencia opaca con la que se encolo
	 */
	Optional<Archivo> adjunto(NotificationType tipo, Long organizationId, String referencia);

	/**
	 * Un archivo listo para adjuntar.
	 *
	 * @param nombre    nombre con el que lo ve quien lo recibe
	 * @param tipoMime  por ejemplo {@code application/pdf}
	 * @param contenido los bytes
	 */
	record Archivo(String nombre, String tipoMime, byte[] contenido) {

		public Archivo {
			if (nombre == null || nombre.isBlank() || tipoMime == null || contenido == null) {
				throw new IllegalArgumentException("El adjunto necesita nombre, tipo y contenido");
			}
		}
	}
}
