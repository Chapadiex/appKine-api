package com.akine.organization.api.dto;

import com.akine.organization.application.PlantillaDeRolView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(name = "PlantillaDeRol", description = "Plantilla de permisos de un rol en el centro, agrupada por grupo del menu y pantalla")
public record PlantillaDeRolResponse(

		@Schema(description = "Rol", example = "ADMINISTRATIVO", allowableValues = {"ADMINISTRATIVO", "PROFESIONAL"}, requiredMode = Schema.RequiredMode.REQUIRED)
		String rol,

		@Schema(description = "Si el centro la cambio alguna vez. Si es false rige la plantilla por defecto", requiredMode = Schema.RequiredMode.REQUIRED)
		boolean personalizada,

		@Schema(description = "Version para el guardado; 0 si nunca se guardo", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
		long version,

		@Schema(description = "Permisos configurables del rol, en el orden en que se muestran", requiredMode = Schema.RequiredMode.REQUIRED)
		List<PermisoDePlantillaResponse> permisos) {

	public static PlantillaDeRolResponse from(PlantillaDeRolView vista) {
		return new PlantillaDeRolResponse(vista.rol().name(), vista.personalizada(), vista.version(),
				vista.permisos().stream().map(PermisoDePlantillaResponse::from).toList());
	}

	@Schema(name = "PermisoDePlantilla", description = "Un permiso que el centro puede marcar o desmarcar para el rol")
	public record PermisoDePlantillaResponse(
			@Schema(description = "Codigo del permiso", example = "turno:manage", requiredMode = Schema.RequiredMode.REQUIRED) String codigo,
			@Schema(description = "Grupo del menu en el que esta la pantalla", example = "AGENDA", requiredMode = Schema.RequiredMode.REQUIRED) String seccion,
			@Schema(description = "Nombre del grupo del menu", example = "Agenda", requiredMode = Schema.RequiredMode.REQUIRED) String seccionNombre,
			@Schema(description = "Pantalla en la que se agrupa", example = "AGENDA", requiredMode = Schema.RequiredMode.REQUIRED) String grupo,
			@Schema(description = "Nombre de la pantalla, para el titulo del grupo", example = "Agenda y turnos", requiredMode = Schema.RequiredMode.REQUIRED)
			String grupoNombre,
			@Schema(description = "Que permite, en palabras de la pantalla", example = "Dar, mover y cancelar turnos", requiredMode = Schema.RequiredMode.REQUIRED)
			String nombre,
			@Schema(description = "Aclaracion, si hace falta", nullable = true) String descripcion,
			@Schema(description = "Permisos que tienen que estar marcados para marcar este", requiredMode = Schema.RequiredMode.REQUIRED)
			List<String> requiere,
			@Schema(description = "Si el rol lo tiene hoy en el centro", requiredMode = Schema.RequiredMode.REQUIRED) boolean marcado,
			@Schema(description = "Si lo tiene en la plantilla por defecto", requiredMode = Schema.RequiredMode.REQUIRED) boolean porDefecto) {

		static PermisoDePlantillaResponse from(PlantillaDeRolView.Permiso p) {
			return new PermisoDePlantillaResponse(p.codigo(), p.grupo().seccion().name(),
					p.grupo().seccion().nombre(), p.grupo().name(), p.grupo().nombre(), p.nombre(),
					p.descripcion(), p.requiere(), p.marcado(), p.porDefecto());
		}
	}
}
