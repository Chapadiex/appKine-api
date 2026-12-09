package com.akine.billing.api.dto;

import com.akine.billing.application.LiquidacionService;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.PresentacionAjuste;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Pedidos y respuestas de lo que pasa despues de presentar una liquidacion (V59): el ingreso repartido,
 * las retenciones, la baja de un saldo y el estado de cuenta de la obra social.
 */
public final class LiquidacionDtos {

	private LiquidacionDtos() {
	}

	@Schema(
			name = "RegistrarIngresoDeFinanciador",
			description = "La plata que entro de la obra social y a que liquidaciones corresponde. Lo imputado "
					+ "tiene que sumar exactamente lo ingresado.")
	public record RegistrarIngresoRequest(

			@Schema(description = "Lo que entro. Decimal exacto.", example = "150000.00")
			@NotNull(message = "El importe es obligatorio")
			@DecimalMin(value = "0.01", message = "El importe tiene que ser mayor que cero")
			BigDecimal importe,

			@Schema(description = "Como llego. Con `EFECTIVO` hace falta una jornada de caja abierta.",
					example = "TRANSFERENCIA")
			@NotNull(message = "El medio de pago es obligatorio")
			MedioDePago medio,

			@Schema(description = "Cuando pago la obra social", example = "2026-12-04")
			@NotNull(message = "La fecha de pago es obligatoria")
			LocalDate fechaPago,

			@Schema(description = "Numero de comprobante: transferencia, cheque o recibo", example = "TRF-4471029")
			@Size(max = 80, message = "La referencia no puede superar los 80 caracteres")
			String referencia,

			@Schema(description = "Clave del cliente para que un doble click no registre dos veces el mismo ingreso",
					example = "1d5b9a6e-0f2c-4b6f-9a1e-77c0b6b2f001")
			@Size(max = 56, message = "La clave de idempotencia no puede superar los 56 caracteres")
			String idempotencyKey,

			@Schema(description = "A que liquidaciones corresponde, de 1 a 50. Cada una aparece una sola vez.")
			@NotEmpty(message = "Las imputaciones son obligatorias")
			@Size(max = 50, message = "Las imputaciones no pueden superar las 50")
			List<@Valid @NotNull(message = "Una imputacion esta vacia") ImputacionRequest> imputaciones) {

		public LiquidacionService.Ingreso comoComando() {
			return new LiquidacionService.Ingreso(importe, medio, fechaPago, referencia, idempotencyKey,
					imputaciones.stream()
							.map(i -> new LiquidacionService.Imputacion(i.presentacionId(), i.importe()))
							.toList());
		}
	}

	@Schema(name = "ImputacionDeIngreso", description = "Cuanto del ingreso va a una liquidacion")
	public record ImputacionRequest(

			@Schema(description = "La liquidacion", example = "88")
			@NotNull(message = "La presentacion es obligatoria")
			@Positive(message = "La presentacion no es valida")
			Long presentacionId,

			@Schema(description = "Cuanto le corresponde. No puede superar su saldo.", example = "85000.00")
			@NotNull(message = "El importe imputado es obligatorio")
			@DecimalMin(value = "0.01", message = "El importe imputado tiene que ser mayor que cero")
			BigDecimal importe) {
	}

	@Schema(name = "IngresoDeFinanciador", description = "Un ingreso y los pagos en que quedo repartido")
	public record IngresoResponse(

			@Schema(description = "Lo comparten todos los pagos de este ingreso")
			UUID ingresoId,

			@Schema(example = "150000.00")
			BigDecimal importe,

			@Schema(description = "Un pago por liquidacion, cada uno con su movimiento de caja")
			List<FinanciadorPagoResponse> pagos) {

		public static IngresoResponse de(LiquidacionService.IngresoView vista) {
			return new IngresoResponse(vista.ingresoId(), vista.importe(),
					vista.pagos().stream().map(FinanciadorPagoResponse::de).toList());
		}
	}

