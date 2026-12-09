package com.akine.contracting.infrastructure;

import com.akine.contracting.domain.FinanciadorCatalogo;
import com.akine.contracting.domain.port.ContractingRepositoryPorts.FinanciadorCatalogoRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Acceso al catalogo GLOBAL de financiadores (V117, DP-43). Sin {@code organizationId}: la tabla
 * no lo tiene (ADR-0023). Nativa por el mismo motivo que {@code FinanciadorRepository.buscar}.
 */
public interface FinanciadorCatalogoRepository
		extends JpaRepository<FinanciadorCatalogo, Long>, FinanciadorCatalogoRepositoryPort {

	@Override
	@Query(value = """
			SELECT * FROM financiador_catalogo
			 WHERE (:activoFiltro = -1 OR active = (:activoFiltro = 1))
			   AND (CAST(:tipo AS varchar) IS NULL OR tipo = :tipo)
			   AND (nombre LIKE :patron OR codigo LIKE :patron OR cuit LIKE :patron
			        OR deactivation_reason LIKE :patron
			        OR EXISTS (SELECT 1 FROM plan_catalogo p
			                    WHERE p.financiador_catalogo_id = financiador_catalogo.id
			                      AND (p.nombre LIKE :patron OR p.codigo LIKE :patron
			                           OR p.deactivation_reason LIKE :patron
			                           OR CAST(p.vigencia_desde AS varchar) LIKE :patron
			                           OR CAST(p.vigencia_hasta AS varchar) LIKE :patron)))
			 ORDER BY nombre ASC
			""", nativeQuery = true)
	List<FinanciadorCatalogo> buscar(
			@Param("patron") String patron,
			@Param("activoFiltro") int activoFiltro,
			@Param("tipo") String tipo);
}
