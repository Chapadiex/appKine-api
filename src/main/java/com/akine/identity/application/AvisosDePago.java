package com.akine.identity.application;

import com.akine.notification.spi.NotificationEnqueueCommand;
import com.akine.notification.spi.NotificationOutbox;
import com.akine.notification.spi.NotificationType;
import com.akine.organization.spi.PagoARevisar;
import com.akine.organization.spi.PlatformAdminRoster;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Correo a la plataforma cuando un pago de Mercado Pago necesita revision (27/11/2026, spec §6.3,
 * §6.5 y §10). Vive en {@code identity} por lo mismo que {@link AvisosDePruebaGratis}: es quien
 * conoce los correos y puede depender de {@code organization} y de {@code notification}.
 *
 * <p>Escucha despues del commit, en su propia transaccion y sin propagar fallos (ver el metodo).
 * <p>La clave del outbox lleva el intento, el motivo y la cuenta: la misma notificacion repetida no encola dos veces.
 */
@Service
public class AvisosDePago {

	private static final Logger log = LoggerFactory.getLogger(AvisosDePago.class);

	private final NotificationOutbox outbox;
	private final PlatformAdminRoster plataforma;
	private final AccountIdentityDirectory cuentas;

	public AvisosDePago(NotificationOutbox outbox, PlatformAdminRoster plataforma,
			AccountIdentityDirectory cuentas) {
		this.outbox = outbox;
		this.plataforma = plataforma;
		this.cuentas = cuentas;
	}

	/**
	 * Despues del commit y en una transaccion propia: el aviso nunca puede deshacer la transicion
	 * del pago (con la plata ya movida, un fallo aca haria que Mercado Pago reintente para siempre).
	 * Cualquier fallo se registra y no se propaga; la bandeja de Pagos sigue siendo la fuente de verdad.
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void alQuedarARevisar(PagoARevisar pago) {
		try {
			avisar(pago);
		} catch (RuntimeException falla) {
			log.warn("No se pudo encolar el aviso de pago a revisar: referencia={} motivo={}", pago.referencia(),
					falla.getMessage());
		}
	}

	private void avisar(PagoARevisar pago) {
		String motivo = pago.motivo().length() > 200 ? pago.motivo().substring(0, 200) : pago.motivo();
		for (AccountIdentity cuenta : AvisosDePruebaGratis.identidades(cuentas,
				plataforma.cuentasConRolDePlataforma(Instant.now()))) {
			Map<String, String> datos = new LinkedHashMap<>();
			agregar(datos, "nombre", AvisosDePruebaGratis.primerNombre(cuenta), pago);
			// El nombre del centro lo elige el centro: uno como "Secretaria de ..." no pasa el filtro
			// de secretos. Se omite el dato rechazado y la plantilla cae a su texto neutro, igual que
			// en AvisosDeClase (defecto 18 del 06/10).
			agregar(datos, "organizacionNombre", pago.nombreCentro(), pago);
			agregar(datos, "pagoMotivo", motivo, pago);
			agregar(datos, "pagoEstado", pago.estado(), pago);
			outbox.enqueue(new NotificationEnqueueCommand(NotificationType.PAGO_A_REVISAR, cuenta.email(),
					"pago-a-revisar-" + pago.referencia() + "-" + pago.estado() + "-"
							+ Integer.toHexString(pago.motivo().hashCode()) + "-" + cuenta.accountId(),
					pago.organizationId(), null, datos));
		}
	}

	private void agregar(Map<String, String> datos, String clave, String valor, PagoARevisar pago) {
		if (valor == null) {
			return;
		}
		try {
			outbox.validarDatosDeRender(Map.of(clave, valor));
			datos.put(clave, valor);
		} catch (IllegalArgumentException rechazado) {
			log.warn("Dato de render omitido en PAGO_A_REVISAR: clave={} referencia={}", clave, pago.referencia());
		}
	}
}