	@Schema(
			name = "RegistrarAjusteDePresentacion",
			description = "Una retencion o un descuento de la obra social sobre la liquidacion. No es un debito: "
					+ "la prestacion queda paga y no vuelve a presentarse.")
	public record RegistrarAjusteRequest(

			@Schema(description = "RETENCION: impuestos retenidos en el pago. DESCUENTO: gastos, bonificaciones u "
					+ "otro descuento pactado.", example = "RETENCION")
			@NotNull(message = "El tipo de ajuste es obligatorio")
			PresentacionAjuste.Tipo tipo,

			@Schema(description = "Cuanto. No puede superar el saldo de la liquidacion.", example = "2550.00")
			@NotNull(message = "El importe es obligatorio")
			@DecimalMin(value = "0.01", message = "El importe tiene que ser mayor que cero")
			BigDecimal importe,

			@Schema(description = "Que se retuvo o se desconto", example = "Retencion de ingresos brutos 3 %")
			@NotBlank(message = "El motivo es obligatorio")
			@Size(max = 280, message = "El motivo no puede superar los 280 caracteres")
			String motivo) {
	}

	@Schema(name = "AjusteDePresentacion", description = "Una retencion o descuento registrado")
	public record AjusteResponse(

			@Schema(example = "12")
			long id,

			@Schema(example = "88")
			long presentacionId,

			@Schema(allowableValues = {"RETENCION", "DESCUENTO"}, example = "RETENCION")
			String tipo,

			@Schema(example = "2550.00")
			BigDecimal importe,

			@Schema(example = "Retencion de ingresos brutos 3 %")
			String motivo,

			@Schema(example = "2026-12-04T14:02:00Z")
			Instant registradoEn) {

		public static AjusteResponse de(LiquidacionService.AjusteView vista) {
			return new AjusteResponse(vista.id(), vista.presentacionId(), vista.tipo(), vista.importe(),
					vista.motivo(), vista.registradoEn());
		}
	}

	@Schema(name = "DarDeBajaSaldoDeObligacion", description = "Resigna lo que queda de una deuda del financiador")
	public record DarDeBajaSaldoRequest(

			@Schema(description = "Por que no se vuelve a presentar. **Obligatorio.**",
					example = "La obra social no reconoce la sesion y no admite reclamo")
			@NotBlank(message = "El motivo es obligatorio")
			@Size(max = 280, message = "El motivo no puede superar los 280 caracteres")
			String motivo,

			@Schema(description = "Version que devolvio la ultima lectura de la deuda", example = "3")
			@NotNull(message = "La version esperada es obligatoria")
			@Min(value = 0, message = "La version esperada no puede ser negativa")
			Long expectedVersion) {
	}

	@Schema(name = "SaldoDadoDeBaja", description = "Lo que se dio de baja")
	public record SaldoDadoDeBajaResponse(

			@Schema(example = "4100")
			long obligacionId,

			@Schema(description = "El importe resignado", example = "1500.00")
			BigDecimal importe) {
	}

	@Schema(
			name = "ResumenDeFinanciador",
			description = "Una obra social en el resumen de quien esta al dia y quien debe. De toda la organizacion.")
	public record ResumenDeFinanciadorResponse(

			@Schema(example = "31")
			long financiadorId,

			@Schema(example = "OSDE")
			String financiadorNombre,

			@Schema(example = "500000.00")
			BigDecimal totalPresentado,

			@Schema(example = "12000.00")
			BigDecimal totalDebitado,

			@Schema(description = "Retenciones y descuentos", example = "9000.00")
			BigDecimal totalRetenido,

			@Schema(example = "380000.00")
			BigDecimal totalCobrado,

			@Schema(description = "Lo presentado que todavia no se explico: presentado - debitado - retenido - cobrado. "
					+ "Cero es al dia.", example = "99000.00")
			BigDecimal saldo,

			@Schema(description = "Lo atendido que todavia no esta en ninguna liquidacion", example = "42000.00")
			BigDecimal sinPresentar,

			@Schema(example = "14")
			int prestacionesSinPresentar) {

		public static ResumenDeFinanciadorResponse de(LiquidacionService.ResumenDeFinanciador fila) {
			return new ResumenDeFinanciadorResponse(
					fila.financiadorId(), fila.financiadorNombre(), fila.totalPresentado(), fila.totalDebitado(),
					fila.totalRetenido(), fila.totalCobrado(), fila.saldo(), fila.sinPresentar(),
					fila.prestacionesSinPresentar());
		}
	}

