package com.akine.organization.api.dto;

import com.akine.organization.application.ArcaService;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SolicitudCertificadoArca", description = "Pedido de certificado para subir a ARCA, y la configuracion con la clave nueva")
public record SolicitudCertificadoArcaResponse(

		@Schema(description = "CSR en PEM (BEGIN CERTIFICATE REQUEST): se sube en ARCA, Administracion de certificados digitales",
				requiredMode = Schema.RequiredMode.REQUIRED)
		String csrPem,

		@Schema(requiredMode = Schema.RequiredMode.REQUIRED)
		ArcaResponse arca) {

	public static SolicitudCertificadoArcaResponse from(ArcaService.SolicitudDeCertificadoArca s) {
		return new SolicitudCertificadoArcaResponse(s.csrPem(), ArcaResponse.from(s.arca()));
	}
}
