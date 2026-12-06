package com.akine.assistant;

import com.akine.TestcontainersConfiguration;
import com.akine.assistant.domain.EleccionDeProveedor;
import com.akine.assistant.domain.ProveedorDelCentro;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code asistente_proveedor_del_centro} contra PostgreSQL: la clave cifrada y atada a su centro, las
 * reglas que viven en los CHECK y la version que sube con cada cambio.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class ProveedorDelCentroPersistenciaIT {

	private static final String CLAVE = "sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY";

	@Autowired JdbcTemplate jdbc;
	@Autowired ProveedoresDeLosCentros centros;

	private long organizacion(String s) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO organization (name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, 'America/Argentina/Cordoba', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				"Centro " + s, "proveedor-it-" + s);
	}

	private long cuenta(String s) {
		String email = "proveedor-" + s + "@ejemplo.test";
		return InsertarConId.insertar(jdbc, """
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado, active, version, created_at,
				                    updated_at)
				VALUES (?, ?, 'Sintetico', 'DePrueba', 'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				email, email);
	}

	@Test
	void la_clave_se_guarda_cifrada_se_descifra_solo_en_su_centro_y_borrarla_vuelve_al_servidor() {
		String s = UUID.randomUUID().toString().substring(0, 8);
		long org = organizacion(s);
		long otra = organizacion(s + "b");
		long cuenta = cuenta(s);
		Instant ahora = Instant.now();

		assertThat(centros.buscar(org)).isEmpty();
		centros.guardarClave(org, CLAVE, cuenta, ahora);

		String guardada = jdbc.queryForObject(
				"SELECT clave_anthropic_cifrada FROM asistente_proveedor_del_centro WHERE organization_id = ?",
				String.class, org);
		assertThat(guardada).startsWith("v1:").doesNotContain("sk-ant").doesNotContain("W9xY");
		ProveedorDelCentro leido = centros.buscar(org).orElseThrow();
		assertThat(leido.claveAnthropic()).isEqualTo(CLAVE);
		assertThat(leido.ultimos4()).isEqualTo("W9xY");
		assertThat(leido.eleccion()).isEqualTo(EleccionDeProveedor.SERVIDOR);
		assertThat(leido.cargadaPor()).isEqualTo(cuenta);

		// El cifrado copiado a la fila de otro centro no se descifra: queda como clave inutilizable.
		jdbc.update("""
				INSERT INTO asistente_proveedor_del_centro (organization_id, clave_anthropic_cifrada, clave_ultimos4,
				                                            creado_en, actualizado_en)
				VALUES (?, ?, 'W9xY', now(), now())""", otra, guardada);
		ProveedorDelCentro copiado = centros.buscar(otra).orElseThrow();
		assertThat(copiado.claveAnthropic()).isNull();
		assertThat(copiado.tieneClave()).isTrue();

		centros.elegir(org, EleccionDeProveedor.CLAUDE, ahora);
		ProveedorDelCentro conClaude = centros.buscar(org).orElseThrow();
		assertThat(conClaude.usaClaude()).isTrue();
		assertThat(conClaude.version()).isGreaterThan(leido.version());

		centros.borrarClave(org, ahora);
		ProveedorDelCentro borrado = centros.buscar(org).orElseThrow();
		assertThat(borrado.eleccion()).isEqualTo(EleccionDeProveedor.SERVIDOR);
		assertThat(borrado.tieneClave()).isFalse();
		assertThat(borrado.cargadaPor()).isNull();
		assertThat(borrado.version()).isGreaterThan(conClaude.version());
	}

	@Test
	void la_base_no_deja_elegir_claude_sin_clave() {
		long org = organizacion(UUID.randomUUID().toString().substring(0, 8));

		assertThatThrownBy(() -> centros.elegir(org, EleccionDeProveedor.CLAUDE, Instant.now()))
				.isInstanceOf(DataIntegrityViolationException.class);
	}
}
