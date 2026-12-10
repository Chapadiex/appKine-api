package com.akine.encounter.domain.port;

import com.akine.encounter.domain.SesionActividad;
import com.akine.encounter.domain.ValorDeActividadEnSesion;

import java.util.List;

/** Los valores de las actividades del caso en las sesiones (V96). */
public interface SesionActividadRepositoryPort {

	SesionActividad save(SesionActividad valor);

	void delete(SesionActividad valor);

	List<SesionActividad> listarDeSesion(long organizationId, long sesionId);

	/**
	 * La serie de todas las actividades de un caso: un punto por sesion CERRADA y viva del caso
	 * que tenga valor, en orden cronologico. Lo usa el calculo de la evolucion.
	 */
	List<ValorDeActividadEnSesion> serieDelCaso(long organizationId, long casoId);
}
