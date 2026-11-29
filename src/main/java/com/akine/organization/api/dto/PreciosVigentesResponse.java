package com.akine.organization.api.dto;

import com.akine.organization.application.PrecioService.PreciosVigentes;
import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.TipoDeCambio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Schema(description = "Precios mensuales en dolares (finales, IVA incluido), escalones de descuento y tipo de "
		+ "cambio con que se cobran en pesos. Listas vacias si todavia no se cargaron")
public record PreciosVigentesResponse(
		@Schema(description = "Precios mensuales en dolares: uno por plan y combinacion de servicios, y el de la IA")
		List<PrecioResponse> precios,
		@Schema(description = "Escalones de descuento por cantidad de meses, de menor a mayor")
		List<EscalonDeDescuentoResponse> escalones,
		@Schema(description = "Tipo de cambio vigente; nulo si no se cargo ninguno o en una tanda del historial",
				nullable = true)
		TipoDeCambioVigenteResponse tipoDeCambio,
		@Schema(description = "Solo en la consulta publica: true si se puede comprar en linea (el pago con Mercado "
				+ "Pago esta prendido, hay tipo de cambio vigente y precio para cada plan, combinacion y la IA). Con "
				+ "false la landing oculta Comprar ahora. En las consultas de la plataforma, siempre false")
		boolean pagoEnLinea) {

	@Schema(description = "Un precio mensual en dolares")
	public record PrecioResponse(
			@Schema(description = "Que se cobra", example = "PLAN") ConceptoDePrecio concepto,
			@Schema(description = "Plan en PLAN, IA en ADICIONAL", example = "BASE") String codigo,
			@Schema(description = "Combinacion de servicios en PLAN; nula en ADICIONAL", example = "AMBOS",
					nullable = true)
			CombinacionDeServicios servicios,
			@Schema(description = "Dolares por mes, IVA incluido", example = "20.00") BigDecimal montoMensual,
			@Schema(description = "Desde cuando rige", example = "2026-12-01T03:00:00Z") Instant vigenteDesde) {
	}

	@Schema(description = "Un escalon de descuento")
	public record EscalonDeDescuentoResponse(
			@Schema(description = "Desde cuantos meses aplica", example = "6") int mesesDesde,
			@Schema(description = "Porcentaje de descuento", example = "10.00") BigDecimal porcentaje,
			@Schema(description = "Desde cuando rige", example = "2026-12-01T03:00:00Z") Instant vigenteDesde) {
	}

	@Schema(description = "Tipo de cambio con que se cobran en pesos los precios en dolares")
	public record TipoDeCambioVigenteResponse(
			@Schema(description = "Pesos por dolar", example = "1200.00") BigDecimal arsPorUsd,
			@Schema(description = "Desde cuando rige", example = "2026-12-01T03:00:00Z") Instant vigenteDesde) {

		static TipoDeCambioVigenteResponse from(TipoDeCambio tipoDeCambio) {
			return tipoDeCambio == null ? null
					: new TipoDeCambioVigenteResponse(tipoDeCambio.arsPorUsd(), tipoDeCambio.vigenteDesde());
		}
	}

	public static PreciosVigentesResponse from(PreciosVigentes vigentes) {
		return from(vigentes, false);
	}

	public static PreciosVigentesResponse from(PreciosVigentes vigentes, boolean pagoEnLinea) {
		return new PreciosVigentesResponse(
				vigentes.precios().stream()
						.map(p -> new PrecioResponse(p.concepto(), p.codigo(), p.servicios(), p.montoMensual(),
								p.vigenteDesde()))
						.toList(),
				vigentes.escalones().stream()
						.map(e -> new EscalonDeDescuentoResponse(e.mesesDesde(), e.porcentaje(), e.vigenteDesde()))
						.toList(),
				TipoDeCambioVigenteResponse.from(vigentes.tipoDeCambio()), pagoEnLinea);
	}
}
