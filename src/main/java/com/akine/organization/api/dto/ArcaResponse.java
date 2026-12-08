package com.akine.organization.api.dto;

import java.time.Instant;

import com.akine.organization.application.ArcaView;
import com.akine.organization.application.EstadoArca;
import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ConfiguracionArca", description = "Datos del centro para autorizar comprobantes en ARCA. Nunca trae la clave privada ni el ticket de acceso")
public record ArcaResponse(

		@Schema(description = "Identificador de la organizacion", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
		long organizationId,

		@Schema(description = "Version para el bloqueo optimista; 0 si el centro nunca la edito", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
		long version,

		@Schema(description = "`SIN_CONFIGURAR`: faltan CUIT, condicion o punto de venta. `ESPERANDO_CERTIFICADO`: "
				+ "ambiente real sin certificado. `LISTA`: puede facturar. `CERTIFICADO_VENCIDO`: hay que renovarlo.",
				example = "LISTA", requiredMode = Schema.RequiredMode.REQUIRED)
		EstadoArca estado,

		@Schema(description = "`SIMULADO` no sale a la red; `HOMOLOGACION` y `PRODUCCION` hablan con ARCA",
				example = "SIMULADO", requiredMode = Schema.RequiredMode.REQUIRED)
		AmbienteArca ambiente,

		@Schema(description = "CUIT emisor, 11 digitos", example = "20123456786", nullable = true)
		String cuit,

		@Schema(description = "Condicion frente al IVA", example = "MONOTRIBUTO", nullable = true)
		CondicionIva condicionIva,

		@Schema(description = "Punto de venta de tipo web services dado de alta en ARCA", example = "1", nullable = true)
		Integer puntoVenta,

		@Schema(description = "Letra de la factura a consumidor final que corresponde a la condicion", example = "C", nullable = true)
		String letraComprobante,

		@Schema(description = "CUIT de los datos fiscales de la organizacion, para precargar", example = "20123456786", nullable = true)
		String cuitSugerido,

		@Schema(description = "Sujeto del certificado cargado", example = "SERIALNUMBER=CUIT 20123456786,CN=akine1,O=Centro,C=AR", nullable = true)
		String certificadoSujeto,

		@Schema(description = "Vencimiento del certificado cargado", nullable = true)
		Instant certificadoVence,

		@Schema(description = "Hay un pedido de certificado generado en AKINE esperando el certificado de ARCA",
				example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
		boolean pedidoPendiente,

		@Schema(description = "Cuando se probo la conexion por ultima vez con estos datos", nullable = true)
		Instant ultimaPruebaEn,

		@Schema(description = "Si la ultima prueba salio bien", nullable = true)
		Boolean ultimaPruebaOk,

		@Schema(description = "Resultado de la ultima prueba, apto para mostrar", nullable = true)
		String ultimaPruebaDetalle,

		@Schema(description = "true: cada cobro nuevo se factura solo; false: a demanda, con el boton Facturar",
				example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
		boolean facturarCobrosAutomaticamente) {

	public static ArcaResponse from(ArcaView v) {
		return new ArcaResponse(v.organizationId(), v.version(), v.estado(), v.ambiente(), v.cuit(), v.condicionIva(),
				v.puntoVenta(), v.condicionIva() == null ? null : v.condicionIva().letra(), v.cuitSugerido(),
				v.certificadoSujeto(), v.certificadoVence(), v.pedidoPendiente(), v.ultimaPruebaEn(),
				v.ultimaPruebaOk(), v.ultimaPruebaDetalle(), v.facturarCobrosAutomaticamente());
	}
}
