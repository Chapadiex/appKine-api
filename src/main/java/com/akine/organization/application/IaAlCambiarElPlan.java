package com.akine.organization.application;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Si el centro deja de tener IA integrada, limpia su credencial de plataforma <b>despues del commit</b> del
 * cambio de contratacion: la llamada a la Admin API es de red y un fallo no puede romper ni demorar la
 * transaccion del cobro o del plan. {@link IaDePlataformaService#alDejarDeSerIncluida} no lanza.
 */
@Component
class IaAlCambiarElPlan {

	private final IaDePlataformaService iaDePlataforma;

	IaAlCambiarElPlan(IaDePlataformaService iaDePlataforma) {
		this.iaDePlataforma = iaDePlataforma;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void alCambiarLosAdicionales(AdicionalesCambiados cambio) {
		if (IaDePlataformaService.dejoDeSerIncluida(cambio.antes(), cambio.despues())) {
			iaDePlataforma.alDejarDeSerIncluida(cambio.organizationId());
		}
	}
}
