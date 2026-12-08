package com.akine.organization.infrastructure.arca;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.akine.organization.application.ServicioArca;
import com.akine.organization.domain.port.ArcaSimuladaNumeroPort;
import com.akine.organization.spi.AmbienteArca;

/**
 * ARCA simulada: responde como WSAA y WSFEv1 sin salir a la red, para usar AKINE sin certificado ni
 * homologacion (decision del usuario del 07/12/2026). Lleva su propio registro de comprobantes en
 * {@code arca_simulada_numero}, por CUIT como ARCA, asi la emision numera igual que contra la real.
 */
public class ArcaSimulada implements ServicioArca {

	private final ArcaSimuladaNumeroPort numeros;

	public ArcaSimulada(ArcaSimuladaNumeroPort numeros) {
		this.numeros = numeros;
	}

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
		return numeros.ultimo(cuit, puntoVenta, tipoComprobante);
	}

	/**
	 * CAE de 14 digitos que se deriva del comprobante (el mismo comprobante, el mismo CAE), y vence a
	 * los diez dias como uno de servicios. La numeracion la lleva {@code organization_arca_numero}.
	 */
	@Override
	public Cae solicitarCae(AmbienteArca ambiente, Ticket ticket, String cuit, Comprobante comprobante) {
		long semilla = (cuit + "-" + comprobante.puntoVenta() + "-" + comprobante.tipoComprobante() + "-"
				+ comprobante.numero()).hashCode() & 0xffffffffL;
		String cae = "7" + String.format("%013d", Math.floorMod(semilla * 2654435761L, 10_000_000_000_000L));
		numeros.registrar(cuit, comprobante.puntoVenta(), comprobante.tipoComprobante(), comprobante.numero());
		LocalDate fecha = comprobante.fecha();
		return new Cae(cae, fecha.plusDays(10));
	}
}
