package com.akine.billing.infrastructure;

import java.math.BigDecimal;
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
			boolean particular = Cotizacion.PARTICULAR.equals(cotizacion.condicion());
			// El desglose de la cuenta: con cobertura, lo que paga la obra social y el total que
			// suman las dos partes (lo mismo que el cierre devenga en dos obligaciones).
			BigDecimal cobertura = particular ? null : cotizacion.importeFinanciador();
			BigDecimal total = particular
					? cotizacion.aCobrarAlPaciente()
					: sumar(cobertura, cotizacion.aCobrarAlPaciente());
			return Optional.of(new ImporteDeRecepcion(
					cotizacion.aCobrarAlPaciente(), cotizacion.moneda(), particular, total, cobertura));
		}
		catch (IllegalArgumentException ex) {
			// La oferta dejo de ser de la sede: la recepcion sigue, sin importe sugerido.
			log.warn("No se pudo cotizar la recepcion: ofertaId={} consultorioId={}", ofertaId, consultorioId);
			return Optional.empty();
		}
	}

	@Override
	public Optional<ImporteDeRecepcion> particular(
			long organizationId, long consultorioId, long practicaId, Instant momento) {

		return cotizador.precioParticularEnLaSede(organizationId, consultorioId, practicaId, momento)
				.map(p -> new ImporteDeRecepcion(p.importe(), p.moneda(), true, p.importe(), null));
	}

	/** Nulo si falta una de las partes: un total a medias diria una cuenta que no es. */
	private static BigDecimal sumar(BigDecimal cobertura, BigDecimal paciente) {
		return cobertura == null || paciente == null ? null : cobertura.add(paciente);
	}
}
