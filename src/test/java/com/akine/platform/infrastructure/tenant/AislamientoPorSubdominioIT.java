package com.akine.platform.infrastructure.tenant;

import com.akine.TestcontainersConfiguration;
import com.akine.platform.spi.security.AccessTokenIssuer;
import com.akine.platform.spi.security.AccessTokenScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import javax.sql.DataSource;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Aislamiento por subdominio contra la cadena real y PostgreSQL (docs/diseno/multitenant-subdominios.md
 * §3.4 y §3.5): un token del centro B en el subdominio del A no pasa, y un subdominio que no es de
 * nadie responde 404 desde la aplicacion.
 */
@SpringBootTest(properties = {
		"akine.tenancy.enabled=true",
		"akine.tenancy.base-domain=akine.test",
		"akine.security.rate-limit.enabled=false"})
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class AislamientoPorSubdominioIT {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private AccessTokenIssuer tokens;

	private MockMvc mvc;
	private String slugA;
	private String slugB;
	private long orgB;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		JdbcTemplate jdbc = new JdbcTemplate(dataSource);
		String sufijo = UUID.randomUUID().toString().substring(0, 8);
		slugA = "aisla-a-" + sufijo;
		slugB = "aisla-b-" + sufijo;
		crearOrganizacion(jdbc, slugA);
		orgB = crearOrganizacion(jdbc, slugB);
	}

	@Test
	@DisplayName("Un subdominio que no es de ningun centro responde 404 desde la aplicacion")
	void subdominio_inexistente_es_404() throws Exception {
		mvc.perform(en("noexiste-" + slugA + ".akine.test"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/not-found"));
		mvc.perform(en(slugA + ".akine.test"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tipo").value("TENANT"))
				.andExpect(jsonPath("$.slug").value(slugA));
	}

	@Test
	@DisplayName("Un token del centro B en el subdominio del centro A responde 404; en el suyo pasa")
	void token_de_otro_centro_en_el_subdominio_es_404() throws Exception {
		String tokenB = tokens.issue(999_000_001L, AccessTokenScope.CONTEXT, orgB, 1L, "ORG_ADMIN", null).value();

		mvc.perform(en(slugA + ".akine.test").header("Authorization", "Bearer " + tokenB))
				.andExpect(status().isNotFound());
		mvc.perform(en(slugB + ".akine.test").header("Authorization", "Bearer " + tokenB))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("En el dominio raiz una cuenta que no es de la plataforma recibe wrong-tenant-host")
	void cuenta_de_centro_en_la_raiz_es_403() throws Exception {
		String tokenB = tokens.issue(999_000_001L, AccessTokenScope.PRE_CONTEXT, null, null, null, null).value();

		mvc.perform(en("akine.test").header("Authorization", "Bearer " + tokenB))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.type").value("https://akine.app/problems/wrong-tenant-host"));
	}

	private static MockHttpServletRequestBuilder en(String host) {
		return get("/api/v1/public/host-context").header("Host", host);
	}

	private static long crearOrganizacion(JdbcTemplate jdbc, String slug) {
		return jdbc.queryForObject("""
				INSERT INTO organization (name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, 'America/Argentina/Cordoba', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				RETURNING id""", Long.class, "Centro " + slug, slug);
	}
}
