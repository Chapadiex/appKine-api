package com.akine.portal.infrastructure;

import com.akine.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@code V67} contra el motor: los dos unicos parciales y los CHECK de {@code portal_acceso}. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class PortalMigracionIT {

	@Autowired private JdbcTemplate jdbc;

	private final long org = ThreadLocalRandom.current().nextLong(1_000_000, 9_000_000);

	private void insertar(long persona, String estado, Long cuenta, Long membership, String motivo) {
		jdbc.update("""
				INSERT INTO portal_acceso (organization_id, persona_id, email_normalizado, estado,
				    account_id, membership_id, invitado_por_account_id, invitado_en, activo_desde,
				    revocado_en, revocado_motivo, created_at, updated_at)
				VALUES (?, ?, 'p@x.test', ?, ?, ?, 1, now(),
				    CASE WHEN ? = 'ACTIVO' THEN now() END,
				    CASE WHEN ? = 'REVOCADO' THEN now() END, ?, now(), now())""",
				org, persona, estado, cuenta, membership, estado, estado, motivo);
	}

	@Test
	@DisplayName("una persona tiene un solo acceso vivo; revocada, se puede volver a invitar")
	void un_acceso_vivo_por_persona() {
		insertar(10, "INVITADO", null, null, null);
		assertThatThrownBy(() -> insertar(10, "INVITADO", null, null, null))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uk_portal_acceso_persona_viva");

		jdbc.update("UPDATE portal_acceso SET estado = 'REVOCADO', revocado_en = now(), revocado_motivo = 'x' "
				+ "WHERE organization_id = ? AND persona_id = 10", org);
		assertThatCode(() -> insertar(10, "INVITADO", null, null, null)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("una cuenta representa a una sola persona activa por centro")
	void una_persona_activa_por_cuenta() {
		insertar(20, "ACTIVO", 500L, 900L, null);
		assertThatThrownBy(() -> insertar(21, "ACTIVO", 500L, 901L, null))
				.hasMessageContaining("uk_portal_acceso_cuenta_activa");
		assertThatCode(() -> insertar(22, "REVOCADO", 500L, 902L, "baja")).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("ACTIVO exige cuenta y membership; REVOCADO exige motivo")
	void checks_de_estado() {
		assertThatThrownBy(() -> insertar(30, "ACTIVO", null, null, null))
				.hasMessageContaining("ck_portal_acceso_activo_con_cuenta");
		assertThatThrownBy(() -> insertar(31, "REVOCADO", null, null, null))
				.hasMessageContaining("ck_portal_acceso_revocado_con_motivo");
	}

	@Test
	@DisplayName("un solo pedido de invitacion en bloque en curso por centro")
	void un_bloque_en_curso() {
		String sql = """
				INSERT INTO portal_invitacion_en_bloque (organization_id, estado, pedido_por_account_id,
				    iniciado_en, created_at, updated_at) VALUES (?, 'EN_CURSO', 1, now(), now(), now())""";
		jdbc.update(sql, org);
		assertThatThrownBy(() -> jdbc.update(sql, org))
				.hasMessageContaining("uk_portal_invitacion_en_bloque_en_curso");
	}
}
