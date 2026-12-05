package com.akine.organization.application;

import com.akine.organization.domain.PlantillaDePermisos;
import com.akine.organization.domain.RoleCode;

import java.util.List;

/**
 * La plantilla de un rol en un centro, lista para la pantalla de checkboxes.
 *
 * @param personalizada si el centro la guardo alguna vez; si no, rige la base
 * @param version       version de la fila; 0 si nunca se guardo
 */
public record PlantillaDeRolView(RoleCode rol, boolean personalizada, long version, List<Permiso> permisos) {

	/**
	 * @param marcado    si el rol lo tiene hoy en el centro
	 * @param porDefecto si lo tiene en la plantilla por defecto
	 */
	public record Permiso(
			String codigo, PlantillaDePermisos.Grupo grupo, String nombre, String descripcion,
			List<String> requiere, boolean marcado, boolean porDefecto) {
	}
}
