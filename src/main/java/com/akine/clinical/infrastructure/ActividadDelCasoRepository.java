package com.akine.clinical.infrastructure;

import com.akine.clinical.domain.ActividadDelCaso;
import com.akine.clinical.domain.port.SeguimientoDelCasoPorts.ActividadDelCasoRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ActividadDelCasoRepository
		extends JpaRepository<ActividadDelCaso, Long>, ActividadDelCasoRepositoryPort {

	@Override
	@Query("""
			SELECT a FROM ActividadDelCaso a
			 WHERE a.organizationId = :organizationId
			   AND a.id = :actividadId
			""")
	Optional<ActividadDelCaso> buscarPorId(
			@Param("organizationId") long organizationId,
			@Param("actividadId") long actividadId);

	@Override
	@Query("""
			SELECT a FROM ActividadDelCaso a
			 WHERE a.organizationId = :organizationId
			   AND a.casoId = :casoId
			   AND a.deletedAt IS NULL
			 ORDER BY a.orden ASC, a.id ASC
			""")
	List<ActividadDelCaso> vivasDelCaso(
			@Param("organizationId") long organizationId,
			@Param("casoId") long casoId);

	@Override
	@Query("""
			SELECT a FROM ActividadDelCaso a
			 WHERE a.organizationId = :organizationId
			   AND a.casoId = :casoId
			 ORDER BY a.orden ASC, a.id ASC
			""")
	List<ActividadDelCaso> todasDelCaso(
			@Param("organizationId") long organizationId,
			@Param("casoId") long casoId);
}
