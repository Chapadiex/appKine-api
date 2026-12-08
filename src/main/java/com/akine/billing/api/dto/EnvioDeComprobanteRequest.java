package com.akine.billing.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * A donde se reenvia el comprobante. Sin cuerpo, o con {@code destinatario} vacio, sale al correo de
 * la ficha del paciente.
 *
 * @param destinatario otro correo, solo para este envio: la ficha no cambia
 */
@Schema(name = "EnvioDeComprobanteRequest", description = "A donde reenviar el comprobante")
public record EnvioDeComprobanteRequest(
		@Schema(description = "Otro correo, solo para este envio. Vacio: el de la ficha del paciente",
				example = "ana@example.com")
		@Email(message = "El correo del destinatario no tiene un formato valido")
		@Size(max = 254, message = "El correo del destinatario no puede superar los 254 caracteres")
		String destinatario) {
}
