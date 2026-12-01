package com.akine.clinical.infrastructure;

import com.akine.clinical.domain.Diagnostico;
import com.akine.clinical.domain.port.ClinicalRepositoryPorts.DiagnosticoRepositoryPort;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Persistencia de {@link Diagnostico}. Nativas para filtrar por la columna generada
 * {@code owner_key}, nunca por {@code organization_id} (ADR-0021): asi las globales entran con
 * {@code owner_key = 0}.
 */
public interface DiagnosticoRepository extends JpaRepository<Diagnostico, Long>, DiagnosticoRepositoryPort {

	@Override
	@Query(value = """
			SELECT * FROM diagnostico
			 WHERE owner_key IN (0, :organizationId) AND active
			 ORDER BY nombre, id
			""", nativeQuery = true)
	List<Diagnostico> visibles(@Param("organizationId") long organizationId);

	@Override
	@Query(value = """
			SELECT * FROM diagnostico
			 WHERE owner_key IN (0, :organizationId) AND id = :id AND active
			""", nativeQuery = true)
	Optional<Diagnostico> buscarVisible(@Param("organizationId") long organizationId, @Param("id") long id);

	/** La global gana si existe en los dos duenos: ORDER BY owner_key. */
	@Override
	@Query(value = """
			SELECT * FROM diagnostico
			 WHERE owner_key IN (0, :organizationId) AND nombre_normalizado = :normalizado AND active
			 ORDER BY owner_key
			 LIMIT 1
			""", nativeQuery = true)
	Optional<Diagnostico> buscarVisiblePorNormalizado(
			@Param("organizationId") long organizationId, @Param("normalizado") String normalizado);
}
