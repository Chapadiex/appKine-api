package com.akine.offering.spi;

import java.util.List;
import java.util.Optional;

/**
 * Los servicios (areas de atencion) que ve una organizacion: los globales y los propios.
 *
 * <p>No autoriza nada: quien la llama ya exigio su permiso. Mismo contrato que {@link OfertaDirectory}.
 */
public interface ServicioDirectory {

	/** El servicio, si la organizacion lo ve. Devuelve tambien los dados de baja: un historico lo nombra. */
	Optional<ServicioSnapshot> find(long organizationId, long servicioId);

	/** Los servicios activos visibles, por nombre. */
	List<ServicioSnapshot> activos(long organizationId);

	/** Un servicio tal como lo ve otro modulo. */
	record ServicioSnapshot(long id, String codigo, String nombre, boolean active) {
	}
}
