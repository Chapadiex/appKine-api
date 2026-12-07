package com.akine.assistant.domain.port;

import java.time.Instant;

/** El contador de formas de pregunta. */
public interface FormasDePregunta {

	/** Crea la fila de la forma o le suma una vez. */
	void sumar(long organizationId, long consultorioId, String huella, boolean conHistorial,
			String herramientas, Instant ahora);
}
