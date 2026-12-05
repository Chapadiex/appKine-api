package com.akine.contracting.spi;

/**
 * La cobertura resuelta de una practica con arancel cargado.
 *
 * @param servicioId     servicio de la practica; {@code null} si su arancel se cargo sin servicio
 * @param arancelVersion version del arancel, para editarlo con control optimista
 */
public record CoberturaDePractica(
		long practicaId,
		Long servicioId,
		String moneda,
		long arancelVersion,
		CoberturaResuelta cobertura) {
}
