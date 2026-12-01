package com.akine.scheduling.infrastructure;

import com.akine.scheduling.domain.PoliticaDeAgenda;
import com.akine.scheduling.domain.port.SchedulingRepositoryPorts.PoliticaDeAgendaRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** Ver {@link PoliticaDeAgenda}. */
public interface PoliticaDeAgendaRepository
		extends JpaRepository<PoliticaDeAgenda, Long>, PoliticaDeAgendaRepositoryPort {

	@Override
	@Query("""
			SELECT p FROM PoliticaDeAgenda p
			 WHERE p.organizationId = :organizationId
			   AND p.consultorioId = :consultorioId
			""")
	Optional<PoliticaDeAgenda> findDeLaSede(
			@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId);

	@Override
	default PoliticaDeAgenda guardar(PoliticaDeAgenda politica) {
		return saveAndFlush(politica);
	}
}
