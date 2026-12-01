package com.akine.organization.infrastructure;

import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.port.CompraDirectaRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

/** Compras directas desde la landing (V62, tramo B). Global: sin organization_id hasta el alta. */
public interface CompraDirectaRepository extends JpaRepository<CompraDirecta, Long>, CompraDirectaRepositoryPort {

	@Override
	@Modifying
	@Query(value = """
			update compra_directa set updated_at = :ahora
			 where id = :id and estado = 'PROVISIONANDO' and updated_at < :antesDe
			""", nativeQuery = true)
	int marcarRelanzamiento(@Param("id") long id, @Param("antesDe") Instant antesDe, @Param("ahora") Instant ahora);

	@Override
	@Query(value = "select count(*) from compra_directa where estado = 'PROVISIONANDO' and updated_at < :antesDe",
			nativeQuery = true)
	long contarTrabadas(@Param("antesDe") Instant antesDe);
}
