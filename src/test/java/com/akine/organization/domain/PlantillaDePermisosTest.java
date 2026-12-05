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
	@DisplayName("Lo que no es configurable no se suma ni se quita: el plan sigue siendo de la plataforma")
	void lo_no_configurable_queda_como_en_la_base() {
		var rige = PlantillaDePermisos.aplicar(RoleCode.ADMINISTRATIVO,
				Optional.of(Set.of(PermissionCode.TENANT_MANAGE)));

		assertThat(rige).doesNotContainKey(PermissionCode.TENANT_MANAGE);
		assertThat(PlantillaDePermisos.problemas(RoleCode.ADMINISTRATIVO, Set.of(PermissionCode.TENANT_MANAGE)))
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
	@DisplayName("Los dos roles ven el catalogo entero, lo clinico incluido, pero la secretaria arranca sin lo clinico")
	void el_catalogo_es_el_mismo_para_los_dos_roles() {
		var rige = PlantillaDePermisos.aplicar(RoleCode.ADMINISTRATIVO, Optional.of(Set.of(
				PermissionCode.TENANT_READ, PermissionCode.TENANT_UPDATE, PermissionCode.HC_READ,
				PermissionCode.SESION_REGISTER)));

		assertThat(rige).containsEntry(PermissionCode.TENANT_UPDATE, PermissionScope.ORGANIZACION)
				.containsEntry(PermissionCode.SESION_REGISTER, PermissionScope.CONSULTORIO);
		assertThat(PlantillaDePermisos.item(RoleCode.PROFESIONAL, PermissionCode.TENANT_MANAGE)).isEmpty();
		assertThat(PlantillaDePermisos.itemsDe(RoleCode.PROFESIONAL)).hasSize(45);
		assertThat(PlantillaDePermisos.itemsDe(RoleCode.ADMINISTRATIVO)).hasSize(45);
		assertThat(PlantillaDePermisos.porDefecto(RoleCode.ADMINISTRATIVO))
				.doesNotContain(PermissionCode.HC_READ, PermissionCode.SESION_REGISTER);
	}

	@Test
	@DisplayName("Los roles de administracion no tienen plantilla")
	void solo_secretaria_y_profesional() {
		assertThat(PlantillaDePermisos.aplicar(RoleCode.ORG_ADMIN, Optional.of(Set.of())))
				.isEqualTo(RolePermissions.baseOf(RoleCode.ORG_ADMIN));
		assertThat(PlantillaDePermisos.itemsDe(RoleCode.ORG_ADMIN)).isEmpty();
	}
}
