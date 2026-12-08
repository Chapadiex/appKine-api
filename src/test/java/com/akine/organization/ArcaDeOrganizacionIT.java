package com.akine.organization;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.ArcaPruebaView;
import com.akine.organization.application.ArcaService;
import com.akine.organization.application.ArcaServiceTestSoporte;
import com.akine.organization.application.ArcaView;
import com.akine.organization.application.EstadoArca;
import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ARCA del centro contra PostgreSQL real: V84 con sus CHECK, el upsert de la fila, el bloqueo de la
 * prueba, y que la clave quede cifrada en la base.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class ArcaDeOrganizacionIT {

	private static final String CUIT = "20123456786";

	@Autowired private ArcaService arca;
	@Autowired private JdbcTemplate jdbc;

	@Test
	@DisplayName("sin fila responde SIN_CONFIGURAR en simulado y no escribe; en simulado la prueba sale bien")
	void simulado() {
		long org = insertarOrganizacion();

		ArcaView nueva = arca.ver(org);
		assertThat(nueva.estado()).isEqualTo(EstadoArca.SIN_CONFIGURAR);
		assertThat(nueva.ambiente()).isEqualTo(AmbienteArca.SIMULADO);
		assertThat(nueva.cuitSugerido()).isEqualTo(CUIT);
		assertThat(filas(org)).isZero();

		ArcaView guardada = arca.actualizar(org, "20-12345678-6", CondicionIva.MONOTRIBUTO, 2,
				AmbienteArca.SIMULADO, null, 0, null);
		assertThat(guardada.version()).isEqualTo(1);
		assertThat(guardada.estado()).isEqualTo(EstadoArca.LISTA);
		assertThat(guardada.cuit()).as("normalizado").isEqualTo(CUIT);
		assertThatThrownBy(() -> arca.actualizar(org, CUIT, CondicionIva.MONOTRIBUTO, 2, AmbienteArca.SIMULADO, null, 0, null))
				.isInstanceOf(OptimisticLockingFailureException.class);

		ArcaPruebaView prueba = arca.probar(org, null);
		assertThat(prueba.ok()).isTrue();
		assertThat(prueba.version()).isEqualTo(2);
		assertThat(arca.ver(org).ultimaPruebaOk()).isTrue();
		assertThat(eventos(org, "ORGANIZATION_ARCA_UPDATED")).isEqualTo(1);
		assertThat(eventos(org, "ORGANIZATION_ARCA_PRUEBA")).isEqualTo(1);
	}

	@Test
	@DisplayName("el pedido y el certificado quedan guardados, con la clave cifrada en la base")
	void certificado() throws Exception {
		long org = insertarOrganizacion();
		arca.actualizar(org, CUIT, CondicionIva.RESPONSABLE_INSCRIPTO, 1, AmbienteArca.HOMOLOGACION, null, 0, null);

		ArcaService.SolicitudDeCertificadoArca pedido = arca.solicitarCertificado(org, 1, null);
		assertThat(pedido.arca().estado()).isEqualTo(EstadoArca.ESPERANDO_CERTIFICADO);
		String guardada = jdbc.queryForObject(
				"SELECT clave_privada_cifrada FROM organization_arca WHERE organization_id = ?", String.class, org);
		assertThat(guardada).startsWith("v1:").doesNotContain("PRIVATE KEY");

		Instant vence = Instant.now().plus(365, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
		ArcaView conCertificado = arca.cargarCertificado(org,
				ArcaServiceTestSoporte.emitir(pedido.csrPem(), vence), null, 2, null);
		assertThat(conCertificado.estado()).isEqualTo(EstadoArca.LISTA);
		assertThat(conCertificado.certificadoVence()).isEqualTo(vence);
		assertThat(conCertificado.pedidoPendiente()).isFalse();
		assertThat(eventos(org, "ORGANIZATION_ARCA_CERTIFICADO")).isEqualTo(2);
	}

	@Test
	@DisplayName("la base rechaza un CUIT mal formado y un punto de venta fuera de rango (CHECK de V84)")
	void checks_de_la_tabla() {
		long org = insertarOrganizacion();
		arca.actualizar(org, CUIT, CondicionIva.EXENTO, 1, AmbienteArca.SIMULADO, null, 0, null);

		assertThatThrownBy(() -> jdbc.update(
				"UPDATE organization_arca SET cuit = '2012345678' WHERE organization_id = ?", org))
				.hasMessageContaining("ck_organization_arca_cuit");
		assertThatThrownBy(() -> jdbc.update(
				"UPDATE organization_arca SET punto_venta = 0 WHERE organization_id = ?", org))
				.hasMessageContaining("ck_organization_arca_punto_venta");
	}

	private int filas(long org) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM organization_arca WHERE organization_id = ?", Integer.class, org);
	}

	private int eventos(long org, String tipo) {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM audit_event WHERE organization_id = ? AND event_type = ?",
				Integer.class, org, tipo);
	}

	private long insertarOrganizacion() {
		String slug = "arca-it-" + UUID.randomUUID().toString().substring(0, 8);
		return jdbc.queryForObject("""
				INSERT INTO organization (name, slug, timezone, tax_id, active, version, created_at, updated_at)
				VALUES (?, ?, 'America/Argentina/Cordoba', '20-12345678-6', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				RETURNING id""", Long.class, "Centro sintetico " + slug, slug);
	}
}
