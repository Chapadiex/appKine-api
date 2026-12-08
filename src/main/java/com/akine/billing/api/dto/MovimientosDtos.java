package com.akine.billing.api.dto;

import com.akine.billing.application.ContraparteDeMovimiento;
import com.akine.billing.application.MovimientosDelPeriodo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Respuestas de la pantalla Movimientos. */
public final class MovimientosDtos {

	private MovimientosDtos() {
	}

	@Schema(name = "ContraparteDeMovimiento", description = "De quien vino o a quien fue la plata.")
	public record ContraparteResponse(
			@Schema(allowableValues = {"PACIENTE", "FINANCIADOR", "EGRESO"}, example = "PACIENTE")
			String tipo,
			@Schema(description = "La persona, el financiador o el egreso, para enlazar.", example = "120")
			long id,
			@Schema(example = "Pérez, Ana")
			String nombre) {

		static ContraparteResponse de(ContraparteDeMovimiento contraparte) {
			return contraparte == null
					? null
					: new ContraparteResponse(contraparte.tipo(), contraparte.id(), contraparte.nombre());
		}
	}

	@Schema(
			name = "MovimientoDelPeriodo",
			description = "Un movimiento de caja con su contraparte. `contraparte` es `null` en los "
					+ "manuales y cuando el origen ya no la puede decir.")
	public record MovimientoDelPeriodoResponse(
			MovimientoCajaResponse movimiento,
			ContraparteResponse contraparte) {

		public static MovimientoDelPeriodoResponse de(MovimientosDelPeriodo.MovimientoDelPeriodo m) {
			return new MovimientoDelPeriodoResponse(
					MovimientoCajaResponse.de(m.movimiento()), ContraparteResponse.de(m.contraparte()));
		}
	}

	@Schema(name = "TotalDeMovimientosPorMedio")
	public record TotalPorMedioResponse(
			@Schema(allowableValues = {"EFECTIVO", "TRANSFERENCIA", "TARJETA_DEBITO", "TARJETA_CREDITO", "OTRO"})
			String medio,
			BigDecimal ingresos,
			BigDecimal egresos,
			BigDecimal neto) {
	}

	@Schema(
			name = "ResumenDeMovimientos",
			description = "Totales del periodo, netos de reversiones: ingresos = INGRESO - "
					+ "REVERSION_DE_INGRESO; egresos = EGRESO - REVERSION_DE_EGRESO; neto = ingresos - egresos.")
	public record ResumenResponse(
			LocalDate desde,
			LocalDate hasta,
			BigDecimal ingresos,
			BigDecimal egresos,
			BigDecimal neto,
			List<TotalPorMedioResponse> porMedio) {

		public static ResumenResponse de(MovimientosDelPeriodo.Resumen r) {
			return new ResumenResponse(
					r.desde(), r.hasta(), r.ingresos(), r.egresos(), r.neto(),
					r.porMedio().stream()
							.map(t -> new TotalPorMedioResponse(t.medio(), t.ingresos(), t.egresos(), t.neto()))
							.toList());
		}
	}
}
