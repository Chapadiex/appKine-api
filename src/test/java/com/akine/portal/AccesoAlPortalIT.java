package com.akine.portal;

import com.akine.TestcontainersConfiguration;
import com.akine.portal.PortalItSoporte.Respuesta;
import com.akine.portal.PortalItSoporte.Usuario;
import org.junit.jupiter.api.BeforeEach;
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

/** Invitar, verificar el documento, aceptar y revocar el acceso al portal, contra el motor real. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "akine.security.rate-limit.enabled=false")
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class AccesoAlPortalIT {

	@LocalServerPort private int puerto;
	@Autowired private JdbcTemplate jdbc;

	private PortalItSoporte s;

	@BeforeEach
	void preparar() {
		s = new PortalItSoporte(puerto, jdbc);
	}

	private static String correo() {
		return "pac-" + UUID.randomUUID() + "@ejemplo.test";
	}

	@Test
	@DisplayName("con el portal apagado, activar el perfil no invita a nadie")
	void apagado_no_invita() {
		Usuario admin = s.crearCentro("apagado");
		long persona = s.crearPersona(admin, correo(), "30111222");
		assertThat(s.activarPerfil(admin, persona).status()).isEqualTo(200);

		Respuesta estado = s.get("/api/v1/personas/" + persona + "/portal", admin.token());
		assertThat(estado.status()).as(estado.body()).isEqualTo(200);
		assertThat(estado.json().get("estado").asString()).isEqualTo("SIN_INVITAR");
		assertThat(estado.json().get("motivoSinInvitar").asString()).isEqualTo("PORTAL_APAGADO");
	}

	@Test
	@DisplayName("alta con correo y documento invita; aceptar con el documento deja el acceso ACTIVO")
	void invita_y_acepta() {
		Usuario admin = s.crearCentro("acepta");
		s.prenderPortal(admin, 3);
		Usuario paciente = s.pacienteConAcceso(admin, "ana", "30.111.222");

		long persona = s.personaDe(paciente);
		assertThat(s.estadoDelAcceso(persona)).isEqualTo("ACTIVO");
		assertThat(jdbc.queryForObject("""
				SELECT role_code || ':' || COALESCE(consultorio_id::text, 'org') FROM membership
				 WHERE account_id = ? AND organization_id = ?""", String.class,
				paciente.cuentaId(), admin.organizationId())).isEqualTo("PACIENTE:org");
		Respuesta colaboradores = s.get("/api/v1/organizations/" + admin.organizationId() + "/memberships",
				admin.token());
		assertThat(colaboradores.body()).as("un paciente no es colaborador")
				.doesNotContain("\"accountId\":" + paciente.cuentaId());
	}

	@Test
	@DisplayName("cinco documentos errados cancelan la invitacion y el acceso queda REVOCADO")
	void cinco_intentos() {
		Usuario admin = s.crearCentro("intentos");
		s.prenderPortal(admin, 3);
		long persona = s.crearPersona(admin, correo(), "30111222");
		s.activarPerfil(admin, persona);
		String token = s.tokenDeLaInvitacion(persona);

		for (int i = 0; i < 5; i++) {
			Respuesta r = s.aceptar(token, "99999999");
			assertThat(r.status()).as(r.body()).isEqualTo(400);
			assertThat(r.tipo()).endsWith("portal-documento-no-coincide");
		}
		assertThat(s.estadoDelAcceso(persona)).isEqualTo("REVOCADO");
		assertThat(s.aceptar(token, "30111222").status()).as("la invitacion ya no sirve").isEqualTo(404);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM membership m JOIN cuenta c ON c.id = m.account_id "
				+ "WHERE m.role_code = 'PACIENTE' AND m.organization_id = ?", Long.class, admin.organizationId()))
				.isZero();
	}

	@Test
	@DisplayName("sin documento el alta del paciente funciona igual y la ficha dice por que no se invito")
	void sin_documento_no_rompe_el_alta() {
		Usuario admin = s.crearCentro("sindoc");
		s.prenderPortal(admin, 3);
		long persona = s.crearPersona(admin, correo(), null);
		assertThat(s.activarPerfil(admin, persona).status()).isEqualTo(200);

		Respuesta estado = s.get("/api/v1/personas/" + persona + "/portal", admin.token());
		assertThat(estado.json().get("motivoSinInvitar").asString()).isEqualTo("SIN_DOCUMENTO");
		Respuesta invitar = s.post("/api/v1/personas/" + persona + "/portal", admin.token(), "");
		assertThat(invitar.status()).isEqualTo(409);
		assertThat(invitar.tipo()).endsWith("portal-sin-documento");
	}

	@Test
	@DisplayName("el correo de un colaborador: el alta del perfil no falla y no se invita")
	void correo_de_colaborador() {
		Usuario admin = s.crearCentro("colab");
		s.prenderPortal(admin, 3);
		String emailDelAdmin = jdbc.queryForObject("SELECT email_normalizado FROM cuenta WHERE id = ?",
				String.class, admin.cuentaId());
		long persona = s.crearPersona(admin, emailDelAdmin, "30111223");

		assertThat(s.activarPerfil(admin, persona).status()).isEqualTo(200);
		Respuesta estado = s.get("/api/v1/personas/" + persona + "/portal", admin.token());
		assertThat(estado.json().get("motivoSinInvitar").asString()).isEqualTo("YA_ES_COLABORADOR");
	}

	@Test
	@DisplayName("dar de baja el perfil revoca el acceso y la membership PACIENTE")
	void baja_del_perfil_revoca() {
		Usuario admin = s.crearCentro("baja");
		s.prenderPortal(admin, 3);
		Usuario paciente = s.pacienteConAcceso(admin, "bea", "30111224");
		long persona = s.personaDe(paciente);

		Respuesta baja = s.bajaDePerfil(admin, persona);
		assertThat(baja.status()).as(baja.body()).isEqualTo(200);
		assertThat(s.estadoDelAcceso(persona)).isEqualTo("REVOCADO");
		assertThat(jdbc.queryForObject("SELECT estado FROM membership WHERE account_id = ? AND organization_id = ?",
				String.class, paciente.cuentaId(), admin.organizationId())).isEqualTo("SUSPENDIDA");
	}

	@Test
	@DisplayName("revocado, se lo vuelve a invitar y puede volver a entrar con la misma cuenta")
	void revocar_y_volver_a_invitar() {
		Usuario admin = s.crearCentro("vuelve");
		s.prenderPortal(admin, 3);
		Usuario paciente = s.pacienteConAcceso(admin, "cami", "30111227");
		long persona = s.personaDe(paciente);
		String email = jdbc.queryForObject("SELECT email_normalizado FROM cuenta WHERE id = ?", String.class,
				paciente.cuentaId());

		assertThat(s.post("/api/v1/personas/" + persona + "/portal/revocacion", admin.token(),
				"{\"motivo\":\"Pausa\"}").status()).isEqualTo(200);
		Respuesta invitar = s.post("/api/v1/personas/" + persona + "/portal", admin.token(), "");
		assertThat(invitar.status()).as(invitar.body()).isEqualTo(200);

		Respuesta aceptada = s.aceptar(s.tokenDeLaInvitacion(persona), "30111227");
		assertThat(aceptada.status()).as(aceptada.body()).isEqualTo(200);
		assertThat(s.estadoDelAcceso(persona)).isEqualTo("ACTIVO");
		Usuario deNuevo = s.iniciarSesion(email, PortalItSoporte.PASSWORD, admin);
		assertThat(s.get("/api/v1/portal/inicio", deNuevo.token()).status()).isEqualTo(200);
	}

	@Test
	@DisplayName("si el paciente rechaza la invitacion, el centro puede volver a invitarlo")
	void rechazo_no_traba_el_acceso() {
		Usuario admin = s.crearCentro("rechazo");
		s.prenderPortal(admin, 3);
		long persona = s.crearPersona(admin, correo(), "30111228");
		s.activarPerfil(admin, persona);
		String token = s.tokenDeLaInvitacion(persona);
		assertThat(s.post("/api/v1/auth/invitations/decline", null, "{\"token\":\"" + token + "\"}").status())
				.isIn(200, 204);

		Respuesta estado = s.get("/api/v1/personas/" + persona + "/portal", admin.token());
		assertThat(estado.json().get("estado").asString()).isEqualTo("REVOCADO");
		assertThat(s.post("/api/v1/personas/" + persona + "/portal", admin.token(), "").status()).isEqualTo(200);
	}
}
