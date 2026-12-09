package com.akine.portal;

import com.akine.TestcontainersConfiguration;
import com.akine.portal.PortalItSoporte.Respuesta;
import com.akine.portal.PortalItSoporte.Usuario;
import com.akine.scheduling.AgendaFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** El portal del paciente de punta a punta: aislamiento, reserva, cancelacion, tratamiento y clases. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "akine.security.rate-limit.enabled=false")
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class PortalDelPacienteIT {

	@LocalServerPort private int puerto;
	@Autowired private JdbcTemplate jdbc;

	private PortalItSoporte s;
	private Usuario admin;
	private long ofertaId;
	private Instant proximoLunes;

	@BeforeEach
	void preparar() {
		s = new PortalItSoporte(puerto, jdbc);
		admin = s.crearCentro("portal");
		jdbc.update("UPDATE consultorio SET agenda_habilitada = true, timezone = ? WHERE id = ?",
				AgendaFixtures.ZONA, admin.consultorioId());
		ofertaId = new AgendaFixtures(jdbc).poblar(admin.organizationId(), admin.consultorioId(), admin.cuentaId(),
				1, false).ofertaId();
		s.prenderPortal(admin, 3, ofertaId);
		ZoneId zona = ZoneId.of(AgendaFixtures.ZONA);
		// Dos dias como minimo: un domingo despues de las 10, "manana" quedaba dentro de las 24 h del plazo
		// de cancelacion y reservar_y_cancelar daba 409.
		LocalDate lunes = LocalDate.now(zona).plusDays(2).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
		proximoLunes = lunes.atTime(10, 0).atZone(zona).toInstant();
	}

	private Respuesta reservar(Usuario paciente, Instant inicio) {
		return s.postIdempotente("/api/v1/portal/turnos", paciente.token(),
				"{\"ofertaId\":" + ofertaId + ",\"inicio\":\"" + inicio + "\"}", UUID.randomUUID().toString());
	}

	@Test
	@DisplayName("un paciente entra a su portal y a nada de staff; revocado, pierde el portal en el proximo pedido")
	void aislamiento() {
		Usuario ana = s.pacienteConAcceso(admin, "ana", "30111222");

		assertThat(s.get("/api/v1/portal/inicio", ana.token()).status()).isEqualTo(200);
		assertThat(s.get("/api/v1/consultorios/" + admin.consultorioId() + "/ofertas", ana.token()).status())
				.as("una lectura de staff que autorizaba por pertenencia").isEqualTo(403);
		assertThat(s.get("/api/v1/personas", ana.token()).status()).isEqualTo(403);
		assertThat(s.get("/api/v1/organizations/" + admin.organizationId() + "/marca", ana.token()).status())
				.as("la marca del centro si").isEqualTo(200);

		long persona = s.personaDe(ana);
		Respuesta revocar = s.post("/api/v1/personas/" + persona + "/portal/revocacion", admin.token(),
				"{\"motivo\":\"Pedido del paciente\"}");
		assertThat(revocar.status()).as(revocar.body()).isEqualTo(200);
		// La membership PACIENTE quedo revocada: el filtro de contexto ya no la encuentra y responde 404
		// antes de llegar al portal, igual que para un colaborador desvinculado.
		Respuesta despues = s.get("/api/v1/portal/inicio", ana.token());
		assertThat(despues.status()).isIn(403, 404);
		assertThat(s.get("/api/v1/portal/turnos", ana.token()).body()).doesNotContain("\"id\"");
	}

	@Test
	@DisplayName("los servicios traen direccion y coordenadas de la sede solo si la sede publica su direccion")
	void ubicacion_de_la_sede() {
		Usuario ana = s.pacienteConAcceso(admin, "ana", "30111225");
		jdbc.update("UPDATE consultorio SET calle = 'Av. Colon', numero = '1234', latitud = -31.412345, "
				+ "longitud = -64.191234, ubicacion_origen = 'MANUAL', direccion_publica = true WHERE id = ?",
				admin.consultorioId());

		Respuesta publica = s.get("/api/v1/portal/ofertas", ana.token());
		assertThat(publica.status()).as(publica.body()).isEqualTo(200);
		var oferta = publica.json().get(0);
		assertThat(oferta.get("direccion").asString()).startsWith("Av. Colon 1234");
		assertThat(oferta.get("latitud").decimalValue()).isEqualByComparingTo("-31.412345");
		assertThat(oferta.get("longitud").decimalValue()).isEqualByComparingTo("-64.191234");

		jdbc.update("UPDATE consultorio SET direccion_publica = false WHERE id = ?", admin.consultorioId());
		var oculta = s.get("/api/v1/portal/ofertas", ana.token()).json().get(0);
		// Los nulos no viajan (default-property-inclusion: non_null).
		assertThat(oculta.has("latitud")).as("la sede eligio no publicar su ubicacion").isFalse();
		assertThat(oculta.has("longitud")).isFalse();
		assertThat(oculta.has("direccion")).isFalse();
	}

	@Test
	@DisplayName("una practica que no esta en la lista guardada del portal (creada despues de guardar) se ofrece y se reserva")
	void practica_creada_despues_de_guardar() {
		// La configuracion guardada antes de dar de alta la practica: la lista queda vacia.
		s.prenderPortal(admin, 3);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM portal_oferta WHERE organization_id = ?",
				Long.class, admin.organizationId())).isZero();
		Usuario ana = s.pacienteConAcceso(admin, "ana", "30111226");

		Respuesta listado = s.get("/api/v1/portal/ofertas", ana.token());
		assertThat(listado.status()).as(listado.body()).isEqualTo(200);
		assertThat(listado.body()).contains("\"ofertaId\":" + ofertaId);

		Respuesta reserva = reservar(ana, proximoLunes);
		assertThat(reserva.status()).as(reserva.body()).isEqualTo(201);
	}

	@Test
	@DisplayName("reserva: fuera de ventana es 409; la buena queda con origen PORTAL y otro paciente no la cancela")
	void reservar_y_cancelar() {
		Usuario ana = s.pacienteConAcceso(admin, "ana", "30111223");
		Usuario beto = s.pacienteConAcceso(admin, "beto", "30111224");

		Respuesta cerca = reservar(ana, Instant.now().plusSeconds(3600));
		assertThat(cerca.status()).as(cerca.body()).isEqualTo(409);
		assertThat(cerca.tipo()).endsWith("portal-fuera-de-ventana");

		Respuesta horarios = s.post("/api/v1/portal/disponibilidad", ana.token(), "{\"ofertaId\":" + ofertaId + "}");
		assertThat(horarios.status()).as(horarios.body()).isEqualTo(200);
		assertThat(horarios.json().size()).isPositive();

		Respuesta reserva = reservar(ana, proximoLunes);
		assertThat(reserva.status()).as(reserva.body()).isEqualTo(201);
		long turnoId = reserva.json().get("id").asLong();
		assertThat(reserva.json().get("origen").asString()).isEqualTo("PORTAL");
		assertThat(s.get("/api/v1/portal/turnos", ana.token()).body()).contains("\"id\":" + turnoId);

		Respuesta ajeno = s.post("/api/v1/portal/turnos/" + turnoId + "/cancelacion", beto.token(), "");
		assertThat(ajeno.status()).as("un turno de otra persona no existe para el").isEqualTo(404);
		assertThat(jdbc.queryForObject("SELECT estado FROM turno WHERE id = ?", String.class, turnoId))
				.isEqualTo("RESERVADO");

		Respuesta propio = s.post("/api/v1/portal/turnos/" + turnoId + "/cancelacion", ana.token(), "");
		assertThat(propio.status()).as(propio.body()).isEqualTo(204);
		assertThat(jdbc.queryForObject("SELECT estado FROM turno WHERE id = ?", String.class, turnoId))
				.isEqualTo("CANCELADO");
	}

	@Test
	@DisplayName("el reintento con la misma clave devuelve el mismo turno aunque el horario ya no este libre")
	void reintento_idempotente() {
		Usuario ana = s.pacienteConAcceso(admin, "ana", "30111229");
		String clave = UUID.randomUUID().toString();
		String cuerpo = "{\"ofertaId\":" + ofertaId + ",\"inicio\":\"" + proximoLunes + "\"}";
		Respuesta primera = s.postIdempotente("/api/v1/portal/turnos", ana.token(), cuerpo, clave);
		assertThat(primera.status()).as(primera.body()).isEqualTo(201);
		Respuesta segunda = s.postIdempotente("/api/v1/portal/turnos", ana.token(), cuerpo, clave);
		assertThat(segunda.status()).as(segunda.body()).isEqualTo(201);
		assertThat(segunda.json().get("id").asLong()).isEqualTo(primera.json().get("id").asLong());
	}

	@Test
	@DisplayName("cancelar despues del plazo del centro es 409 y el turno sigue vivo")
	void cancelacion_fuera_de_plazo() {
		Usuario ana = s.pacienteConAcceso(admin, "ana", "30111225");
		long turnoId = reservar(ana, proximoLunes).json().get("id").asLong();
		// El lunes puede quedar a mas de 168 h (un domingo, el de la semana siguiente): se acerca la fila a
		// 48 h, como la dejaria el tiempo, para que el plazo de 168 h la deje afuera cualquier dia.
		jdbc.update("""
				UPDATE turno SET inicio = CURRENT_TIMESTAMP + INTERVAL '48 hours',
				                 fin = CURRENT_TIMESTAMP + INTERVAL '49 hours'
				 WHERE id = ?
				""", turnoId);
		jdbc.update("UPDATE portal_politica SET cancelacion_hasta_horas = 168 WHERE organization_id = ?",
				admin.organizationId());

		Respuesta tarde = s.post("/api/v1/portal/turnos/" + turnoId + "/cancelacion", ana.token(), "");
		assertThat(tarde.status()).as(tarde.body()).isEqualTo(409);
		assertThat(tarde.tipo()).endsWith("portal-cancelacion-fuera-de-plazo");
		assertThat(jdbc.queryForObject("SELECT estado FROM turno WHERE id = ?", String.class, turnoId))
				.isEqualTo("RESERVADO");
	}

	@Test
	@DisplayName("tratamiento sin contenido clinico y clases responden para un paciente sin datos")
	void tratamiento_y_clases() {
		Usuario ana = s.pacienteConAcceso(admin, "ana", "30111226");
		Respuesta tratamientos = s.get("/api/v1/portal/tratamientos", ana.token());
		assertThat(tratamientos.status()).as(tratamientos.body()).isEqualTo(200);
		assertThat(tratamientos.body()).doesNotContainIgnoringCase("diagnostico").doesNotContainIgnoringCase("objetivo");
		Respuesta clases = s.get("/api/v1/portal/clases", ana.token());
		assertThat(clases.status()).as(clases.body()).isEqualTo(200);
		assertThat(clases.json().get("pases").isArray()).isTrue();
		Respuesta inicio = s.get("/api/v1/portal/inicio", ana.token());
		assertThat(inicio.json().get("nombre").asString()).isEqualTo("Sintetica");
	}
}
