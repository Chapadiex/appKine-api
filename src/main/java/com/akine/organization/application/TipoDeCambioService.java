package com.akine.organization.application;

import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Tipo de cambio con que se cobran en pesos los precios en dolares (28/11/2026,
 * docs/diseno/AKINE-pago-mercadopago.md §16). Lo carga la plataforma, aparte de los precios porque
 * cambia mas seguido. Solo insercion: el vigente es el de mayor {@code vigenteDesde <= instante}.
 */
@Service
public class TipoDeCambioService {

	/**
	 * Tope del tipo de cambio: con el precio mensual maximo ({@link PrecioService#MONTO_MAXIMO}), plan
	 * e IA por 12 meses tienen que entrar en el {@code NUMERIC(12,2)} del total en pesos.
	 */
	static final BigDecimal ARS_POR_USD_MAXIMO = new BigDecimal("100000.00");

	private final PrecioRepositoryPort precios;
	private final AuditTrail auditTrail;

	public TipoDeCambioService(PrecioRepositoryPort precios, AuditTrail auditTrail) {
		this.precios = precios;
		this.auditTrail = auditTrail;
	}

	/** El vigente en {@code instante}, si ya se cargo alguno. */
	@Transactional(readOnly = true)
	public Optional<TipoDeCambio> vigente(Instant instante) {
		return precios.tipoDeCambioVigente(instante);
	}

	/** Todos los cargados, el mas nuevo primero. */
	@Transactional(readOnly = true)
	public List<TipoDeCambio> historial() {
		return precios.historialDeTiposDeCambio();
	}

	/**
	 * Carga un tipo de cambio desde {@code vigenteDesde} (ahora si es nulo). No puede ser retroactivo
	 * ni repetir la vigencia de otro.
	 *
	 * @throws IllegalArgumentException si el dato es invalido o la vigencia ya existe (400)
	 */
	@Transactional
	public TipoDeCambio cargar(BigDecimal arsPorUsd, Instant vigenteDesde, long actorAccountId) {
		validar(arsPorUsd);
		Instant desde = PrecioService.vigenciaNoRetroactiva(vigenteDesde, "un tipo de cambio retroactivo");
		TipoDeCambio nuevo = new TipoDeCambio(arsPorUsd.setScale(2), desde, actorAccountId);

		precios.bloquearCargasDeTipoDeCambio();
		if (precios.existeTipoDeCambioDesde(desde)) {
			throw new IllegalArgumentException("Ya hay un tipo de cambio con esa vigencia: elegi otro instante");
		}
		insertarYAuditar(nuevo, null);
		return nuevo;
	}

	/**
	 * Registra, desde ahora, la cotizacion traida de internet (06/12/2026). Si es igual a la vigente
	 * no inserta nada: el job pasa cada pocas horas y solo deja una fila cuando el dolar cambio. Bajo
	 * el lock de cargas, asi dos instancias o el job y el boton a la vez no dejan dos filas iguales.
	 *
	 * @param actorAccountId la cuenta que apreto el boton; {@code null} si lo trajo el job
	 * @throws TipoDeCambioNoDisponibleException si la fuente publico un valor fuera de rango
	 */
	@Transactional
	public ActualizacionDeTipoDeCambio registrarCotizacion(FuenteDeTipoDeCambio.CotizacionPublicada cotizacion,
			Long actorAccountId) {
		BigDecimal ars = cotizacion.arsPorUsd() == null ? null : cotizacion.arsPorUsd().setScale(2, RoundingMode.HALF_UP);
		try {
			validar(ars);
		} catch (IllegalArgumentException e) {
			throw new TipoDeCambioNoDisponibleException(cotizacion.fuente() + " publico un valor fuera de rango: " + ars);
		}
		precios.bloquearCargasDeTipoDeCambio();
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Optional<TipoDeCambio> vigente = precios.tipoDeCambioVigente(ahora);
		if (vigente.isPresent() && vigente.get().arsPorUsd().compareTo(ars) == 0) {
			return new ActualizacionDeTipoDeCambio(vigente.get(), false, cotizacion);
		}
		TipoDeCambio nuevo = new TipoDeCambio(ars, ahora, actorAccountId,
				TipoDeCambio.Origen.AUTOMATICO);
		insertarYAuditar(nuevo, cotizacion);
		return new ActualizacionDeTipoDeCambio(nuevo, true, cotizacion);
	}

	/**
	 * Lo que dejo una consulta a internet.
	 *
	 * @param vigente     el tipo de cambio que rige despues de la consulta
	 * @param actualizado si se inserto uno nuevo; {@code false} si era igual al vigente
	 * @param cotizacion  lo que publico la fuente
	 */
	public record ActualizacionDeTipoDeCambio(TipoDeCambio vigente, boolean actualizado,
			FuenteDeTipoDeCambio.CotizacionPublicada cotizacion) {
	}

	private static void validar(BigDecimal arsPorUsd) {
		if (arsPorUsd == null || arsPorUsd.signum() <= 0 || arsPorUsd.compareTo(ARS_POR_USD_MAXIMO) > 0
				|| arsPorUsd.stripTrailingZeros().scale() > 2) {
			throw new IllegalArgumentException("El tipo de cambio tiene que ser mayor a cero y hasta "
					+ ARS_POR_USD_MAXIMO.toPlainString() + " pesos por dolar, con hasta dos decimales");
		}
	}

	private void insertarYAuditar(TipoDeCambio nuevo, FuenteDeTipoDeCambio.CotizacionPublicada cotizacion) {
		precios.insertarTipoDeCambio(nuevo);
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("vigenteDesde", nuevo.vigenteDesde().toString());
		detalles.put("arsPorUsd", nuevo.arsPorUsd().toPlainString());
		detalles.put("origen", nuevo.origen().name());
		if (cotizacion != null) {
			detalles.put("fuente", cotizacion.fuente());
			if (cotizacion.publicadaEn() != null) {
				detalles.put("publicadaEn", cotizacion.publicadaEn().toString());
			}
		}
		auditTrail.record(new AuditEntry(
				null, null, nuevo.cargadoPor(), AuditEvents.TIPO_DE_CAMBIO_CAMBIADO, AuditEvents.ENTITY_TIPO_DE_CAMBIO,
				null, null, nuevo.arsPorUsd().toPlainString(), detalles, null, AuditEvents.correlationId(),
				Instant.now()));
	}
}
