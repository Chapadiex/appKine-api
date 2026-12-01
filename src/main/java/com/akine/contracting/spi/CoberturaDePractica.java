package com.akine.contracting.spi;

/**
 * La cobertura resuelta de una practica con arancel cargado.
 *
 * @param arancelVersion version del arancel, para editarlo con control optimista
 */
public record CoberturaDePractica(
		long practicaId,
		long servicioId,
		String moneda,
		long arancelVersion,
		CoberturaResuelta cobertura) {
}