	@Schema(
			name = "EstadoDeCuentaDeFinanciador",
			description = "Cuanto debe una obra social y desde cuando. De toda la organizacion.")
	public record EstadoDeCuentaResponse(

			@Schema(example = "31")
			long financiadorId,

			@Schema(example = "OSDE")
			String financiadorNombre,

			@Schema(example = "500000.00")
			BigDecimal totalPresentado,

			@Schema(example = "12000.00")
			BigDecimal totalDebitado,

			@Schema(description = "Retenciones y descuentos", example = "9000.00")
			BigDecimal totalRetenido,

			@Schema(example = "380000.00")
			BigDecimal totalCobrado,

			@Schema(description = "Lo presentado que todavia no se explico: presentado - debitado - retenido - cobrado",
					example = "99000.00")
			BigDecimal saldo,

			@Schema(description = "Lo atendido que todavia no esta en ninguna liquidacion", example = "42000.00")
			BigDecimal sinPresentar,

			@Schema(example = "14")
			int prestacionesSinPresentar,

			@Schema(description = "El saldo segun cuanto hace que se presento. Siempre los cuatro tramos, en orden.")
			List<TramoResponse> antiguedad,

			@Schema(description = "Las liquidaciones presentadas con saldo, de la mas vieja a la mas nueva")
			List<LiquidacionConSaldoResponse> liquidaciones,

			@Schema(description = "Los ultimos 30 pagos, del mas nuevo al mas viejo")
			List<FinanciadorPagoResponse> pagos) {

		public static EstadoDeCuentaResponse de(LiquidacionService.EstadoDeCuenta vista) {
			return new EstadoDeCuentaResponse(
					vista.financiadorId(), vista.financiadorNombre(), vista.totalPresentado(), vista.totalDebitado(),
					vista.totalRetenido(), vista.totalCobrado(), vista.saldo(), vista.sinPresentar(),
					vista.prestacionesSinPresentar(),
					vista.antiguedad().stream()
							.map(t -> new TramoResponse(t.tramo(), t.saldo(), t.liquidaciones()))
							.toList(),
					vista.liquidaciones().stream().map(LiquidacionConSaldoResponse::de).toList(),
					vista.pagos().stream().map(FinanciadorPagoResponse::de).toList());
		}
	}

	@Schema(name = "TramoDeAntiguedad", description = "Saldo pendiente de un tramo de dias desde la presentacion")
	public record TramoResponse(

			@Schema(allowableValues = {"HASTA_30", "DE_31_A_60", "DE_61_A_90", "MAS_DE_90"}, example = "DE_31_A_60")
			String tramo,

			@Schema(example = "54000.00")
			BigDecimal saldo,

			@Schema(example = "2")
			int liquidaciones) {
	}

	@Schema(name = "LiquidacionConSaldo", description = "Una liquidacion presentada que todavia tiene saldo")
	public record LiquidacionConSaldoResponse(

			@Schema(example = "88")
			long presentacionId,

			@Schema(description = "La sede que la armo", example = "7")
			long consultorioId,

			@Schema(example = "14")
			Integer numero,

			@Schema(example = "2026-10-01")
			LocalDate periodoDesde,

			@Schema(example = "2026-10-31")
			LocalDate periodoHasta,

			@Schema(allowableValues = {"PRESENTADA", "FACTURADA"}, example = "PRESENTADA")
			String estado,

			@Schema(example = "120000.00")
			BigDecimal totalPresentado,

			@Schema(example = "3000.00")
			BigDecimal totalDebitado,

			@Schema(example = "0.00")
			BigDecimal totalRetenido,

			@Schema(example = "60000.00")
			BigDecimal totalCobrado,

			@Schema(example = "57000.00")
			BigDecimal saldo,

			@Schema(example = "2026-11-03T13:10:00Z")
			Instant presentadaEn,

			@Schema(example = "25")
			int diasDesdePresentada) {

		static LiquidacionConSaldoResponse de(LiquidacionService.LiquidacionConSaldo l) {
			return new LiquidacionConSaldoResponse(l.presentacionId(), l.consultorioId(), l.numero(),
					l.periodoDesde(), l.periodoHasta(), l.estado(), l.totalPresentado(), l.totalDebitado(),
					l.totalRetenido(), l.totalCobrado(), l.saldo(), l.presentadaEn(), l.diasDesdePresentada());
		}
	}
}
