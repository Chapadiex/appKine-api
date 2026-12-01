package com.akine.contracting.infrastructure;

import com.akine.contracting.domain.ReglaCobertura;
import com.akine.contracting.domain.port.CoberturaRepositoryPorts.ReglaCoberturaRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReglaCoberturaRepository
		extends JpaRepository<ReglaCobertura, Long>, ReglaCoberturaRepositoryPort {

	@Override
	@Query("""
			SELECT r FROM ReglaCobertura r
			 WHERE r.id = :id
			   AND r.organizationId = :organizationId
			   AND r.financiadorId = :financiadorId
			""")
	Optional<ReglaCobertura> findByIdAndScope(
			@Param("id") Long id,
			@Param("organizationId") Long organizationId,
			@Param("financiadorId") Long financiadorId);

	@Override
	@Query("""
			SELECT r FROM ReglaCobertura r
			 WHERE r.organizationId = :organizationId
			   AND r.financiadorId = :financiadorId
			 ORDER BY r.vigenciaDesde DESC, r.id DESC
			""")
	List<ReglaCobertura> findAllByFinanciador(
			@Param("organizationId") Long organizationId,
			@Param("financiadorId") Long financiadorId);

	@Override
	@Query("""
			SELECT r FROM ReglaCobertura r
			 WHERE r.organizationId = :organizationId
			""")
	List<ReglaCobertura> findAllByOrganizacion(@Param("organizationId") Long organizationId);

	@Override
	@Query(value = """
			SELECT id FROM financiador
			 WHERE organization_id = :organizationId
			   AND id = :financiadorId
			 FOR UPDATE
			""", nativeQuery = true)
	Optional<Long> lockDelFinanciador(
			@Param("organizationId") long organizationId,
			@Param("financiadorId") long financiadorId);
}
