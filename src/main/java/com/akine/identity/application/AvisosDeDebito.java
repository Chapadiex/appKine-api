package com.akine.identity.application;

import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.notification.spi.NotificationEnqueueCommand;
import com.akine.notification.spi.NotificationOutbox;
import com.akine.notification.spi.NotificationType;
import com.akine.organization.spi.AvisoDeDebitoAutomatico;
import com.akine.organization.spi.PruebasGratis;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Correos del debito automatico a los administradores del centro (01/12/2026): un cobro rechazado
 * o la cancelacion por Mercado Pago. Igual que {@link AvisosDePago}: despues del commit, en su
 * propia transaccion y sin propagar fallos.
 */
@Service
public class AvisosDeDebito {

	private static final Logger log = LoggerFactory.getLogger(AvisosDeDebito.class);

	private final NotificationOutbox outbox;
	private final PruebasGratis centros;
	private final AccountIdentityDirectory cuentas;

	public AvisosDeDebito(NotificationOutbox outbox, PruebasGratis centros, AccountIdentityDirectory cuentas) {
		this.outbox = outbox;
		this.centros = centros;
		this.cuentas = cuentas;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void alAvisar(AvisoDeDebitoAutomatico aviso) {
		try {
			avisar(aviso);
		} catch (RuntimeException falla) {
			log.warn("No se pudo encolar el aviso del debito automatico: centro={} tipo={} motivo={}",
					aviso.organizationId(), aviso.tipo(), falla.getMessage());
		}
	}

	private void avisar(AvisoDeDebitoAutomatico aviso) {
		NotificationType tipo = aviso.tipo() == AvisoDeDebitoAutomatico.Tipo.COBRO_RECHAZADO
				? NotificationType.DEBITO_AUTOMATICO_RECHAZADO : NotificationType.DEBITO_AUTOMATICO_CANCELADO;
		for (AccountIdentity cuenta : AvisosDePruebaGratis.identidades(cuentas,
				centros.administradores(aviso.organizationId()))) {
			Map<String, String> datos = new LinkedHashMap<>();
			String nombre = AvisosDePruebaGratis.primerNombre(cuenta);
			if (nombre != null) {
				datos.put("nombre", nombre);
			}
			if (aviso.nombreCentro() != null) {
				try {
					outbox.validarDatosDeRender(Map.of("organizacionNombre", aviso.nombreCentro()));
					datos.put("organizacionNombre", aviso.nombreCentro());
				} catch (IllegalArgumentException rechazado) {
					log.warn("Dato de render omitido en {}: centro={}", tipo, aviso.organizationId());
				}
			}
			outbox.enqueue(new NotificationEnqueueCommand(tipo, cuenta.email(),
					"debito-" + aviso.tipo().name().toLowerCase(java.util.Locale.ROOT) + "-" + aviso.clave() + "-" + cuenta.accountId(),
					aviso.organizationId(), null, datos));
		}
	}
}
