package com.akine.assistant.api.dto;

import com.akine.assistant.application.ReporteConIa;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

/** Los filtros de la pantalla de Reportes que salen del pedido. */
@Schema(description = "Los filtros de la pantalla de Reportes que salen del pedido. Sin `reporte`, el pedido no "
		+ "se entendio y `entendido` dice por que")
public record PedidoDeReporteInterpretadoResponse(
		@Schema(description = "Codigo del reporte, el mismo de `generarReporte`. Vacio si no se entendio",
				example = "TURNOS", nullable = true)
		String reporte,
		@Schema(description = "Primer dia del periodo", example = "2026-12-05", nullable = true)
		LocalDate desde,
		@Schema(description = "Ultimo dia del periodo, inclusive", example = "2026-12-09", nullable = true)
		LocalDate hasta,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED,
				description = "Lo que se va a mostrar, o por que no se pudo, para el usuario",
				example = "Turnos de la sede del 5 al 9 de diciembre.")
		String entendido) {

	public static PedidoDeReporteInterpretadoResponse de(ReporteConIa.Filtros f) {
		return new PedidoDeReporteInterpretadoResponse(f.reporte(), f.desde(), f.hasta(), f.entendido());
	}
}
