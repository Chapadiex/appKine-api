package com.akine.clinical.spi;

import java.time.Instant;
import java.util.List;

/**
 * Los adjuntos que entraron a una historia en un tramo, para la evolucion del paciente ("Desde la
 * ultima sesion").
 *
 * <p>No controla permisos ni audita: quien llama ya paso por {@link AccesoClinicoDirectory} y
 * audita su lectura. No devuelve el contenido, solo el titulo y cuando se subio.
 */
public interface AdjuntosDeLaHistoria {

	/** Tope de adjuntos que se devuelven: los mas recientes. */
	int TOPE = 20;

	/**
	 * Los adjuntos vigentes subidos despues de {@code desde} y hasta {@code hasta}, del mas viejo al
	 * mas nuevo. Vacio si la historia es de otro tenant.
	 */
	List<AdjuntoDeLaHistoriaSnapshot> subidosEntre(
			long organizationId, long historiaClinicaId, Instant desde, Instant hasta);
}
