package com.akine.organization.api.dto;

import com.akine.organization.application.PrecioService.CargaDePrecios;
import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Schema(description = "Tanda completa de precios y descuentos de la suscripcion, en dolares. Reemplaza a la "
		+ "vigente: hay que mandar un precio por cada plan ofrecido y cada combinacion de servicios, el de la IA y "
		+ "todos los escalones, no solo los que cambian")
public record CargarPreciosRequest(
		@Schema(description = "Todos los precios mensuales en dolares, IVA incluido")
		@NotEmpty(message = "Cargá al menos un precio") @Valid List<PrecioACargar> precios,
		@Schema(description = "Todos los escalones de descuento. Vacio = sin descuentos")
		@Valid List<EscalonACargar> escalones,
		@Schema(description = "Desde cuando rige; sin dato, desde ahora", example = "2026-12-01T03:00:00Z")
		Instant vigenteDesde) {

	@Schema(description = "Un precio mensual en dolares")
	public record PrecioACargar(
			@Schema(description = "Que se cobra", example = "PLAN")
			@NotNull(message = "Indicá qué concepto se cobra") ConceptoDePrecio concepto,
			@Schema(description = "Codigo del plan en PLAN, IA en ADICIONAL", example = "BASE")
			String codigo,
			@Schema(description = "Combinacion de servicios del plan; obligatoria en PLAN y vacia en ADICIONAL",
					example = "AMBOS", nullable = true)
			CombinacionDeServicios servicios,
			@Schema(description = "Dolares por mes, IVA incluido, hasta dos decimales (maximo 4000)",
					example = "20.00")
			@NotNull(message = "Indicá el precio mensual") BigDecimal montoMensual) {
	}

	@Schema(description = "Un escalon de descuento por cantidad de meses")
	public record EscalonACargar(
			@Schema(description = "Desde cuantos meses aplica, de 2 a 12", example = "6")
			int mesesDesde,
			@Schema(description = "Porcentaje de descuento, de 0 a 50", example = "10.00")
			@NotNull(message = "Indicá el porcentaje de descuento") BigDecimal porcentaje) {
	}

	public CargaDePrecios aCarga() {
		return new CargaDePrecios(
				precios.stream()
						.map(p -> new CargaDePrecios.PrecioNuevo(p.concepto(), p.codigo(), p.servicios(),
								p.montoMensual()))
						.toList(),
				escalones == null ? List.of() : escalones.stream()
						.map(e -> new CargaDePrecios.EscalonNuevo(e.mesesDesde(), e.porcentaje()))
						.toList(),
				vigenteDesde);
	}
}
