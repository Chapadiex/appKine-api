package com.akine.organization.api.dto;

import com.akine.organization.application.MovimientosDePlataformaService.Pagina;
import com.akine.organization.domain.port.MovimientosDePlataformaPort.Movimiento;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Schema(description = "Registro de pagos de la plataforma: cobros y cargos de ajuste de todos los centros (01/12/2026)")
public record MovimientosDePlataformaResponse(
		@Schema(description = "Movimientos de la pagina, del mas nuevo al mas viejo") List<MovimientoResponse> content,
		@Schema(description = "Pagina, base cero", example = "0") int page,
		@Schema(description = "Tamano de pagina", example = "20") int size,
		@Schema(description = "Total de movimientos con el filtro", example = "42") long totalElements,
		@Schema(description = "Total de paginas", example = "3") int totalPages,
		@Schema(description = "Cobrado en dolares: cobros vigentes y cargos pagados", example = "1250.00")
		BigDecimal cobradoUsd,
		@Schema(description = "Cobrado en pesos: cobros vigentes de Mercado Pago", example = "350000.00")
		BigDecimal cobradoArs,
		@Schema(description = "Cargos de ajuste pendientes, en dolares", example = "106.67")
		BigDecimal pendienteUsd) {

	@Schema(name = "MovimientoDePlataformaResponse", description = "Un cobro de la suscripcion o un cargo de ajuste")
	public record MovimientoResponse(
			@Schema(description = "COBRO o CARGO", example = "COBRO", allowableValues = {"COBRO", "CARGO"}) String tipo,
			@Schema(description = "Identificador del cobro o del cargo", example = "12") long id,
			@Schema(description = "Identificador del centro", example = "7") long organizationId,
			@Schema(description = "Nombre del centro", example = "Centro Norte") String centro,
			@Schema(description = "Cuando se registro") Instant fecha,
			@Schema(description = "MANUAL, MERCADO_PAGO o DEBITO_AUTOMATICO", example = "MANUAL",
					allowableValues = {"MANUAL", "MERCADO_PAGO", "DEBITO_AUTOMATICO"}) String origen,
			@Schema(description = "Meses que cubre un cobro", example = "3") Integer meses,
			@Schema(description = "Inicio del periodo de un cobro") Instant periodoDesde,
			@Schema(description = "Fin del periodo de un cobro") Instant periodoHasta,
			@Schema(description = "Importe en pesos (Mercado Pago)", example = "68400.00") BigDecimal importeArs,
			@Schema(description = "Importe en dolares", example = "57.00") BigDecimal importeUsd,
			@Schema(description = "Descuento aplicado, en porcentaje", example = "5") BigDecimal descuentoPorcentaje,
			@Schema(description = "VIGENTE o ANULADO (cobro); PENDIENTE, PAGADO o ANULADO (cargo)", example = "VIGENTE",
					allowableValues = {"VIGENTE", "ANULADO", "PENDIENTE", "PAGADO"}) String estado,
			@Schema(description = "Concepto del cargo, o motivo de anulacion del cobro") String detalle,
			@Schema(description = "Nota del cobro o del cargo") String nota) {

		static MovimientoResponse from(Movimiento m) {
			return new MovimientoResponse(m.tipo(), m.id(), m.organizationId(), m.centro(), m.fecha(), m.origen(),
					m.meses(), m.periodoDesde(), m.periodoHasta(), m.importeArs(), m.importeUsd(),
					m.descuentoPorcentaje(), m.estado(), m.detalle(), m.nota());
		}
	}

	public static MovimientosDePlataformaResponse from(Pagina pagina, int page, int size) {
		int totalPages = (int) Math.ceil(pagina.total() / (double) size);
		return new MovimientosDePlataformaResponse(
				pagina.contenido().stream().map(MovimientoResponse::from).toList(), page, size, pagina.total(),
				totalPages, pagina.totales().cobradoUsd(), pagina.totales().cobradoArs(),
				pagina.totales().pendienteUsd());
	}
}
