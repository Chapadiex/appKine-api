package com.akine.organization.infrastructure.arca;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.akine.organization.application.ServicioArca;
import com.akine.organization.spi.AmbienteArca;

/**
 * ARCA simulada: responde como WSAA y WSFEv1 sin salir a la red, para usar AKINE sin certificado ni
 * homologacion (decision del usuario del 07/12/2026). Mientras no haya emision, ningun punto de venta
 * tiene comprobantes: el ultimo autorizado es 0.
 */
public class ArcaSimulada implements ServicioArca {

	@Override
	public boolean atiende(AmbienteArca ambiente) {
		return ambiente == AmbienteArca.SIMULADO;
	}

	@Override
	public Ticket acceder(AmbienteArca ambiente, Credencial credencial) {
		return new Ticket("simulado-" + UUID.randomUUID(), "simulado", Instant.now().plus(12, ChronoUnit.HOURS));
	}

	@Override
	public void verificarServicio(AmbienteArca ambiente) {
		// Siempre disponible.
	}

	@Override
	public long ultimoAutorizado(AmbienteArca ambiente, Ticket ticket, String cuit, int puntoVenta,
			int tipoComprobante) {
		return 0L;
	}
}
