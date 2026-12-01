package com.akine.person.spi;

import java.util.List;

/** Los pacientes vigentes de un centro, por tandas y en orden de persona. */
public interface PacientesVigentesDirectory {

	/** Hasta {@code limite} personas con perfil vigente y id mayor que {@code despuesDePersonaId}. */
	List<Long> siguientes(long organizationId, long despuesDePersonaId, int limite);
}
