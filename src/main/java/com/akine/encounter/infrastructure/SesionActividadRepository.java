package com.akine.encounter.infrastructure;

import com.akine.encounter.domain.SesionActividad;
import com.akine.encounter.domain.ValorDeActividadEnSesion;
import com.akine.encounter.domain.port.SesionActividadRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SesionActividadRepository
		extends JpaRepository<SesionActividad, Long>, SesionActividadRepositoryPort {

	@Override
	@Query("""
			SELECT a FROM SesionActividad a
			 WHERE a.organizationId = :organizationId
			   AND a.sesionId = :sesionId
			 ORDER BY a.actividadId ASC
			""")
	List<SesionActividad> listarDeSesion(
			@Param("organizationId") long organizationId,
			@Param("sesionId") long sesionId);

	@Override
	@Query("""
			SELECT new com.akine.encounter.domain.ValorDeActividadEnSesion(
			       a.actividadId, s.id, s.numeroEnCaso, s.iniciadaEn, a.valor)
			  FROM SesionActividad a, Sesion s
			 WHERE s.id = a.sesionId
			   AND a.organizationId = :organizationId
			   AND s.organizationId = :organizationId
			   AND s.casoId = :casoId
			   AND s.deletedAt IS NULL
			   AND s.estado = com.akine.encounter.domain.EstadoSesion.CERRADA
			 ORDER BY s.iniciadaEn ASC, s.id ASC, a.actividadId ASC
			""")
	List<ValorDeActividadEnSesion> serieDelCaso(
			@Param("organizationId") long organizationId,
			@Param("casoId") long casoId);
}
