package com.akine.billing.infrastructure;

import java.time.Instant;
import java.util.Optional;

import com.akine.billing.application.Cotizacion;
import com.akine.billing.application.CotizadorDeAtencion;
import com.akine.scheduling.spi.ImporteDeRecepcionProbe;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Le dice a la recepcion cuanto paga el paciente con cobertura (RQ-REC-02), con la misma regla
 * que el devengo del cierre: {@link CotizadorDeAtencion}. La dependencia queda
 * {@code billing -> scheduling}, en el sentido que ya existia.
 */
@Component
public class ImporteDeRecepcionEnCotizador implements ImporteDeRecepcionProbe {

	private static final Logger log = LoggerFactory.getLogger(ImporteDeRecepcionEnCotizador.class);

	private final CotizadorDeAtencion cotizador;

	public ImporteDeRecepcionEnCotizador(CotizadorDeAtencion cotizador) {
		this.cotizador = cotizador;
	}

	@Override
	public Optional<ImporteDeRecepcion> conCobertura(
			long organizationId, long consultorioId, long personaId, long ofertaId,
			Long coberturaId, Instant momento) {

		try {
			Cotizacion cotizacion = cotizador.cotizarEnLaSede(
					organizationId, consultorioId, personaId, ofertaId, coberturaId, momento);
			return Optional.of(new ImporteDeRecepcion(
					cotizacion.aCobrarAlPaciente(), cotizacion.moneda(),
					Cotizacion.PARTICULAR.equals(cotizacion.condicion())));
		}
		catch (IllegalArgumentException ex) {
			// La oferta dejo de ser de la sede: la recepcion sigue, sin importe sugerido.
			log.warn("No se pudo cotizar la recepcion: ofertaId={} consultorioId={}", ofertaId, consultorioId);
			return Optional.empty();
		}
	}
}
