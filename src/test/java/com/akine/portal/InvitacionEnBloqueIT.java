package com.akine.portal;

import com.akine.TestcontainersConfiguration;
import com.akine.portal.PortalItSoporte.Respuesta;
import com.akine.portal.PortalItSoporte.Usuario;
import com.akine.portal.application.InvitacionEnBloqueService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Invitar a los pacientes actuales: tandas, contadores e idempotencia, contra el motor real. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {"akine.security.rate-limit.enabled=false",
				"akine.portal.invitacion-en-bloque.initial-delay-ms=600000000"})
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class InvitacionEnBloqueIT {

	@LocalServerPort private int puerto;
	@Autowired private JdbcTemplate jdbc;
	@Autowired private InvitacionEnBloqueService servicio;

	@Test
	@DisplayName("120 pacientes: invita a los que puede, cuenta los salteados y no reinvita")
	void tandas_y_contadores() {
		PortalItSoporte s = new PortalItSoporte(puerto, jdbc);
		Usuario admin = s.crearCentro("bloque");

		int conDatos = 0;
		for (int i = 0; i < 120; i++) {
			String email = i < 7 ? null : "b" + i + "-" + UUID.randomUUID() + "@ejemplo.test";
			String dni = i >= 7 && i < 10 ? null : String.valueOf(40_000_000 + i);
			long persona = s.crearPersona(admin, email, dni);
			jdbc.update("""
					INSERT INTO perfil_paciente (organization_id, persona_id, activado_en, activado_por,
					                             active, version, created_at, updated_at)
					VALUES (?, ?, CURRENT_TIMESTAMP, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
					admin.organizationId(), persona, admin.cuentaId());
			if (email != null && dni != null) {
				conDatos++;
			}
		}
		assertThat(conDatos).isEqualTo(110);
		s.prenderPortal(admin, 3);

		String ruta = "/api/v1/organizations/" + admin.organizationId() + "/portal/invitacion-en-bloque";
		Respuesta iniciado = s.post(ruta, admin.token(), "");
		assertThat(iniciado.status()).as(iniciado.body()).isEqualTo(202);
		assertThat(s.post(ruta, admin.token(), "").tipo()).endsWith("portal-invitacion-en-bloque-en-curso");

		while (servicio.procesarUnaTanda()) {
			// hasta terminar
		}
		Respuesta fin = s.get(ruta, admin.token());
		assertThat(fin.json().get("estado").asString()).isEqualTo("TERMINADO");
		assertThat(fin.json().get("invitados").asInt()).isEqualTo(110);
		assertThat(fin.json().get("salteadosSinEmail").asInt()).isEqualTo(7);
		assertThat(fin.json().get("salteadosSinDocumento").asInt()).isEqualTo(3);

		assertThat(s.post(ruta, admin.token(), "").status()).isEqualTo(202);
		while (servicio.procesarUnaTanda()) {
			// segunda vuelta
		}
		Respuesta segunda = s.get(ruta, admin.token());
		assertThat(segunda.json().get("invitados").asInt()).as("no reinvita").isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM portal_acceso WHERE organization_id = ?",
				Long.class, admin.organizationId())).isEqualTo(110L);
	}
}
