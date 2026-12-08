package com.akine.organization.api.dto;

import java.time.Instant;

import com.akine.organization.application.ArcaPruebaView;
import com.akine.organization.spi.AmbienteArca;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PruebaArca", description = "Resultado de probar la conexion con ARCA. Una falla viaja aca, con 200")
public record PruebaArcaResponse(

		@Schema(description = "Si salio bien", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
		boolean ok,

		@Schema(example = "SIMULADO", requiredMode = Schema.RequiredMode.REQUIRED)
		AmbienteArca ambiente,

		@Schema(description = "Donde fallo: DATOS, CERTIFICADO, ACCESO, SERVICIO o CONSULTA", example = "ACCESO", nullable = true)
		String etapa,

		@Schema(description = "Resultado apto para mostrar", example = "Conexion correcta (simulada). Ultima Factura C autorizada: 00001-00000000.",
				requiredMode = Schema.RequiredMode.REQUIRED)
		String detalle,

		@Schema(description = "Comprobante consultado", example = "Factura C", nullable = true)
		String tipoComprobante,

		@Schema(description = "Ultimo numero autorizado en el punto de venta", example = "0", nullable = true)
		Long ultimoComprobante,

		@Schema(requiredMode = Schema.RequiredMode.REQUIRED)
		Instant probadaEn,

		@Schema(description = "Version de la configuracion despues de la prueba", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
		long version) {

	public static PruebaArcaResponse from(ArcaPruebaView p) {
		return new PruebaArcaResponse(p.ok(), p.ambiente(), p.etapa(), p.detalle(), p.tipoComprobante(),
				p.ultimoComprobante(), p.probadaEn(), p.version());
	}
}
