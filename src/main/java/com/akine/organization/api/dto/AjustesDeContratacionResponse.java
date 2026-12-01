package com.akine.organization.api.dto;

import com.akine.organization.application.AjustesDeContratacionService.Ajustes;
import com.akine.organization.domain.port.AjustesDeContratacionPort.Cargo;
import com.akine.organization.domain.port.AjustesDeContratacionPort.CambioProgramado;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;

@Schema(description = "Cambio de contratacion programado y cargos de ajuste de un centro (01/12/2026)")
public record AjustesDeContratacionResponse(
		@Schema(description = "El cambio que rige desde una fecha futura. Ausente si no hay")
		CambioProgramadoResponse cambioProgramado,
		@Schema(description = "Cargos de ajuste, del mas nuevo al mas viejo")
		List<CargoDeSuscripcionResponse> cargos) {

	@Schema(description = "Cambio de contratacion programado")
	public record CambioProgramadoResponse(
			@Schema(description = "Codigo del plan nuevo", example = "CRECIMIENTO") String planCode,
			@Schema(description = "Nombre del plan nuevo", example = "Consultorio") String planNombre,
			@Schema(description = "Servicios que tendra") List<Servicio> servicios,
			@Schema(description = "Adicionales que tendra") List<Adicional> adicionales,
			@Schema(description = "Desde cuando rige, instante UTC") Instant rigeDesde,
			@Schema(description = "Costo que se cargara al aplicarse, en dolares. Ausente = sin costo")
			BigDecimal costo) {
	}

	@Schema(description = "Cargo de ajuste de la suscripcion")
	public record CargoDeSuscripcionResponse(
			@Schema(description = "Identificador del cargo", example = "1") long id,
			@Schema(description = "Concepto", example = "Cambio de contratación: Inicial → Consultorio") String concepto,
			@Schema(description = "Importe", example = "12.50") BigDecimal importe,
			@Schema(description = "Moneda ISO 4217", example = "USD") String moneda,
			@Schema(description = "PENDIENTE, PAGADO o ANULADO", example = "PENDIENTE",
					allowableValues = {"PENDIENTE", "PAGADO", "ANULADO"}) String estado,
			@Schema(description = "Cuando se genero") Instant creadoEn,
			@Schema(description = "Cuando se pago o anulo") Instant resueltoEn,
			@Schema(description = "Nota del pago o la anulacion") String nota) {

		static CargoDeSuscripcionResponse from(Cargo cargo) {
			return new CargoDeSuscripcionResponse(cargo.id(), cargo.concepto(), cargo.importe(), cargo.moneda(),
					cargo.estado(), cargo.creadoEn(), cargo.resueltoEn(), cargo.nota());
		}
	}

	public static AjustesDeContratacionResponse from(Ajustes ajustes, Function<String, String> nombreDePlan) {
		CambioProgramado cambio = ajustes.cambioProgramado().orElse(null);
		return new AjustesDeContratacionResponse(
				cambio == null ? null : new CambioProgramadoResponse(cambio.planCode(),
						nombreDePlan.apply(cambio.planCode()), cambio.servicios().stream().sorted().toList(),
						cambio.adicionales().stream().sorted().toList(), cambio.rigeDesde(), cambio.costo()),
				ajustes.cargos().stream().map(CargoDeSuscripcionResponse::from).toList());
	}
}
