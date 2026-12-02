package com.akine.organization.domain.port;

import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Intentos de pago con Mercado Pago (V62). */
public interface IntentoDePagoRepositoryPort {

	IntentoDePago saveAndFlush(IntentoDePago intento);

	Optional<IntentoDePago> findByOrganizationIdAndReferencia(long organizationId, UUID referencia);

	/**
	 * El intento por su referencia publica, con {@code SELECT ... FOR UPDATE}: el punto de
	 * serializacion de todo lo que procesa un pago de Mercado Pago (spec §6.2 paso 5).
	 */
	Optional<IntentoDePago> findByReferenciaForUpdate(UUID referencia);

	/** El intento que un centro creo con esa clave (solo {@code origen = CENTRO}). */
	Optional<IntentoDePago> findByOrganizationIdAndIdempotencyKey(long organizationId, String idempotencyKey);

	/** El intento de compra directa creado con esa clave, tenga o no centro ya (tramo B §9.7). */
	Optional<IntentoDePago> findCompraByIdempotencyKey(String idempotencyKey);

	boolean existsByReferencia(UUID referencia);

	/**
	 * La referencia del intento que ya tiene ese pago de Mercado Pago. Los pagos de un debito
	 * automatico traen el external_reference del debito, no el del intento (V71): asi se encuentra
	 * su intento para una devolucion o una acreditacion tardia.
	 */
	Optional<UUID> referenciaPorPagoMpId(String pagoMpId);

	/** Un intento de compra directa por su referencia publica, sin lock. */
	Optional<IntentoDePago> findCompraByReferencia(UUID referencia);

	/**
	 * Hay una fila de auditoria de ese evento ({@code PAGO_A_REVISAR} o {@code PAGO_RESUELTO_SIN_COBRO}) del intento con
	 * ese {@code pagoMpId}. Es la marca que evita duplicar el aviso de un segundo pago, o reabrir un pago cerrado sin cobro, cuando Mercado Pago repite la
	 * notificacion (el intento no cambia en un segundo pago, asi que no tiene otra).
	 */
	boolean existeAuditoriaDePago(long intentoId, String evento, String pagoMpId);

	/**
	 * Bandeja de la plataforma, los mas nuevos primero; {@code q} busca en el nombre del centro (el
	 * del centro creado o, en una compra directa sin centro, el que se compro). Con {@code A_REVISAR}
	 * suma las compras trabadas en PROVISIONANDO desde antes de {@code trabadasAntesDe} (tramo B §9.4).
	 */
	Page<IntentoDePago> buscar(EstadoDeIntento estado, String q, Instant trabadasAntesDe, Pageable pageable);

	long countByEstado(EstadoDeIntento estado);

	/**
	 * El centro tiene un pago por periodo sin terminar: CREADO sin vencer o PENDIENTE (efectivo por
	 * acreditarse). Activar el debito con uno asi podria cobrar dos veces el mismo mes (V71).
	 */
	boolean existeAbierto(long organizationId, Instant ahora);

	/** Los ultimos intentos del centro, el mas nuevo primero. */
	List<IntentoDePago> findTop50ByOrganizationIdOrderByCreatedAtDescIdDesc(long organizationId);
}
