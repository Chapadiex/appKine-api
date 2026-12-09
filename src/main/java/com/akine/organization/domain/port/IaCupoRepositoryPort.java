package com.akine.organization.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** {@code ia_cupo_del_centro}: la historia del cupo mensual en dolares de cada centro con IA integrada. */
public interface IaCupoRepositoryPort {

	/** El tramo que rige en {@code en}: el mas reciente con {@code vigente_desde <= en}. */
	Optional<Tramo> vigenteEn(long organizationId, Instant en);

	/** Toda la historia del centro, del mas reciente al mas viejo. */
	List<Tramo> historia(long organizationId);

	/** Agrega un tramo; nunca modifica ni borra los anteriores. */
	void fijar(long organizationId, BigDecimal cupoUsd, Instant vigenteDesde, Long fijadoPor, Instant ahora);

	record Tramo(BigDecimal cupoUsd, Instant vigenteDesde) {
	}
}
