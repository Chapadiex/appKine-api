package com.akine.clinical.spi;

import java.util.List;

/**
 * Las metas vivas de un caso, para el calculo de la evolucion (V95).
 *
 * <p>No exige permisos: quien llama ya autorizo la lectura del caso. Un caso de otra organizacion
 * devuelve lista vacia.
 */
public interface MetasDelCasoDirectory {

	List<MetaDelCasoSnapshot> vivasDelCaso(long organizationId, long casoId);
}
