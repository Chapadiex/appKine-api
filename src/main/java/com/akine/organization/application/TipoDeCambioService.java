package com.akine.organization.application;

import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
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
		if (arsPorUsd == null || arsPorUsd.signum() <= 0 || arsPorUsd.compareTo(ARS_POR_USD_MAXIMO) > 0
				|| arsPorUsd.stripTrailingZeros().scale() > 2) {
			throw new IllegalArgumentException("El tipo de cambio tiene que ser mayor a cero y hasta "
					+ ARS_POR_USD_MAXIMO.toPlainString() + " pesos por dolar, con hasta dos decimales");
		}
		Instant desde = PrecioService.vigenciaNoRetroactiva(vigenteDesde, "un tipo de cambio retroactivo");
		TipoDeCambio nuevo = new TipoDeCambio(arsPorUsd.setScale(2), desde, actorAccountId);

		precios.bloquearCargasDeTipoDeCambio();
		if (precios.existeTipoDeCambioDesde(desde)) {
			throw new IllegalArgumentException("Ya hay un tipo de cambio con esa vigencia: elegi otro instante");
		}
		precios.insertarTipoDeCambio(nuevo, actorAccountId);

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("vigenteDesde", desde.toString());
		detalles.put("arsPorUsd", nuevo.arsPorUsd().toPlainString());
		auditTrail.record(new AuditEntry(
				null, null, actorAccountId, AuditEvents.TIPO_DE_CAMBIO_CAMBIADO, AuditEvents.ENTITY_TIPO_DE_CAMBIO,
				null, null, nuevo.arsPorUsd().toPlainString(), detalles, null, AuditEvents.correlationId(),
				Instant.now()));
		return nuevo;
	}
}
