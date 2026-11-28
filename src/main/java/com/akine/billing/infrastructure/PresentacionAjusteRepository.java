package com.akine.billing.infrastructure;

import com.akine.billing.domain.PresentacionAjuste;
import com.akine.billing.domain.port.PresentacionAjusteRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** Ver {@link PresentacionAjuste}. */
public interface PresentacionAjusteRepository
		extends JpaRepository<PresentacionAjuste, Long>, PresentacionAjusteRepositoryPort {

	@Override
	default PresentacionAjuste guardar(PresentacionAjuste ajuste) {
		return saveAndFlush(ajuste);
	}

	@Override
	@Query("""
			SELECT a FROM PresentacionAjuste a
			 WHERE a.organizationId = :organizationId
			   AND a.presentacionId = :presentacionId
			 ORDER BY a.registradoEn ASC, a.id ASC
			""")
	List<PresentacionAjuste> findDeLaPresentacion(
			@Param("organizationId") long organizationId,
			@Param("presentacionId") long presentacionId);
}
