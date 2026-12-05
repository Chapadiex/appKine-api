package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

@Schema(name = "GuardarPlantillaDeRol", description = "Seleccion completa de la plantilla de un rol, con la version leida")
public record GuardarPlantillaDeRolRequest(

		@Schema(description = "Codigos de los permisos marcados. Los que no estan quedan desmarcados",
				example = "[\"turno:read\", \"turno:manage\"]")
		@NotNull(message = "Indica los permisos marcados")
		@Size(max = 100, message = "Demasiados permisos") List<@NotNull(message = "Ningún permiso puede venir vacío") String> permisos,

		@Schema(description = "Version leida; 0 si el centro nunca guardo la plantilla", example = "0")
		@NotNull(message = "La version es obligatoria")
		@PositiveOrZero(message = "La version no puede ser negativa") Long version) {
}
