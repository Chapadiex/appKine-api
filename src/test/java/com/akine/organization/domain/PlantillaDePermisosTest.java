package com.akine.organization.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PlantillaDePermisosTest {

	@Test
	@DisplayName("Sin plantilla guardada rige la base, y guardar la plantilla por defecto da lo mismo")
	void la_plantilla_por_defecto_es_la_base() {
		for (RoleCode rol : Set.of(RoleCode.ADMINISTRATIVO, RoleCode.PROFESIONAL)) {
			assertThat(PlantillaDePermisos.aplicar(rol, Optional.empty())).isEqualTo(RolePermissions.baseOf(rol));
			assertThat(PlantillaDePermisos.aplicar(rol, Optional.of(PlantillaDePermisos.porDefecto(rol))))
					.isEqualTo(RolePermissions.baseOf(rol));
		}
	}

	@Test
	@DisplayName("Lo que no es configurable no se suma ni se quita: la secretaria nunca lee la historia clinica")
	void lo_no_configurable_queda_como_en_la_base() {
		var rige = PlantillaDePermisos.aplicar(RoleCode.ADMINISTRATIVO,
				Optional.of(Set.of(PermissionCode.HC_READ, PermissionCode.TENANT_MANAGE)));

		assertThat(rige).doesNotContainKeys(PermissionCode.HC_READ, PermissionCode.TENANT_MANAGE);
		assertThat(PlantillaDePermisos.problemas(RoleCode.ADMINISTRATIVO, Set.of(PermissionCode.HC_READ)))
				.hasSize(1);
	}

	@Test
	@DisplayName("Un permiso marcado sin el que necesita no se puede guardar")
	void los_requisitos_se_validan() {
		assertThat(PlantillaDePermisos.problemas(RoleCode.ADMINISTRATIVO, Set.of(PermissionCode.TURNO_MANAGE)))
				.containsExactly("\"Dar, mover y cancelar turnos\" necesita \"Ver la agenda y los turnos\"");
		assertThat(PlantillaDePermisos.problemas(RoleCode.ADMINISTRATIVO,
				Set.of(PermissionCode.TURNO_MANAGE, PermissionCode.TURNO_READ))).isEmpty();
	}

	@Test
	@DisplayName("La secretaria puede recibir la administracion del centro, pero nunca lo clinico ni el plan")
	void el_catalogo_cubre_la_administracion_sin_lo_clinico() {
		var rige = PlantillaDePermisos.aplicar(RoleCode.ADMINISTRATIVO, Optional.of(Set.of(
				PermissionCode.TENANT_READ, PermissionCode.TENANT_UPDATE, PermissionCode.SESION_REGISTER)));

		assertThat(rige).containsEntry(PermissionCode.TENANT_UPDATE, PermissionScope.ORGANIZACION)
				.doesNotContainKey(PermissionCode.SESION_REGISTER);
		assertThat(PlantillaDePermisos.item(RoleCode.PROFESIONAL, PermissionCode.TENANT_MANAGE)).isEmpty();
		assertThat(PlantillaDePermisos.itemsDe(RoleCode.PROFESIONAL)).hasSize(45);
	}

	@Test
	@DisplayName("Los roles de administracion no tienen plantilla")
	void solo_secretaria_y_profesional() {
		assertThat(PlantillaDePermisos.aplicar(RoleCode.ORG_ADMIN, Optional.of(Set.of())))
				.isEqualTo(RolePermissions.baseOf(RoleCode.ORG_ADMIN));
		assertThat(PlantillaDePermisos.itemsDe(RoleCode.ORG_ADMIN)).isEmpty();
	}
}
