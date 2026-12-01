package com.akine.scheduling.spi;

import java.time.Instant;

/**
 * @param accountId      la cuenta del paciente: queda como actor del turno y de su auditoria
 * @param idempotencyKey obligatoria: el doble toque del telefono no tiene que dar dos turnos
 */
public record ReservaDelPaciente(
		long organizationId,
		long consultorioId,
		long ofertaId,
		long personaId,
		long accountId,
		Instant inicio,
		Long profesionalId,
		Long coberturaId,
		Long casoId,
		Long planId,
		int maxTurnosFuturos,
		String idempotencyKey) {
}
