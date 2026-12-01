package com.akine.person.infrastructure;

import com.akine.person.domain.DocumentoDePrestacion;
import com.akine.person.domain.port.PersonRepositoryPorts.DocumentoDePrestacionRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Documentos de prestacion (RQ-REC-09..13). Las dos consultas llevan {@code organizationId} y
 * {@code personaId}, como el resto del modulo: ninguna resuelve por id pelado.
 */
public interface DocumentoDePrestacionRepository
		extends JpaRepository<DocumentoDePrestacion, Long>, DocumentoDePrestacionRepositoryPort {

	@Override
	@Query("""
			SELECT d FROM DocumentoDePrestacion d
			 WHERE d.organizationId = :organizationId
			   AND d.personaId = :personaId
			   AND d.id = :documentoId
			""")
	Optional<DocumentoDePrestacion> buscarDeLaPersona(
			@Param("organizationId") Long organizationId,
			@Param("personaId") Long personaId,
			@Param("documentoId") Long documentoId);

	@Override
	@Query("""
			SELECT d FROM DocumentoDePrestacion d
			 WHERE d.organizationId = :organizationId
			   AND d.personaId = :personaId
			   AND d.active = true
			 ORDER BY d.cargadoEn DESC, d.id DESC
			""")
	List<DocumentoDePrestacion> activosDeLaPersona(
			@Param("organizationId") Long organizationId, @Param("personaId") Long personaId);
}
