package com.akine.diferidos;

import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.akine.organization.application.MembershipService;
import com.akine.organization.domain.PermissionCode;
import com.akine.organization.domain.PlantillaDePermisos;
import com.akine.organization.domain.RoleCode;
import com.akine.organization.spi.DirectMembershipCommand;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Un permiso "de todo el centro" marcado en Permisos por rol rige para quien tiene ese rol en una
 * sede (08/12/2026), por HTTP y contra la base real.
 *
 * <p>Antes, la plantilla se guardaba pero el evaluador descartaba la membership de sede para las
 * decisiones sobre el centro entero: un profesional con "Ver los datos y la suscripcion del
 * centro" seguia recibiendo 403 en la suscripcion.
 */
class PlantillaDeTodoElCentroIT extends BaseEscenarioDiferido {

	@Autowired
	private MembershipService membershipService;

	private Sesion tenant;
	private String tokenDelProfesional;

	@BeforeEach
	void sembrar() {
		tenant = altaCompleta("plantilla-centro");
		Sesion kine = altaCompleta("plantilla-centro-kine");
		membershipService.createDirect(
				tenant.cuentaId(), false, tenant.organizationId(),
				new DirectMembershipCommand(kine.cuentaId(), tenant.consultorioId(), "PROFESIONAL",
						"prueba de plantilla de todo el centro"));
		tokenDelProfesional = seleccionarContexto(login(kine.email()),
				tenant.organizationId(), tenant.consultorioId());
	}

	@Test
	@DisplayName("El profesional de sede ve la suscripcion solo si su plantilla lo marca")
	void la_suscripcion_sigue_a_la_plantilla() {
		String suscripcion = "/api/v1/organizations/" + tenant.organizationId() + "/subscription";

		Respuesta sinPlantilla = get(suscripcion, tokenDelProfesional);
		assertThat(sinPlantilla.status()).as("sin marcar: %s", sinPlantilla.body()).isEqualTo(403);

		guardarPlantillaDelProfesionalCon(PermissionCode.TENANT_READ);

		Respuesta conPlantilla = get(suscripcion, tokenDelProfesional);
		assertThat(conPlantilla.status()).as("marcado: %s", conPlantilla.body()).isEqualTo(200);

		// Lo marcado no arrastra a lo demas: cambiar la configuracion sigue cerrado.
		Respuesta edicion = patch("/api/v1/organizations/" + tenant.organizationId(),
				tokenDelProfesional, "{\"name\":\"No deberia cambiar\",\"version\":0}");
		assertThat(edicion.status()).as("tenant:update sin marcar: %s", edicion.body()).isEqualTo(403);
	}

	/** La plantilla por defecto del profesional mas los permisos pedidos, como la guarda la pantalla. */
	private void guardarPlantillaDelProfesionalCon(PermissionCode... extra) {
		String permisos = Stream.concat(
						PlantillaDePermisos.porDefecto(RoleCode.PROFESIONAL).stream(), Stream.of(extra))
				.map(PermissionCode::code)
				.sorted()
				.distinct()
				.collect(Collectors.joining(" "));
		jdbc.update("""
				INSERT INTO rol_plantilla (organization_id, role_code, permisos,
				    actualizada_por_account_id, version, created_at, updated_at)
				VALUES (?, 'PROFESIONAL', ?, ?, 0, now(), now())""",
				tenant.organizationId(), permisos, tenant.cuentaId());
	}
}
