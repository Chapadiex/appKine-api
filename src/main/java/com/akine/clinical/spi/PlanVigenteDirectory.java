package com.akine.clinical.spi;

import java.util.Optional;

/**
 * El plan vigente de un caso, para modulos que analizan su evolucion (M31).
 *
 * <p>No controla permisos: quien llama ya paso por {@link AccesoClinicoDirectory}. Tampoco audita:
 * la lectura la audita quien la muestra.
 */
public interface PlanVigenteDirectory {

	/** El plan ACTIVO o SUSPENDIDO del caso, o vacio si no tiene. */
	Optional<PlanVigenteSnapshot> delCaso(long organizationId, long casoId);

	/**
	 * Las versiones del plan del caso, de la primera a la ultima: las del plan ACTIVO o SUSPENDIDO,
	 * o si no hay, las del ultimo plan finalizado. Vacio sin plan.
	 */
	java.util.List<VersionDelPlanSnapshot> versionesDelCaso(long organizationId, long casoId);
}
