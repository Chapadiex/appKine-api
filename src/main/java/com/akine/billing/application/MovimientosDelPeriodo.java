package com.akine.billing.application;

import com.akine.billing.domain.MovimientoCaja;
import com.akine.billing.domain.OrigenMovimiento;
import com.akine.billing.domain.port.MovimientoCajaRepositoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * La pantalla Movimientos: todo lo que entro y salio de la sede en un periodo, con su contraparte,
 * y los totales del periodo. Lee {@code movimiento_caja}, la misma tabla que la caja diaria: lo que
 * se lista aca es exactamente lo que dice la caja.
 */
@Service
public class MovimientosDelPeriodo {

	private static final int LIMITE_MAXIMO = 200;

	private final MovimientoCajaRepositoryPort movimientos;
	private final CajaAcceso acceso;
	private final ContraparteDeMovimientos contrapartes;

	MovimientosDelPeriodo(
			MovimientoCajaRepositoryPort movimientos,
			CajaAcceso acceso,
			ContraparteDeMovimientos contrapartes) {

		this.movimientos = movimientos;
		this.acceso = acceso;
		this.contrapartes = contrapartes;
	}

	/** Un movimiento con de quien vino o a quien fue; {@code contraparte} puede ser null. */
	public record MovimientoDelPeriodo(MovimientoCajaView movimiento, ContraparteDeMovimiento contraparte) {
	}

	public record TotalPorMedio(String medio, BigDecimal ingresos, BigDecimal egresos, BigDecimal neto) {
	}

	public record Resumen(
			LocalDate desde, LocalDate hasta, BigDecimal ingresos, BigDecimal egresos, BigDecimal neto,
			List<TotalPorMedio> porMedio) {
	}

	@Transactional(readOnly = true)
	public List<MovimientoDelPeriodo> listar(
			OperatingActor actor, long consultorioId, LocalDate desde, LocalDate hasta,
			String tipo, Set<OrigenMovimiento> origenes, int limite, int desplazamiento) {

		exigirPeriodo(desde, hasta);
		long organizationId = CajaAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperarCaja(actor, organizationId, consultorioId);

		String filtroDeOrigen = origenes == null || origenes.isEmpty()
				? null
				: origenes.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
		List<MovimientoCaja> pagina = movimientos.buscarPorPeriodo(
				organizationId, consultorioId, desde, hasta, tipo, filtroDeOrigen,
				Math.min(Math.max(limite, 1), LIMITE_MAXIMO), Math.max(desplazamiento, 0));
		Map<Long, ContraparteDeMovimiento> deCadaUno = contrapartes.resolver(organizationId, pagina);
		return pagina.stream()
				.map(m -> new MovimientoDelPeriodo(MovimientoCajaView.de(m), deCadaUno.get(m.getId())))
				.toList();
	}

	@Transactional(readOnly = true)
	public Resumen resumen(OperatingActor actor, long consultorioId, LocalDate desde, LocalDate hasta) {
		if (desde == null || hasta == null) {
			throw new IllegalArgumentException("El resumen exige 'desde' y 'hasta'");
		}
		exigirPeriodo(desde, hasta);
		long organizationId = CajaAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		acceso.exigirOperarCaja(actor, organizationId, consultorioId);

		BigDecimal ingresos = BigDecimal.ZERO;
		BigDecimal egresos = BigDecimal.ZERO;
		List<TotalPorMedio> porMedio = new ArrayList<>();
		for (Object[] fila : movimientos.totalesPorMedioEnPeriodo(
				organizationId, consultorioId, desde, hasta)) {
			BigDecimal ingresosDelMedio = importe(fila[2]);
			BigDecimal egresosDelMedio = importe(fila[3]);
			porMedio.add(new TotalPorMedio(
					(String) fila[0], ingresosDelMedio, egresosDelMedio,
					ingresosDelMedio.subtract(egresosDelMedio)));
			ingresos = ingresos.add(ingresosDelMedio);
			egresos = egresos.add(egresosDelMedio);
		}
		return new Resumen(desde, hasta, ingresos, egresos, ingresos.subtract(egresos), porMedio);
	}

	static void exigirPeriodo(LocalDate desde, LocalDate hasta) {
		if (desde != null && hasta != null && desde.isAfter(hasta)) {
			throw new IllegalArgumentException("La fecha desde no puede ser posterior a hasta");
		}
	}

	private static BigDecimal importe(Object valor) {
		BigDecimal numero = valor == null ? BigDecimal.ZERO : new BigDecimal(valor.toString());
		return numero.setScale(2, RoundingMode.HALF_UP);
	}
}
