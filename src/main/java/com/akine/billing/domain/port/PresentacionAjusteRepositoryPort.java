package com.akine.billing.domain.port;

import com.akine.billing.domain.PresentacionAjuste;

import java.util.List;

/** Retenciones y descuentos de una liquidacion (V59). Solo alta y lectura. */
public interface PresentacionAjusteRepositoryPort {

	PresentacionAjuste guardar(PresentacionAjuste ajuste);

	/** Los de una liquidacion, del mas viejo al mas nuevo. */
	List<PresentacionAjuste> findDeLaPresentacion(long organizationId, long presentacionId);
}
