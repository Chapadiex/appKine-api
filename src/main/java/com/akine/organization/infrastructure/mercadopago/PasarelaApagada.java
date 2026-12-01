package com.akine.organization.infrastructure.mercadopago;

import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.domain.exception.PagoNoDisponibleException;

import java.util.Optional;
import java.util.UUID;

/**
 * La pasarela cuando {@code akine.pago.mercadopago.enabled = false}: las operaciones de pago
 * responden 404 antes de llegar aca. Existe para que el bean siempre este, igual que
 * {@code GeocodificadorApagado}.
 */
public final class PasarelaApagada implements PasarelaDePago {

	@Override
	public boolean habilitada() {
		return false;
	}

	@Override
	public PreferenciaCreada crearPreferencia(SolicitudDePreferencia solicitud) {
		throw new PagoNoDisponibleException("El pago en linea esta apagado en este despliegue");
	}

	@Override
	public Optional<PagoInformado> consultarPago(String pagoId) {
		return Optional.empty();
	}

	@Override
	public Optional<PagoInformado> buscarPorReferencia(UUID referencia) {
		return Optional.empty();
	}
}
