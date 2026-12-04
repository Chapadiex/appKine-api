package com.akine.organization.api.dto;

import com.akine.organization.application.PlantillaDeRolView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Plantilla de permisos de un rol en el centro, agrupada por pantalla")
public record PlantillaDeRolResponse(

		@Schema(description = "Rol", example = "ADMINISTRATIVO", allowableValues = {"ADMINISTRATIVO", "PROFESIONAL"})
		String rol,

		@Schema(description = "Si el centro la cambio alguna vez. Si es false rige la plantilla por defecto")
		boolean personalizada,

		@Schema(description = "Version para el guardado; 0 si nunca se guardo", example = "0")
		long version,

		@Schema(description = "Permisos configurables del rol, en el orden en que se muestran")
		List<PermisoDePlantillaResponse> permisos) {

	public static PlantillaDeRolResponse from(PlantillaDeRolView vista) {
		return new PlantillaDeRolResponse(vista.rol().name(), vista.personalizada(), vista.version(),
				vista.permisos().stream().map(PermisoDePlantillaResponse::from).toList());
	}

	@Schema(description = "Un permiso que el centro puede marcar o desmarcar para el rol")
	public record PermisoDePlantillaResponse(
			@Schema(description = "Codigo del permiso", example = "turno:manage") String codigo,
			@Schema(description = "Pantalla en la que se agrupa", example = "AGENDA") String grupo,
			@Schema(description = "Nombre de la pantalla, para el titulo del grupo", example = "Agenda y turnos")
			String grupoNombre,
			@Schema(description = "Que permite, en palabras de la pantalla", example = "Dar, mover y cancelar turnos")
			String nombre,
			@Schema(description = "Aclaracion, si hace falta", nullable = true) String descripcion,
			@Schema(description = "Permisos que tienen que estar marcados para marcar este")
			List<String> requiere,
			@Schema(description = "Si el rol lo tiene hoy en el centro") boolean marcado,
			@Schema(description = "Si lo tiene en la plantilla por defecto") boolean porDefecto) {

		static PermisoDePlantillaResponse from(PlantillaDeRolView.Permiso p) {
			return new PermisoDePlantillaResponse(p.codigo(), p.grupo().name(), p.grupo().nombre(), p.nombre(),
					p.descripcion(), p.requiere(), p.marcado(), p.porDefecto());
		}
	}
}
