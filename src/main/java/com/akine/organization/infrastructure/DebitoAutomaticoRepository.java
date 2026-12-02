package com.akine.organization.infrastructure;

import com.akine.organization.domain.DebitoAutomatico;
import com.akine.organization.domain.DebitoAutomaticoMonto;
import com.akine.organization.domain.port.DebitoAutomaticoRepositoryPort;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Debitos automaticos de la suscripcion (V68). */
public interface DebitoAutomaticoRepository
		extends JpaRepository<DebitoAutomatico, Long>, DebitoAutomaticoRepositoryPort {

	String VIVO = "d.estado <> com.akine.organization.domain.EstadoDeDebito.CANCELADO";

	@Override
	@Query("select d from DebitoAutomatico d where d.organizationId = :orgId and " + VIVO)
	Optional<DebitoAutomatico> findVivo(@Param("orgId") long organizationId);

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from DebitoAutomatico d where d.organizationId = :orgId and " + VIVO)
	Optional<DebitoAutomatico> findVivoForUpdate(@Param("orgId") long organizationId);

	@Override
	default Optional<DebitoAutomatico> findUltimo(long organizationId) {
		return findFirstByOrganizationIdOrderByIdDesc(organizationId);
	}

	Optional<DebitoAutomatico> findFirstByOrganizationIdOrderByIdDesc(long organizationId);

	@Override
	Optional<DebitoAutomatico> findByOrganizationIdAndIdempotencyKey(long organizationId, String idempotencyKey);

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from DebitoAutomatico d where d.referencia = :referencia")
	Optional<DebitoAutomatico> findByReferenciaForUpdate(@Param("referencia") UUID referencia);

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from DebitoAutomatico d where d.preapprovalId = :id")
	Optional<DebitoAutomatico> findByPreapprovalIdForUpdate(@Param("id") String preapprovalId);

	@Override
	default List<DebitoAutomatico> paraRecalcular(int limite) {
		return buscarParaRecalcular(Limit.of(limite));
	}

	@Query("""
			select d from DebitoAutomatico d
			 where d.estado in (com.akine.organization.domain.EstadoDeDebito.AUTORIZADO,
			                    com.akine.organization.domain.EstadoDeDebito.PAUSADO)
			    or (d.cancelacionPendiente = true
			        and d.estado <> com.akine.organization.domain.EstadoDeDebito.CANCELADO)
			 order by d.id
			""")
	List<DebitoAutomatico> buscarParaRecalcular(Limit limite);

	@Override
	default List<DebitoAutomatico> pendientesCreadosAntesDe(Instant antesDe, int limite) {
		return buscarPendientesCreadosAntesDe(antesDe, Limit.of(limite));
	}

	@Query("""
			select d from DebitoAutomatico d
			 where d.estado = com.akine.organization.domain.EstadoDeDebito.PENDIENTE and d.createdAt < :antesDe
			 order by d.id
			""")
	List<DebitoAutomatico> buscarPendientesCreadosAntesDe(@Param("antesDe") Instant antesDe, Limit limite);

	@Override
	@Query("""
			select count(d) > 0 from DebitoAutomatico d
			 where d.organizationId = :orgId and d.estado = com.akine.organization.domain.EstadoDeDebito.AUTORIZADO
			""")
	boolean existsAutorizado(@Param("orgId") long organizationId);

	@Override
	default void guardarMonto(DebitoAutomaticoMonto monto) {
		insertarMonto(monto.getOrganizationId(), monto.getDebitoId(), monto.getMontoArs(), monto.getMontoUsd(),
				monto.getArsPorUsd(), monto.getFijadoEn());
	}

	@Modifying
	@Query(value = """
			insert into debito_automatico_monto (organization_id, debito_id, monto_ars, monto_usd, ars_por_usd, fijado_en)
			values (:orgId, :debitoId, :ars, :usd, :arsPorUsd, :fijadoEn)
			""", nativeQuery = true)
	void insertarMonto(@Param("orgId") long organizationId, @Param("debitoId") long debitoId, @Param("ars") BigDecimal ars,
			@Param("usd") BigDecimal usd, @Param("arsPorUsd") BigDecimal arsPorUsd, @Param("fijadoEn") Instant fijadoEn);

	@Override
	@Query("""
			select count(m) > 0 from DebitoAutomaticoMonto m
			 where m.debitoId = :debitoId and m.montoArs = :monto
			""")
	boolean montoFijado(@Param("debitoId") long debitoId, @Param("monto") BigDecimal montoArs);

	@Override
	@Query("select d from DebitoAutomatico d where d.organizationId in :orgIds and " + VIVO)
	List<DebitoAutomatico> findVivosDe(@Param("orgIds") java.util.Collection<Long> organizationIds);
}
