package com.akine.organization.infrastructure;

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

import java.util.Optional;
import java.util.UUID;

/** Intentos de pago con Mercado Pago (V55). */
public interface IntentoDePagoRepository
		extends JpaRepository<IntentoDePago, Long>, IntentoDePagoRepositoryPort {

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from IntentoDePago i where i.referencia = :referencia")
	Optional<IntentoDePago> findByReferenciaForUpdate(@Param("referencia") UUID referencia);

	@Override
	@Query(value = """
			select exists (select 1 from audit_event
			                where organization_id = :orgId and event_type = :evento and entity_type = 'IntentoDePago'
			                  and entity_id = :intentoId and details ->> 'pagoMpId' = :pagoMpId)
			""", nativeQuery = true)
	boolean existeAuditoriaDePago(@Param("orgId") long organizationId, @Param("intentoId") long intentoId,
			@Param("evento") String evento,
			@Param("pagoMpId") String pagoMpId);

	/** Dos consultas y no una con {@code :estado is null}: PostgreSQL no tipa ese parametro nulo. */
	@Override
	default Page<IntentoDePago> buscar(EstadoDeIntento estado, String q, Pageable pageable) {
		String patron = TextoDeBusqueda.hay(q) ? TextoDeBusqueda.patronLike(q) : "%";
		return estado == null ? buscarTodos(patron, pageable) : buscarPorEstado(estado, patron, pageable);
	}

	@Query("""
			select i from IntentoDePago i, Organization o
			 where o.id = i.organizationId and o.name like :patron
			 order by i.createdAt desc, i.id desc
			""")
	Page<IntentoDePago> buscarTodos(@Param("patron") String patron, Pageable pageable);

	@Query("""
			select i from IntentoDePago i, Organization o
			 where o.id = i.organizationId and i.estado = :estado and o.name like :patron
			 order by i.createdAt desc, i.id desc
			""")
	Page<IntentoDePago> buscarPorEstado(@Param("estado") EstadoDeIntento estado,
			@Param("patron") String patron, Pageable pageable);
}
