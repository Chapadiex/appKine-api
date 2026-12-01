package com.akine.organization.domain.port;

import com.akine.organization.domain.CompraDirecta;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Compras directas desde la landing (V62, tramo B). */
public interface CompraDirectaRepositoryPort {

	CompraDirecta saveAndFlush(CompraDirecta compra);

	Optional<CompraDirecta> findByIntentoId(long intentoId);

	List<CompraDirecta> findAllByIntentoIdIn(Collection<Long> intentoIds);

	/**
	 * Marca para relanzar una compra trabada en PROVISIONANDO desde antes de {@code antesDe}: le
	 * mueve {@code updated_at} con un UPDATE condicional y devuelve 1 si la tomo este llamador. Dos
	 * consultas publicas a la vez no relanzan dos veces, y la siguiente espera otro plazo.
	 */
	int marcarRelanzamiento(long id, Instant antesDe, Instant ahora);

	/** Compras en PROVISIONANDO sin novedades desde antes de {@code antesDe}: la bandeja las cuenta a revisar. */
	long contarTrabadas(Instant antesDe);
}
