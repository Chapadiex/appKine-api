package com.akine.organization.application;

import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.SubscriptionCobro;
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
 * Cotiza una contratacion sobre los precios vigentes (27/11/2026, docs/diseno/AKINE-pago-mercadopago.md §4.3).
 *
 * <pre>
 * mensual = plan + (dos servicios ? segundo servicio) + (IA ? precio de IA)
 * total   = mensual x meses x (1 - descuento(meses))
 * </pre>
 *
 * <p>Dinero en {@code BigDecimal}; el redondeo a centavos (HALF_UP) es solo sobre el total.
 */
@Component
public class CotizadorDeSuscripcion {

	private static final BigDecimal CIEN = BigDecimal.valueOf(100);

	private final PrecioRepositoryPort precios;

	public CotizadorDeSuscripcion(PrecioRepositoryPort precios) {
		this.precios = precios;
	}

	/**
	 * @throws PrecioNoDefinidoException si falta el precio de algo contratado
	 * @throws IllegalArgumentException  si {@code meses} esta fuera de 1 a 12
	 */
	@Transactional(readOnly = true)
	public Cotizacion cotizar(String planCode, Set<Servicio> servicios, Set<Adicional> adicionales,
			int meses, Instant instante) {
		if (meses < 1 || meses > SubscriptionCobro.MESES_MAXIMOS) {
			throw new IllegalArgumentException("Se cotizan de 1 a " + SubscriptionCobro.MESES_MAXIMOS + " meses");
		}
		List<Precio> vigentes = precios.preciosVigentes(instante);

		List<LineaDeCotizacion> desglose = new ArrayList<>();
		desglose.add(linea(vigentes, ConceptoDePrecio.PLAN, planCode));
		if (servicios.size() == 2) {
			desglose.add(linea(vigentes, ConceptoDePrecio.SEGUNDO_SERVICIO, null));
		}
		if (adicionales.contains(Adicional.IA)) {
			desglose.add(linea(vigentes, ConceptoDePrecio.ADICIONAL, Adicional.IA.name()));
		}

		BigDecimal mensual = desglose.stream().map(LineaDeCotizacion::mensual)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal subtotal = mensual.multiply(BigDecimal.valueOf(meses));
		BigDecimal porcentaje = porcentajeDeDescuento(precios.escalonesVigentes(instante), meses);
		BigDecimal descuento = subtotal.multiply(porcentaje).divide(CIEN);
		BigDecimal total = subtotal.subtract(descuento).setScale(2, RoundingMode.HALF_UP);
		return new Cotizacion(mensual, subtotal, porcentaje, descuento, total, desglose);
	}

	private static LineaDeCotizacion linea(List<Precio> vigentes, ConceptoDePrecio concepto, String codigo) {
		return vigentes.stream()
				.filter(p -> p.concepto() == concepto && Objects.equals(p.codigo(), codigo))
				.findFirst()
				.map(p -> new LineaDeCotizacion(concepto, codigo, p.montoMensual()))
				.orElseThrow(() -> new PrecioNoDefinidoException(concepto, codigo));
	}

	private static BigDecimal porcentajeDeDescuento(List<DescuentoPorMeses> escalones, int meses) {
		return escalones.stream()
				.filter(e -> e.mesesDesde() <= meses)
				.max(Comparator.comparingInt(DescuentoPorMeses::mesesDesde))
				.map(DescuentoPorMeses::porcentaje)
				.orElse(BigDecimal.ZERO);
	}
}
