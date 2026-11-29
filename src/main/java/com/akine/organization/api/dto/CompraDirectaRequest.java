package com.akine.organization.api.dto;

import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(description = "Compra directa de un centro desde la landing publica: lo elegido, el comprador y el centro")
public record CompraDirectaRequest(
		@Schema(description = "Codigo del plan ofrecido", example = "BASE")
		@NotBlank(message = "Elegí un plan") @Size(max = 40, message = "El plan admite hasta 40 caracteres")
		String planCode,
		@Schema(description = "Servicios contratados, al menos uno y sin repetir")
		@NotEmpty(message = "Elegí al menos un servicio") List<Servicio> servicios,
		@Schema(description = "Adicionales contratados, sin repetir; vacio o ausente = ninguno")
		List<Adicional> adicionales,
		@Schema(description = "Meses a pagar, de 1 a 12", example = "3")
		@Min(value = 1, message = "Los meses van de 1 a 12") @Max(value = 12, message = "Los meses van de 1 a 12")
		@NotNull(message = "Indicá los meses a pagar") Integer meses,
		@Schema(description = "Nombre de quien compra", example = "Ana")
		@NotBlank(message = "Indicá tu nombre") @Size(max = 80, message = "El nombre admite hasta 80 caracteres")
		String nombre,
		@Schema(description = "Apellido", example = "Gomez")
		@NotBlank(message = "Indicá tu apellido") @Size(max = 80, message = "El apellido admite hasta 80 caracteres")
		String apellido,
		@Schema(description = "Correo del comprador: recibe la invitacion para fijar su contrasena y entrar como duenio",
				example = "ana@centro.com")
		@NotBlank(message = "Indicá tu correo") @Email(message = "El correo no tiene un formato válido")
		@Size(max = 254, message = "El correo admite hasta 254 caracteres") String email,
		@Schema(description = "Telefono, opcional", example = "+54 351 555 1234")
		@Size(max = 40, message = "El teléfono admite hasta 40 caracteres") String telefono,
		@Schema(description = "Nombre del centro; tambien es el de su primera sede", example = "Centro Movimiento")
		@NotBlank(message = "Indicá el nombre del centro")
		@Size(max = 120, message = "El nombre del centro admite hasta 120 caracteres") String nombreCentro,
		@Schema(description = "Ciudad, opcional", example = "Cordoba")
		@Size(max = 120, message = "La ciudad admite hasta 120 caracteres") String ciudad,
		@Schema(description = "Zona horaria IANA del centro; vacia = America/Argentina/Cordoba",
				example = "America/Argentina/Cordoba")
		@Size(max = 64, message = "La zona horaria admite hasta 64 caracteres") String zonaHoraria,
		@Schema(description = "Acepta los terminos y condiciones. Obligatorio en true: GET /api/v1/terms "
				+ "da la version vigente")
		Boolean aceptaTerminos,
		@Schema(description = "Version de los terminos que se acepto, la versionVigente de GET /api/v1/terms. "
				+ "Tiene que coincidir exacta", example = "2026-11-28")
		@Size(max = 40, message = "La version de los terminos admite hasta 40 caracteres") String versionTerminos,
		@Schema(description = "Campo que una persona deja vacio. Si llega con texto, la compra se ignora y la "
				+ "respuesta tiene la misma forma")
		@Size(max = 200, message = "El sitio web admite hasta 200 caracteres") String sitioWeb) {
}
