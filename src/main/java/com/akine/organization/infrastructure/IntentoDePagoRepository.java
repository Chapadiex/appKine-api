package com.akine.organization.infrastructure;

import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Intentos de pago con Mercado Pago (V62). */
public interface IntentoDePagoRepository
		extends JpaRepository<IntentoDePago, Long>, IntentoDePagoRepositoryPort {

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from IntentoDePago i where i.referencia = :referencia")
	Optional<IntentoDePago> findByReferenciaForUpdate(@Param("referencia") UUID referencia);

	@Override
	@Query("""
			select i from IntentoDePago i
			 where i.origen = com.akine.organization.domain.OrigenDeIntento.CENTRO
			   and i.organizationId = :orgId and i.idempotencyKey = :clave
			""")
	Optional<IntentoDePago> findByOrganizationIdAndIdempotencyKey(@Param("orgId") long organizationId,
			@Param("clave") String idempotencyKey);

	@Override
	@Query("""
			select i from IntentoDePago i
			 where i.origen = com.akine.organization.domain.OrigenDeIntento.COMPRA and i.idempotencyKey = :clave
			""")
	Optional<IntentoDePago> findCompraByIdempotencyKey(@Param("clave") String idempotencyKey);

	@Override
	@Query("""
			select i from IntentoDePago i
			 where i.origen = com.akine.organization.domain.OrigenDeIntento.COMPRA and i.referencia = :referencia
			""")
	Optional<IntentoDePago> findCompraByReferencia(@Param("referencia") UUID referencia);

	/**
	 * Por el intento y no por el centro: un intento de compra directa no tiene centro hasta
	 * acreditarse, y el id del intento ya es unico.
	 */
	@Override
	@Query(value = """
			select exists (select 1 from audit_event
			                where event_type = :evento and entity_type = 'IntentoDePago'
			                  and entity_id = :intentoId and details ->> 'pagoMpId' = :pagoMpId)
			""", nativeQuery = true)
	boolean existeAuditoriaDePago(@Param("intentoId") long intentoId, @Param("evento") String evento,
			@Param("pagoMpId") String pagoMpId);

	/**
	 * Dos consultas y no una con {@code :estado is null}: PostgreSQL no tipa ese parametro nulo.
	 * Left join con el centro y con la compra: un intento de compra directa todavia no tiene centro.
	 */
	@Override
	default Page<IntentoDePago> buscar(EstadoDeIntento estado, String q, Instant trabadasAntesDe, Pageable pageable) {
		String patron = TextoDeBusqueda.hay(q) ? TextoDeBusqueda.patronLike(q) : "%";
		if (estado == null) {
			return buscarTodos(patron, pageable);
		}
		if (estado == EstadoDeIntento.A_REVISAR) {
			return buscarARevisar(patron, EstadoDeCompra.PROVISIONANDO, trabadasAntesDe, pageable);
		}
		return buscarPorEstado(estado, patron, pageable);
	}

	@Query(value = """
			select i from IntentoDePago i
			  left join Organization o on o.id = i.organizationId
			  left join CompraDirecta c on c.intentoId = i.id
			 where (coalesce(o.name, c.nombreCentro) like :patron
			        or i.motivoRevision like :patron
			        or lower(cast(i.referencia as string)) like lower(:patron)
			        or exists (select 1 from Plan pl where pl.code = i.planCode
			                    and (pl.name like :patron or pl.code like :patron)))
			 order by i.createdAt desc, i.id desc
			""", countQuery = """
			select count(i) from IntentoDePago i
			  left join Organization o on o.id = i.organizationId
			  left join CompraDirecta c on c.intentoId = i.id
			 where (coalesce(o.name, c.nombreCentro) like :patron
			        or i.motivoRevision like :patron
			        or lower(cast(i.referencia as string)) like lower(:patron)
			        or exists (select 1 from Plan pl where pl.code = i.planCode
			                    and (pl.name like :patron or pl.code like :patron)))
			""")
	Page<IntentoDePago> buscarTodos(@Param("patron") String patron, Pageable pageable);

	@Query(value = """
			select i from IntentoDePago i
			  left join Organization o on o.id = i.organizationId
			  left join CompraDirecta c on c.intentoId = i.id
			 where i.estado = :estado and (coalesce(o.name, c.nombreCentro) like :patron
			        or i.motivoRevision like :patron
			        or lower(cast(i.referencia as string)) like lower(:patron)
			        or exists (select 1 from Plan pl where pl.code = i.planCode
			                    and (pl.name like :patron or pl.code like :patron)))
			 order by i.createdAt desc, i.id desc
			""", countQuery = """
			select count(i) from IntentoDePago i
			  left join Organization o on o.id = i.organizationId
			  left join CompraDirecta c on c.intentoId = i.id
			 where i.estado = :estado and (coalesce(o.name, c.nombreCentro) like :patron
			        or i.motivoRevision like :patron
			        or lower(cast(i.referencia as string)) like lower(:patron)
			        or exists (select 1 from Plan pl where pl.code = i.planCode
			                    and (pl.name like :patron or pl.code like :patron)))
			""")
	Page<IntentoDePago> buscarPorEstado(@Param("estado") EstadoDeIntento estado,
			@Param("patron") String patron, Pageable pageable);

	@Query(value = """
			select i from IntentoDePago i
			  left join Organization o on o.id = i.organizationId
			  left join CompraDirecta c on c.intentoId = i.id
			 where (i.estado = com.akine.organization.domain.EstadoDeIntento.A_REVISAR
			        or (c.estado = :provisionando and c.updatedAt < :antesDe))
			   and (coalesce(o.name, c.nombreCentro) like :patron
			        or i.motivoRevision like :patron
			        or lower(cast(i.referencia as string)) like lower(:patron)
			        or exists (select 1 from Plan pl where pl.code = i.planCode
			                    and (pl.name like :patron or pl.code like :patron)))
			 order by i.createdAt desc, i.id desc
			""", countQuery = """
			select count(i) from IntentoDePago i
			  left join Organization o on o.id = i.organizationId
			  left join CompraDirecta c on c.intentoId = i.id
			 where (i.estado = com.akine.organization.domain.EstadoDeIntento.A_REVISAR
			        or (c.estado = :provisionando and c.updatedAt < :antesDe))
			   and (coalesce(o.name, c.nombreCentro) like :patron
			        or i.motivoRevision like :patron
			        or lower(cast(i.referencia as string)) like lower(:patron)
			        or exists (select 1 from Plan pl where pl.code = i.planCode
			                    and (pl.name like :patron or pl.code like :patron)))
			""")
	Page<IntentoDePago> buscarARevisar(@Param("patron") String patron,
			@Param("provisionando") EstadoDeCompra provisionando, @Param("antesDe") Instant antesDe,
			Pageable pageable);

	@Override
	@Query("""
			select count(i) > 0 from IntentoDePago i
			 where i.origen = com.akine.organization.domain.OrigenDeIntento.CENTRO
			   and i.organizationId = :orgId and i.debitoId is null
			   and ((i.estado = com.akine.organization.domain.EstadoDeIntento.CREADO and i.expiraEn > :ahora)
			        or i.estado = com.akine.organization.domain.EstadoDeIntento.PENDIENTE)
			""")
	boolean existeAbierto(@Param("orgId") long organizationId, @Param("ahora") Instant ahora);

	@Override
	@Query("select i.referencia from IntentoDePago i where i.pagoMpId = :pagoMpId")
	Optional<UUID> referenciaPorPagoMpId(@Param("pagoMpId") String pagoMpId);
}
