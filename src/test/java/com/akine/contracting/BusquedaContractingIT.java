package com.akine.contracting;

import com.akine.TestcontainersConfiguration;
import com.akine.contracting.domain.Financiador;
import com.akine.contracting.domain.FinanciadorCatalogo;
import com.akine.contracting.infrastructure.FinanciadorCatalogoRepository;
import com.akine.contracting.infrastructure.FinanciadorRepository;
import com.akine.person.support.CoberturaFixtures;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La busqueda {@code q} de financiadores de la organizacion y del catalogo global de la
 * plataforma contra PostgreSQL real, en los campos que se sumaron: observaciones, email y
 * telefono de contacto (organizacion) y motivo de baja, nombre y codigo de planes (catalogo).
 *
 * <p>El catalogo es global: cada test usa un token unico para no cruzarse con otras filas.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class BusquedaContractingIT {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private FinanciadorRepository financiadores;
	@Autowired private FinanciadorCatalogoRepository catalogo;

	private List<Long> propios(long org, String q) {
		return financiadores.buscar(org, TextoDeBusqueda.patronLike(q), -1, null).stream()
				.map(Financiador::getId).toList();
	}

	@Test
	@DisplayName("financiadores: q encuentra por observaciones, email y telefono de contacto con otras mayusculas y tildes; no trae el que no coincide")
	void financiadores_por_contacto_y_observaciones() {
		var datos = new CoberturaFixtures(jdbc);
		long org = datos.organizacion();
		long a = datos.financiador(org);
		long otro = datos.financiador(org);
		jdbc.update("""
				UPDATE financiador SET observaciones = 'Atiende sólo en Córdoba capital',
				       email_contacto = 'Convenios.Ñandú@Ejemplo.TEST', telefono_contacto = '+54 351 555-0199'
				 WHERE id = ?""", a);
		jdbc.update("UPDATE financiador SET observaciones = 'Otro texto' WHERE id = ?", otro);

		assertThat(propios(org, "SOLO EN CORDOBA")).containsExactly(a);
		assertThat(propios(org, "convenios.nandu@EJEMPLO")).containsExactly(a);
		assertThat(propios(org, "555-0199")).containsExactly(a);
		assertThat(propios(org, "texto")).containsExactly(otro);
		assertThat(propios(org, "inexistente")).isEmpty();
	}

	@Test
	@DisplayName("financiadores: sin texto el patron es null o vacio y devuelve todos")
	void financiadores_sin_texto() {
		var datos = new CoberturaFixtures(jdbc);
		long org = datos.organizacion();
		long a = datos.financiador(org);
		long b = datos.financiador(org);

		assertThat(financiadores.buscar(org, "%", -1, null)).extracting(Financiador::getId)
				.containsExactlyInAnyOrder(a, b);
	}

	private long catalogo(String token, String observaciones) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO financiador_catalogo (codigo, nombre, tipo, observaciones, active, version,
				                                  created_at, updated_at)
				VALUES (?, ?, 'OTRO', ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "CAT-" + token, "Catalogo " + token, observaciones);
	}

	private List<Long> delCatalogo(String q) {
		return catalogo.buscar(TextoDeBusqueda.patronLike(q), -1, null).stream()
				.map(FinanciadorCatalogo::getId).toList();
	}

	@Test
	@DisplayName("catalogo: q encuentra por motivo de baja, con otro caso de mayusculas y tildes, y no trae el vigente")
	void catalogo_por_motivo_de_baja() {
		String token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		long dado = catalogo(token + "a", null);
		long vigente = catalogo(token + "b", null);
		jdbc.update("""
				UPDATE financiador_catalogo SET active = false, deleted_at = CURRENT_TIMESTAMP,
				       deactivation_reason = ? WHERE id = ?""", "Fusión con otra entidad " + token, dado);

		assertThat(delCatalogo("FUSION CON OTRA ENTIDAD " + token.toUpperCase())).containsExactly(dado);
		assertThat(delCatalogo("fusión con otra entidad " + token + "zz")).isEmpty();
		assertThat(delCatalogo(token + "b")).containsExactly(vigente);
	}

	@Test
	@DisplayName("catalogo: q encuentra por nombre y por codigo de un plan del financiador, y no trae uno sin planes coincidentes")
	void catalogo_por_plan() {
		String token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		long conPlan = catalogo(token + "a", null);
		long sinPlan = catalogo(token + "b", null);
		jdbc.update("""
				INSERT INTO plan_catalogo (financiador_catalogo_id, codigo, nombre, vigencia_desde,
				                           requiere_autorizacion, requiere_credencial, active, version,
				                           created_at, updated_at)
				VALUES (?, ?, ?, '2020-01-01', false, true, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", conPlan, "PL-" + token, "Plan Clásico Ñandú " + token);
		jdbc.update("""
				INSERT INTO plan_catalogo (financiador_catalogo_id, codigo, nombre, vigencia_desde,
				                           requiere_autorizacion, requiere_credencial, active, version,
				                           created_at, updated_at)
				VALUES (?, ?, ?, '2020-01-01', false, true, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", sinPlan, "PX-" + token, "Plan Basico " + token);

		assertThat(delCatalogo("CLASICO NANDU " + token)).containsExactly(conPlan);
		assertThat(delCatalogo("pl-" + token.toUpperCase())).containsExactly(conPlan);
		assertThat(delCatalogo("px-" + token)).containsExactly(sinPlan);
		assertThat(delCatalogo("plan " + token + "zz")).isEmpty();
	}
}
