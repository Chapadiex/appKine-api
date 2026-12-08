package com.akine.organization;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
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
 * {@code ia_credencial_del_centro} contra PostgreSQL: la clave cifrada y atada a su centro, las reglas que viven
 * en los CHECK, la version que no se repite nunca y que lo cifrado antes del 07/12/2026 (V87) sigue
 * descifrandose.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
		properties = "akine.asistente.clave-cifrado=clave-de-prueba-ia")
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class IaCredencialPersistenciaIT {

	private static final String CLAVE = "sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY";
	/** Cifrada con el codigo de la tabla de V87 (CifradorDeTokens, proposito y dato asociado de asistente_proveedor_del_centro). */
	private static final long ORG_DE_V87 = 987_654_321L;
	private static final String CIFRADA_EN_V87 = "v1:adBjwCzeH7YQNCe8:pIIjsWtqydomsiEr7ltak3lPKqJpkp6pvYRNMGrKgBR60K0L1ZGqGUYO+dl7KDYkaR0bR4cmt2sdQ3AggutyN2H1XX+Q6OXcIFh6xO2JzRaJOyUSO4az";

	@Autowired JdbcTemplate jdbc;
	@Autowired IaCredencialRepositoryPort credenciales;
	@Autowired com.akine.organization.domain.port.IaWorkspaceRepositoryPort workspaces;

	private long organizacion(String s) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO organization (name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, 'America/Argentina/Cordoba', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				"Centro " + s, "ia-cred-it-" + s);
	}

	private long cuenta(String s) {
		String email = "ia-cred-" + s + "@ejemplo.test";
		return InsertarConId.insertar(jdbc, """
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado, active, version, created_at,
				                    updated_at)
				VALUES (?, ?, 'Sintetico', 'DePrueba', 'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				email, email);
	}

	@Test
	void la_clave_se_guarda_cifrada_se_descifra_solo_en_su_centro_y_borrarla_la_quita() {
		String s = UUID.randomUUID().toString().substring(0, 8);
		long org = organizacion(s);
		long otra = organizacion(s + "b");
		long cuenta = cuenta(s);

		assertThat(credenciales.buscar(org)).isEmpty();
		credenciales.guardar(org, IaCredencial.Origen.CENTRO, CLAVE, cuenta, Instant.now(), null, null);

		String guardada = jdbc.queryForObject("SELECT clave_cifrada FROM ia_credencial_del_centro WHERE organization_id = ?",
				String.class, org);
		assertThat(guardada).startsWith("v1:").doesNotContain("sk-ant").doesNotContain("W9xY");
		IaCredencial leida = credenciales.buscar(org).orElseThrow();
		assertThat(leida.clave()).isEqualTo(CLAVE);
		assertThat(leida.ultimos4()).isEqualTo("W9xY");
		assertThat(leida.origen()).isEqualTo(IaCredencial.Origen.CENTRO);
		assertThat(leida.proveedor()).isEqualTo("ANTHROPIC");
		assertThat(leida.cargadaPor()).isEqualTo(cuenta);
		assertThat(leida.toString()).doesNotContain(CLAVE);

		// El cifrado copiado a la fila de otro centro no se descifra: queda como credencial inutilizable.
		jdbc.update("""
				INSERT INTO ia_credencial_del_centro (organization_id, origen, clave_cifrada, clave_ultimos4, cargada_en,
				                                      creado_en, actualizado_en)
				VALUES (?, 'CENTRO', ?, 'W9xY', now(), now(), now())""", otra, guardada);
		IaCredencial copiada = credenciales.buscar(otra).orElseThrow();
		assertThat(copiada.clave()).isNull();
		assertThat(copiada.utilizable()).isFalse();

		assertThat(credenciales.borrar(org, IaCredencial.Origen.PLATAFORMA)).as("de otro origen no se borra").isFalse();
		assertThat(credenciales.buscar(org)).isPresent();
		assertThat(credenciales.borrar(org, IaCredencial.Origen.CENTRO)).isTrue();
		assertThat(credenciales.buscar(org)).isEmpty();
	}

	@Test
	void el_modelo_elegido_se_guarda_sin_clave_y_se_reemplaza() {
		long org = organizacion(UUID.randomUUID().toString().substring(0, 8));
		assertThat(credenciales.modeloElegido(org)).isEmpty();

		credenciales.elegirModelo(org, "claude-sonnet-5-5", null, Instant.now());
		credenciales.elegirModelo(org, "claude-haiku-5-5", null, Instant.now());

		assertThat(credenciales.modeloElegido(org)).contains("claude-haiku-5-5");
		assertThat(credenciales.buscar(org)).isEmpty();
	}

	@Test
	void la_version_cambia_con_cada_escritura_y_no_se_repite_aunque_se_borre_y_se_vuelva_a_cargar() {
		long org = organizacion(UUID.randomUUID().toString().substring(0, 8));
		credenciales.guardar(org, IaCredencial.Origen.CENTRO, CLAVE, null, Instant.now(), null, null);
		long primera = credenciales.buscar(org).orElseThrow().version();

		credenciales.guardar(org, IaCredencial.Origen.CENTRO, CLAVE + "x", null, Instant.now(), null, null);
		long segunda = credenciales.buscar(org).orElseThrow().version();
		assertThat(segunda).isGreaterThan(primera);

		credenciales.borrar(org, IaCredencial.Origen.CENTRO);
		credenciales.guardar(org, IaCredencial.Origen.CENTRO, CLAVE, null, Instant.now(), null, null);
		// Con un contador por fila volveria a empezar y el cliente HTTP viejo se reusaria con la clave borrada.
		assertThat(credenciales.buscar(org).orElseThrow().version()).isGreaterThan(segunda);
	}

	@Test
	void la_credencial_de_plataforma_lleva_workspace_y_modelo_y_pisa_a_la_del_centro() {
		long org = organizacion(UUID.randomUUID().toString().substring(0, 8));
		credenciales.guardar(org, IaCredencial.Origen.CENTRO, CLAVE, null, Instant.now(), null, null);

		credenciales.guardar(org, IaCredencial.Origen.PLATAFORMA, CLAVE + "p", null, Instant.now(), "wrkspc_01",
				"claude-opus-5-5");

		IaCredencial leida = credenciales.buscar(org).orElseThrow();
		assertThat(leida.origen()).isEqualTo(IaCredencial.Origen.PLATAFORMA);
		assertThat(leida.workspaceId()).isEqualTo("wrkspc_01");
		assertThat(leida.modelo()).isEqualTo("claude-opus-5-5");
		assertThat(leida.clave()).isEqualTo(CLAVE + "p");
	}

	@Test
	void api_key_id_modelo_y_credencial_de_plataforma_de_la_pagina_del_listado() {
		long org = organizacion(UUID.randomUUID().toString().substring(0, 8));
		long delCentro = organizacion(UUID.randomUUID().toString().substring(0, 8));
		credenciales.guardar(delCentro, IaCredencial.Origen.CENTRO, CLAVE, null, Instant.now(), null, null);
		credenciales.guardar(org, IaCredencial.Origen.PLATAFORMA, CLAVE, null, Instant.now(), "wrkspc_01", null);
		assertThat(credenciales.apiKeyIdDe(org)).isEmpty();

		credenciales.fijarApiKeyId(org, "apikey_01A");
		assertThat(credenciales.apiKeyIdDe(org)).contains("apikey_01A");
		// Una clave nueva reemplaza a la anterior: su api_key_id ya no vale.
		long version = credenciales.buscar(org).orElseThrow().version();
		credenciales.guardar(org, IaCredencial.Origen.PLATAFORMA, CLAVE + "n", null, Instant.now(), "wrkspc_01", null);
		assertThat(credenciales.apiKeyIdDe(org)).isEmpty();

		assertThat(credenciales.cambiarModelo(org, "claude-haiku-5-5")).isTrue();
		IaCredencial leida = credenciales.buscar(org).orElseThrow();
		assertThat(leida.modelo()).isEqualTo("claude-haiku-5-5");
		assertThat(leida.version()).isGreaterThan(version);
		assertThat(credenciales.cambiarModelo(delCentro, "claude-haiku-5-5")).as("la del centro no lleva modelo").isFalse();

		assertThat(credenciales.conCredencialDePlataforma(java.util.List.of(org, delCentro))).containsExactly(org);
		assertThat(credenciales.conCredencialDePlataforma(java.util.List.of())).isEmpty();
		assertThatThrownBy(() -> jdbc.update("UPDATE ia_credencial_del_centro SET api_key_id = 'x' WHERE organization_id = ?",
				delCentro)).as("api_key_id es solo de plataforma").hasMessageContaining("ck_ia_credencial_del_centro_api_key");
	}

	@Test
	void el_workspace_del_centro_se_guarda_se_reemplaza_y_se_borra() {
		long org = organizacion(UUID.randomUUID().toString().substring(0, 8));
		assertThat(workspaces.buscar(org)).isEmpty();

		workspaces.guardar(org, "wrkspc_01", "akine-centro-1-x", null, Instant.now());
		workspaces.guardar(org, "wrkspc_02", "akine-centro-1-y", null, Instant.now());

		var w = workspaces.buscar(org).orElseThrow();
		assertThat(w.workspaceId()).isEqualTo("wrkspc_02");
		assertThat(w.nombre()).isEqualTo("akine-centro-1-y");
		assertThat(workspaces.borrar(org)).isTrue();
		assertThat(workspaces.buscar(org)).isEmpty();
	}

	@Test
	void la_base_no_deja_workspace_ni_modelo_en_la_credencial_del_centro_ni_un_origen_desconocido() {
		long org = organizacion(UUID.randomUUID().toString().substring(0, 8));

		assertThatThrownBy(() -> credenciales.guardar(org, IaCredencial.Origen.CENTRO, CLAVE, null, Instant.now(),
				"wrkspc_01", null)).hasMessageContaining("Workspace y modelo son de la credencial de plataforma");
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO ia_credencial_del_centro (organization_id, origen, clave_cifrada, clave_ultimos4, modelo,
				                                      cargada_en, creado_en, actualizado_en)
				VALUES (?, 'CENTRO', 'v1:a:b', 'abcd', 'claude-opus-5-5', now(), now(), now())""", org))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("ck_ia_credencial_del_centro_propios");
		assertThatThrownBy(() -> jdbc.update("""
				INSERT INTO ia_credencial_del_centro (organization_id, origen, clave_cifrada, clave_ultimos4, cargada_en,
				                                      creado_en, actualizado_en)
				VALUES (?, 'OTRO', 'v1:a:b', 'abcd', now(), now(), now())""", org))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("ck_ia_credencial_del_centro_origen");
	}

	/**
	 * Lo que V88 copia de V87 sin tocar: el proposito y el dato asociado no cambiaron, asi que una clave que un
	 * centro cargo antes de la IA por plan se descifra con el repositorio nuevo.
	 */
	@Test
	void una_clave_cifrada_antes_de_la_ia_por_plan_sigue_descifrandose() {
		jdbc.update("""
				INSERT INTO organization (id, name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, 'Centro de V87', 'ia-cred-it-v87', 'America/Argentina/Cordoba', true, 0, now(), now())
				ON CONFLICT (id) DO NOTHING""", ORG_DE_V87);
		jdbc.update("DELETE FROM ia_credencial_del_centro WHERE organization_id = ?", ORG_DE_V87);
		jdbc.update("""
				INSERT INTO ia_credencial_del_centro (organization_id, origen, clave_cifrada, clave_ultimos4, cargada_en,
				                                      creado_en, actualizado_en)
				VALUES (?, 'CENTRO', ?, 'W9xY', now(), now(), now())""", ORG_DE_V87, CIFRADA_EN_V87);

		IaCredencial leida = credenciales.buscar(ORG_DE_V87).orElseThrow();

		assertThat(leida.clave()).isEqualTo(CLAVE);
		jdbc.update("DELETE FROM ia_credencial_del_centro WHERE organization_id = ?", ORG_DE_V87);
	}
}
