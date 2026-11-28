package com.akine.billing.api.dto;

import com.akine.billing.application.PresentacionItemView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Una prestacion dentro del lote.
 *
 * <p><b>PHI minima:</b> viaja el {@code personaId} y el concepto congelado, y <b>no</b> el nombre
 * del paciente ni su documento. El lote que se le manda al financiador si los lleva; este listado
 * no los necesita, y exponerlos seria filtrar el padron a cualquiera que pueda ver una bandeja.
 */
@Schema(
		name = "PresentacionItem",
		description = "Deuda de financiador dentro de un lote. Incluirla **no le mueve el saldo**: "
				+ "la obligacion se salda al conciliar.")
public record PresentacionItemResponse(

		@Schema(example = "55010")
		long id,

		@Schema(example = "9001")
		long obligacionId,

		@Schema(
				description = "`INCLUIDO`, `ACEPTADO` y `DEBITADO_PARCIAL` mantienen tomada la "
						+ "obligacion; `DEBITADO` (debito total), `ACEPTADO_PARCIAL` (conciliado "
						+ "con debito parcial: lo debitado queda pendiente y re-presentable) y "
						+ "`ANULADO` la liberan para otro lote.",
				allowableValues = {"INCLUIDO", "ACEPTADO", "DEBITADO", "ANULADO",
						"DEBITADO_PARCIAL", "ACEPTADO_PARCIAL"},
				example = "INCLUIDO")
		String estado,

		@Schema(description = "Lo que se reclama. Congelado al incluir.", example = "8500.00")
		BigDecimal importePresentado,

		@Schema(description = "Lo que el financiador rechazo", example = "0.00")
		BigDecimal importeDebitado,

		@Schema(description = "Obligatorio al debitar", example = "Falta autorizacion previa")
		String motivoDebito,

		@Schema(description = "Ausente si no se debito")
		Instant debitadoEn,

		@Schema(example = "128")
		long personaId,

		@Schema(description = "Referencia de trazabilidad congelada. La sesion no se toca.", example = "501")
		long sesionId,

		@Schema(example = "2026-08-14")
		LocalDate fechaPrestacion,

		@Schema(description = "Que se presto, al momento de devengar", example = "Sesion 8")
		String concepto,

		@Schema(example = "2026-09-01T10:00:00Z")
		Instant incluidoEn,

		@Schema(description = "Version para el control optimista", example = "0")
		long version,

		@Schema(description = "Apellido y nombre del paciente. Solo en el detalle del lote",
				example = "Perez, Ana", nullable = true)
		String pacienteNombre,

		@Schema(description = "Tipo y numero de documento. Solo en el detalle del lote",
				example = "DNI 30111222", nullable = true)
		String pacienteDocumento,

		@Schema(description = "Numero de afiliado de la cobertura con la que se atendio",
				example = "AF-123456", nullable = true)
		String numeroAfiliado,

		@Schema(description = "Plan de la cobertura, como estaba al cargarla", example = "Plan 310",
				nullable = true)
		String planNombre,

		@Schema(description = "Codigo de la practica en el catalogo", example = "KIN_SESION",
				nullable = true)
		String practicaCodigo,

		@Schema(description = "Nombre de la practica", example = "Sesion de kinesiologia",
				nullable = true)
		String practicaNombre,

		@Schema(description = "Numero de la autorizacion que consumio la sesion; varias separadas "
				+ "por coma", example = "AUT-2026-0042", nullable = true)
		String autorizacionNumero,

		@Schema(description = "Lo que la obra social pago por este renglon (0.203.0). Se conoce al cerrar "
				+ "la liquidacion: lo presentado menos su debito. Cero mientras no se cierre.", example = "8500.00")
		BigDecimal importePagado,

		@Schema(description = "Lo que todavia se espera cobrar por este renglon: lo presentado menos su "
				+ "debito, mientras la liquidacion no se cierre. Cero una vez cerrada, debitado o anulado.",
				example = "0.00")
		BigDecimal importePendiente,

		@Schema(description = "Si la sesion tiene el documento oficial de la obra social (orden, "
				+ "autorizacion, bono o planilla). Es un aviso y nunca bloquea la liquidacion. "
				+ "Nulo cuando no se calculo: solo viene en el detalle del lote",
				example = "true", nullable = true)
		Boolean documentoOficial) {

	public static PresentacionItemResponse de(PresentacionItemView vista) {
		return new PresentacionItemResponse(
				vista.id(), vista.obligacionId(), vista.estado().name(), vista.importePresentado(),
				vista.importeDebitado(), vista.motivoDebito(), vista.debitadoEn(),
				vista.personaId(), vista.sesionId(), vista.fechaPrestacion(), vista.concepto(),
				vista.incluidoEn(), vista.version(), vista.pacienteNombre(),
				vista.pacienteDocumento(), vista.numeroAfiliado(), vista.planNombre(),
				vista.practicaCodigo(), vista.practicaNombre(), vista.autorizacionNumero(),
				pagadoDe(vista), pendienteDe(vista), vista.documentoOficial());
	}

	/** El pago no se imputa por renglon: se deduce al cerrar (decision del 28/11/2026). */
	private static BigDecimal pagadoDe(PresentacionItemView vista) {
		return switch (vista.estado()) {
			case ACEPTADO, ACEPTADO_PARCIAL -> vista.importePresentado().subtract(vista.importeDebitado());
			default -> BigDecimal.ZERO.setScale(2);
		};
	}

	private static BigDecimal pendienteDe(PresentacionItemView vista) {
		return switch (vista.estado()) {
			case INCLUIDO, DEBITADO_PARCIAL -> vista.importePresentado().subtract(vista.importeDebitado());
			default -> BigDecimal.ZERO.setScale(2);
		};
	}
}
