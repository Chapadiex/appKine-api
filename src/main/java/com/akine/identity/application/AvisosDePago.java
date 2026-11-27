package com.akine.identity.application;

import com.akine.notification.spi.NotificationEnqueueCommand;
import com.akine.notification.spi.NotificationOutbox;
import com.akine.notification.spi.NotificationType;
import com.akine.organization.spi.PagoARevisar;
import com.akine.organization.spi.PlatformAdminRoster;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Correo a la plataforma cuando un pago de Mercado Pago necesita revision (27/11/2026, spec §6.3,
 * §6.5 y §10). Vive en {@code identity} por lo mismo que {@link AvisosDePruebaGratis}: es quien
 * conoce los correos y puede depender de {@code organization} y de {@code notification}.
 *
 * <p>Escucha en la misma transaccion que guarda el cambio (como el aviso de pedidos de prueba): si
 * esa transaccion se revierte, la fila del outbox tambien. La clave del outbox lleva el intento, el
 * motivo y la cuenta: la misma notificacion repetida no encola dos veces.
 */
@Service
public class AvisosDePago {

	private final NotificationOutbox outbox;
	private final PlatformAdminRoster plataforma;
	private final AccountIdentityDirectory cuentas;

	public AvisosDePago(NotificationOutbox outbox, PlatformAdminRoster plataforma,
			AccountIdentityDirectory cuentas) {
		this.outbox = outbox;
		this.plataforma = plataforma;
		this.cuentas = cuentas;
	}

	@EventListener
	public void alQuedarARevisar(PagoARevisar pago) {
		for (AccountIdentity cuenta : AvisosDePruebaGratis.identidades(cuentas,
				plataforma.cuentasConRolDePlataforma(Instant.now()))) {
			Map<String, String> datos = new LinkedHashMap<>();
			if (AvisosDePruebaGratis.primerNombre(cuenta) != null) {
				datos.put("nombre", AvisosDePruebaGratis.primerNombre(cuenta));
			}
			datos.put("organizacionNombre", pago.nombreCentro());
			datos.put("pagoMotivo", pago.motivo().length() > 200 ? pago.motivo().substring(0, 200) : pago.motivo());
			datos.put("pagoEstado", pago.estado());
			outbox.enqueue(new NotificationEnqueueCommand(NotificationType.PAGO_A_REVISAR, cuenta.email(),
					"pago-a-revisar-" + pago.referencia() + "-" + pago.estado() + "-"
							+ Integer.toHexString(pago.motivo().hashCode()) + "-" + cuenta.accountId(),
					pago.organizationId(), null, datos));
		}
	}
}
