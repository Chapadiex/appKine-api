package com.akine.organization.domain.port;

import com.akine.organization.domain.DebitoAutomatico;
import com.akine.organization.domain.DebitoAutomaticoMonto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Debitos automaticos de la suscripcion y su historial de montos (V68). */
public interface DebitoAutomaticoRepositoryPort {

	DebitoAutomatico saveAndFlush(DebitoAutomatico debito);

	/** El debito vivo del centro (PENDIENTE, AUTORIZADO o PAUSADO). */
	Optional<DebitoAutomatico> findVivo(long organizationId);

	/** El debito vivo del centro con {@code SELECT ... FOR UPDATE}. */
	Optional<DebitoAutomatico> findVivoForUpdate(long organizationId);

	/** El ultimo debito del centro, vivo o no. */
	Optional<DebitoAutomatico> findUltimo(long organizationId);

	Optional<DebitoAutomatico> findByOrganizationIdAndIdempotencyKey(long organizationId, String idempotencyKey);

	/** Por su referencia publica, con {@code FOR UPDATE}: serializa las notificaciones. */
	Optional<DebitoAutomatico> findByReferenciaForUpdate(UUID referencia);

	/** Por el id de Mercado Pago, con {@code FOR UPDATE}. */
	Optional<DebitoAutomatico> findByPreapprovalIdForUpdate(String preapprovalId);

	Optional<DebitoAutomatico> findById(Long id);

	/** Los que el job tiene que mirar: AUTORIZADO o PAUSADO, o con la cancelacion pendiente. */
	List<DebitoAutomatico> paraRecalcular(int limite);

	/** PENDIENTE creados antes de {@code antesDe}: vencieron sin autorizarse. */
	List<DebitoAutomatico> pendientesCreadosAntesDe(Instant antesDe, int limite);

	/** Hay un debito AUTORIZADO en el centro. */
	boolean existsAutorizado(long organizationId);

	void guardarMonto(DebitoAutomaticoMonto monto);

	/** Mercado Pago confirmo alguna vez este monto para el debito. */
	boolean montoFijado(long debitoId, BigDecimal montoArs);

	/** Los debitos vivos de esos centros (listado de la plataforma). */
	List<DebitoAutomatico> findVivosDe(java.util.Collection<Long> organizationIds);
}
