package com.akine.clinical.infrastructure;

import com.akine.clinical.domain.MetaDelCaso;
import com.akine.clinical.domain.port.SeguimientoDelCasoPorts.MetaDelCasoRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MetaDelCasoRepository
		extends JpaRepository<MetaDelCaso, Long>, MetaDelCasoRepositoryPort {

	@Override
	@Query("""
			SELECT m FROM MetaDelCaso m
			 WHERE m.organizationId = :organizationId
			   AND m.casoId = :casoId
			   AND m.id = :metaId
			   AND m.deletedAt IS NULL
			""")
	Optional<MetaDelCaso> buscar(
			@Param("organizationId") long organizationId,
			@Param("casoId") long casoId,
			@Param("metaId") long metaId);

	@Override
	@Query("""
			SELECT m FROM MetaDelCaso m
			 WHERE m.organizationId = :organizationId
			   AND m.casoId = :casoId
			   AND m.deletedAt IS NULL
			 ORDER BY m.definicionId ASC, m.lateralidad ASC, m.id ASC
			""")
	List<MetaDelCaso> vivasDelCaso(
			@Param("organizationId") long organizationId,
			@Param("casoId") long casoId);
}
