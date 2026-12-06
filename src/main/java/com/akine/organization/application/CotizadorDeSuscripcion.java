package com.akine.organization.application;

import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.SubscriptionCobro;
import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.exception.PrecioNoDefinidoException;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Cotiza una contratacion sobre los precios vigentes (28/11/2026, docs/diseno/AKINE-pago-mercadopago.md §16.2).
 *
 * <pre>
 * mensual_usd = precio(PLAN, plan, combinacion de servicios) + precio(ADICIONAL, IA o IA_PROPIA, si hay)
 * total_usd   = mensual_usd x meses x (1 - descuento(meses))     HALF_UP a centavos
 * total_ars   = total_usd x ars_por_usd                          HALF_UP a centavos
 * </pre>
 *
 * <p>Dinero en {@code BigDecimal}. Los precios estan en dolares y se cobra en pesos con el tipo de
 * cambio vigente: sin tipo de cambio no se cotiza.
 */
@Component
public class CotizadorDeSuscripcion {

	private static final BigDecimal CIEN = BigDecimal.valueOf(100);

	private final PrecioRepositoryPort precios;

	public CotizadorDeSuscripcion(PrecioRepositoryPort precios) {
		this.precios = precios;
	}

	/**
	 * @throws PrecioNoDefinidoException si falta el precio de algo contratado o el tipo de cambio
	 * @throws IllegalArgumentException  si {@code meses} esta fuera de 1 a 12 o no hay servicios
	 */
	@Transactional(readOnly = true)
	public Cotizacion cotizar(String planCode, Set<Servicio> servicios, Set<Adicional> adicionales,
			int meses, Instant instante) {
		if (meses < 1 || meses > SubscriptionCobro.MESES_MAXIMOS) {
			throw new IllegalArgumentException("Se cotizan de 1 a " + SubscriptionCobro.MESES_MAXIMOS + " meses");
		}
		CombinacionDeServicios combinacion = CombinacionDeServicios.de(servicios);
		List<Precio> vigentes = precios.preciosVigentes(instante);

		List<LineaDeCotizacion> desglose = new ArrayList<>();
		desglose.add(linea(vigentes, ConceptoDePrecio.PLAN, planCode, combinacion));
		Adicional.exigirExcluyentes(adicionales);
		for (Adicional adicional : adicionales) {
			desglose.add(linea(vigentes, ConceptoDePrecio.ADICIONAL, adicional.name(), null));
		}
		TipoDeCambio tipoDeCambio = precios.tipoDeCambioVigente(instante)
				.orElseThrow(PrecioNoDefinidoException::sinTipoDeCambio);

		BigDecimal mensual = desglose.stream().map(LineaDeCotizacion::mensualUsd)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal subtotal = mensual.multiply(BigDecimal.valueOf(meses));
		BigDecimal porcentaje = porcentajeDeDescuento(precios.escalonesVigentes(instante), meses);
		BigDecimal totalUsd = subtotal.subtract(subtotal.multiply(porcentaje).divide(CIEN))
				.setScale(2, RoundingMode.HALF_UP);
		// El descuento sale del total ya redondeado: subtotal - descuento = total, al centavo.
		BigDecimal descuento = subtotal.subtract(totalUsd).setScale(2, RoundingMode.UNNECESSARY);
		BigDecimal totalArs = totalUsd.multiply(tipoDeCambio.arsPorUsd()).setScale(2, RoundingMode.HALF_UP);
		return new Cotizacion(mensual, subtotal, porcentaje, descuento, totalUsd, desglose,
				tipoDeCambio.arsPorUsd(), tipoDeCambio.vigenteDesde(), totalArs);
	}

	private static LineaDeCotizacion linea(List<Precio> vigentes, ConceptoDePrecio concepto, String codigo,
			CombinacionDeServicios servicios) {
		return vigentes.stream()
				.filter(p -> p.concepto() == concepto && Objects.equals(p.codigo(), codigo)
						&& p.servicios() == servicios)
				.findFirst()
				.map(p -> new LineaDeCotizacion(concepto, codigo, servicios, p.montoMensual()))
				.orElseThrow(() -> new PrecioNoDefinidoException(concepto, codigo, servicios));
	}

	private static BigDecimal porcentajeDeDescuento(List<DescuentoPorMeses> escalones, int meses) {
		return escalones.stream()
				.filter(e -> e.mesesDesde() <= meses)
				.max(Comparator.comparingInt(DescuentoPorMeses::mesesDesde))
				.map(DescuentoPorMeses::porcentaje)
				.orElse(BigDecimal.ZERO);
	}
}
