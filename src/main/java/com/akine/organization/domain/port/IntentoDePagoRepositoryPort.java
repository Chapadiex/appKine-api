package com.akine.organization.domain.port;

import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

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

	/**
	 * Ya se aviso de este segundo pago aprobado: hay una fila {@code PAGO_A_REVISAR} del intento con
	 * ese {@code pagoMpId}. Es la marca que evita duplicar el aviso cuando Mercado Pago repite la
	 * notificacion (el intento no cambia en un segundo pago, asi que no tiene otra).
	 */
	boolean existeAvisoDeSegundoPago(long intentoId, String pagoMpId);

	/** Bandeja de la plataforma, los mas nuevos primero; {@code q} busca en el nombre del centro. */
	Page<IntentoDePago> buscar(EstadoDeIntento estado, String q, Pageable pageable);

	long countByEstado(EstadoDeIntento estado);

	/** Los ultimos intentos del centro, el mas nuevo primero. */
	List<IntentoDePago> findTop50ByOrganizationIdOrderByCreatedAtDescIdDesc(long organizationId);
}
