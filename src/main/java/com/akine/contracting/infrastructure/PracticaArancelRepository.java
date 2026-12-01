package com.akine.contracting.infrastructure;

import com.akine.contracting.domain.PracticaArancel;
import com.akine.contracting.domain.port.CoberturaRepositoryPorts.PracticaArancelRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PracticaArancelRepository
		extends JpaRepository<PracticaArancel, Long>, PracticaArancelRepositoryPort {

	@Override
	@Query("""
			SELECT a FROM PracticaArancel a
			 WHERE a.organizationId = :organizationId
			   AND a.practicaId = :practicaId
			""")
	Optional<PracticaArancel> findByPractica(
			@Param("organizationId") Long organizationId,
			@Param("practicaId") Long practicaId);

	@Override
	@Query("""
			SELECT a FROM PracticaArancel a
			 WHERE a.organizationId = :organizationId
			 ORDER BY a.servicioId ASC, a.practicaId ASC
			""")
	List<PracticaArancel> findAllByOrganizacion(@Param("organizationId") Long organizationId);
}
