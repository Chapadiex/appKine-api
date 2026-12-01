package com.akine.contracting.spi;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Arancel, lo que paga la obra social y coseguro de una practica, segun las reglas de cobertura (V65).
 *
 * <p><b>No autoriza nada</b>: quien la llama ya exigio su permiso. Lee sin lock.
 *
 * <p>Es el unico punto de calculo: lo usa la pantalla Coberturas y lo usa el registro de la
 * prestacion. La eleccion de la regla vive en {@link ResolutorDeCobertura}.
 *
 * <p>Las lecturas son VIVAS. Quien guarda una prestacion copia el resultado a sus columnas.
 */
public interface CoberturaPorReglasDirectory {

	/**
	 * Todas las practicas con arancel de la organizacion, resueltas para esa obra social, plan y sede.
	 *
	 * @param financiadorId {@code null} = particular (sin obra social)
	 * @param planId        se ignora si no hay financiador
	 * @param fecha         dia de la atencion, en la zona de la sede
	 */
	List<CoberturaDePractica> resolverTodas(
			long organizationId, Long financiadorId, Long planId, Long consultorioId, LocalDate fecha);

	/** Lo mismo para una practica. Vacio si la practica no tiene arancel cargado. */
	Optional<CoberturaDePractica> resolver(
			long organizationId, Long financiadorId, Long planId, long practicaId, Long consultorioId,
			LocalDate fecha);
}
