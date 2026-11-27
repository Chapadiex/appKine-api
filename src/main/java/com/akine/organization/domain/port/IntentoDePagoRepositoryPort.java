package com.akine.organization.domain.port;

import com.akine.organization.domain.IntentoDePago;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Intentos de pago con Mercado Pago (V55). */
public interface IntentoDePagoRepositoryPort {

	IntentoDePago saveAndFlush(IntentoDePago intento);

	Optional<IntentoDePago> findByOrganizationIdAndReferencia(long organizationId, UUID referencia);

	/**
	 * El intento por su referencia publica, con {@code SELECT ... FOR UPDATE}: el punto de
	 * serializacion de todo lo que procesa un pago de Mercado Pago (spec §6.2 paso 5).
	 */
	Optional<IntentoDePago> findByReferenciaForUpdate(UUID referencia);

	Optional<IntentoDePago> findByOrganizationIdAndIdempotencyKey(long organizationId, String idempotencyKey);

	/** Los ultimos intentos del centro, el mas nuevo primero. */
	List<IntentoDePago> findTop50ByOrganizationIdOrderByCreatedAtDescIdDesc(long organizationId);
}
