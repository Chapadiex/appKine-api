package com.akine.clinical.spi;

import java.util.List;
import java.util.Optional;

/**
 * Las actividades del paciente en un caso (V96), para {@code encounter}: valida los valores que se
 * cargan en la sesion y arma la serie de cada actividad para la evolucion.
 *
 * <p>Los VALORES por sesion son de {@code encounter} ({@code sesion_actividad}): este directorio
 * da la actividad, y la serie la arma {@code encounter} cruzandola con sus sesiones. Ponerla aca
 * obligaria a {@code clinical} a leer tablas de {@code encounter}, y el modulo ya depende al
 * reves.
 *
 * <p>No exige permisos: quien llama ya autorizo la operacion. Lo de otra organizacion no existe.
 */
public interface ActividadesDelCasoDirectory {

	/** Una actividad del caso, viva o no. */
	Optional<ActividadDelCasoSnapshot> find(long organizationId, long actividadId);

	/** Todas las del caso, vivas y sacadas, por orden: la evolucion muestra tambien las viejas. */
	List<ActividadDelCasoSnapshot> delCaso(long organizationId, long casoId);
}
