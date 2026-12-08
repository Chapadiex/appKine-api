package com.akine.billing.application;

import com.akine.organization.spi.ArcaDelCentro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lo que la facturacion hace sola (docs/diseno/AKINE-arca-facturas.md §4): factura todo cobro nuevo
 * cuando el centro tiene ARCA lista (desde el 08/12/2026, siempre: el interruptor del centro ya no
 * decide), y emite la nota de credito del cobro anulado que tenia factura, siempre. Corre
 * despues del commit y nada de lo que pase aca vuelve atras el cobro: una falla queda en el
 * comprobante (rechazado, con su motivo) o en el log, y se reintenta desde la pantalla.
 */
@Component
class FacturacionAutomatica {

	private static final Logger log = LoggerFactory.getLogger(FacturacionAutomatica.class);

	private final FacturacionDeCobros facturacion;
	private final ArcaDelCentro arca;
	private final CajaAcceso acceso;

	FacturacionAutomatica(FacturacionDeCobros facturacion, ArcaDelCentro arca, CajaAcceso acceso) {
		this.facturacion = facturacion;
		this.arca = arca;
		this.acceso = acceso;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void alRegistrar(CobroRegistrado evento) {
		try {
			boolean automatica = arca.emisor(evento.organizationId())
					.filter(ArcaDelCentro.Emisor::lista).isPresent();
			if (automatica) {
				facturacion.emitirFactura(acceso.exigirSedeDelTenant(evento.organizationId(), evento.consultorioId()),
						evento.cobroId(), evento.cuentaId());
			}
		}
		catch (RuntimeException falla) {
			log.warn("No se pudo facturar el cobro {}: {}", evento.cobroId(), falla.toString());
		}
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	void alAnular(CobroAnulado evento) {
		try {
			facturacion.cancelarFactura(acceso.exigirSedeDelTenant(evento.organizationId(), evento.consultorioId()),
					evento.cobroId(), evento.cuentaId());
		}
		catch (RuntimeException falla) {
			log.warn("No se pudo emitir la nota de credito del cobro {}: {}", evento.cobroId(), falla.toString());
		}
	}
}
