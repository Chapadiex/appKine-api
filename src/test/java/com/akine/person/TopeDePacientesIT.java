package com.akine.person;

import com.akine.TestcontainersConfiguration;
import com.akine.identity.application.AltaDeCentroPlataformaService;
import com.akine.organization.domain.exception.PlanLimitExceededException;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.AltaDeCentro;
import com.akine.organization.spi.LimitCode;
import com.akine.organization.spi.Servicio;
import com.akine.person.application.OperatingActor;
import com.akine.person.application.PerfilPacienteService;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.EnumSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tope de pacientes activos del plan (28/11/2026, spec de pago §16) contra la base real: el plan
 * Inicial admite 20 perfiles de paciente vigentes y el 21 recibe {@code plan-limit-exceeded}; el
 * plan Centro no tiene tope. Las personas sin perfil (alumnos de clases) no cuentan.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class TopeDePacientesIT {

	/** El PLATFORM_ADMIN sembrado por las migraciones. */
	private static final long PLATAFORMA = 1L;

	@Autowired private AltaDeCentroPlataformaService alta;
	@Autowired private PerfilPacienteService perfiles;
	@Autowired private JdbcTemplate jdbc;

	@Test
	@DisplayName("Inicial: con 20 pacientes activos el 21 es 409 plan-limit-exceeded; un alumno sin perfil no cuenta")
	void inicial_rechaza_el_paciente_21() {
		Centro centro = centro("BASE");
		for (int i = 0; i < 20; i++) {
			pacienteActivo(centro, i);
		}
		insertarPersona(centro, "alumno"); // sin perfil: no ocupa cupo
		long numero21 = insertarPersona(centro, "veintiuno");

		assertThatThrownBy(() -> perfiles.activar(centro.actor(), numero21, null))
				.isInstanceOfSatisfying(PlanLimitExceededException.class, e -> {
					assertThat(e.getLimitCode()).isEqualTo(LimitCode.MAX_PACIENTES);
					assertThat(e.getLimitValue()).isEqualTo(20);
					assertThat(e.getCurrentUsage()).isEqualTo(20L);
				});
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM perfil_paciente WHERE organization_id = ? AND active",
				Integer.class, centro.organizationId())).isEqualTo(20);
	}

	@Test
	@DisplayName("Centro: sin tope de pacientes, el 21 se activa")
	void centro_no_tiene_tope() {
		Centro centro = centro("RED");
		for (int i = 0; i < 20; i++) {
			pacienteActivo(centro, i);
		}
		long numero21 = insertarPersona(centro, "veintiuno");

		assertThat(perfiles.activar(centro.actor(), numero21, null).esPaciente()).isTrue();
	}

	private record Centro(long organizationId, OperatingActor actor) {
	}

	private Centro centro(String plan) {
		String sufijo = UUID.randomUUID().toString().substring(0, 8);
		var resultado = alta.darDeAlta(new AltaDeCentro.Comando("Centro Tope " + sufijo, null, null, plan,
				EnumSet.of(Servicio.KINESIOLOGIA), EnumSet.noneOf(Adicional.class), true, null, PLATAFORMA),
				"tope-" + sufijo + "@centro.test");
		long cuenta = insertarCuenta(sufijo);
		jdbc.update("""
				INSERT INTO membership (organization_id, consultorio_id, account_id, role_code,
				                        is_founder, valid_from, estado, active, version,
				                        created_at, updated_at)
				VALUES (?, ?, ?, 'CONSULTORIO_ADMIN', false,
				        (CURRENT_TIMESTAMP - INTERVAL '5 years'), 'ACTIVA', true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", resultado.organizationId(), resultado.consultorioId(), cuenta);
		return new Centro(resultado.organizationId(),
				new OperatingActor(cuenta, false, resultado.organizationId(), resultado.consultorioId()));
	}

	private long insertarCuenta(String sufijo) {
		String email = "tope-admin-" + sufijo + "@centro.test";
		return InsertarConId.insertar(jdbc, """
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado,
				                    active, version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', 'DePrueba', 'ACTIVA', true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", email, email);
	}

	private void pacienteActivo(Centro centro, int i) {
		long persona = insertarPersona(centro, "paciente" + i);
		jdbc.update("""
				INSERT INTO perfil_paciente (organization_id, persona_id, activado_en, activado_por,
				                             created_at, updated_at)
				VALUES (?, ?, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", centro.organizationId(), persona, centro.actor().accountId());
	}

	private long insertarPersona(Centro centro, String nombre) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO persona (organization_id, apellido, nombre, apellido_clave, nombre_clave,
				                     created_at, updated_at)
				VALUES (?, 'Sintetica', ?, 'SINTETICA', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", centro.organizationId(), nombre, nombre.toUpperCase());
	}
}
