package com.akine.notification;

import com.akine.TestcontainersConfiguration;
import com.akine.notification.application.ConsultaDeNotificacionesService;
import com.akine.notification.application.ConsultaDeNotificacionesService.NotificacionResumen;
import com.akine.notification.application.OperatingActor;
import com.akine.notification.domain.OutboxStatus;
import com.akine.organization.application.PermissionEvaluatorService;
import com.akine.organization.spi.PermissionDecision;
import com.akine.person.support.CoberturaFixtures;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La busqueda {@code q} de notificaciones fallidas contra PostgreSQL real: el tipo se encuentra por
 * su texto en espanol (con otras mayusculas y tildes), el destinatario solo por igualdad exacta, y
 * un texto que no coincide con nada no devuelve filas (ni rompe la consulta con la lista vacia).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class BusquedaNotificationIT {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private ConsultaDeNotificacionesService consulta;

	@MockitoSpyBean private PermissionEvaluatorService permisos;

	@BeforeEach
	void conceder() {
		org.mockito.Mockito.doReturn(PermissionDecision.concedida("ORGANIZACION", false))
				.when(permisos).requirePermission(org.mockito.ArgumentMatchers.any());
	}

	private long fila(long org, String tipo, String destinatario) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO notification_outbox (organization_id, tipo, destinatario, payload_sanitizado, estado,
				       intentos, max_intentos, proxima_ejecucion_en, clave_idempotente, created_at, updated_at)
				VALUES (?, ?, ?, CAST('{}' AS jsonb), 'FALLIDA', 1, 5, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP,
				        CURRENT_TIMESTAMP)""", org, tipo, destinatario, "busq-" + UUID.randomUUID());
	}

	private List<Long> listar(long org, String q) {
		OperatingActor actor = new OperatingActor(1L, false, org);
		return consulta.listar(actor, org, Set.of(OutboxStatus.FALLIDA), q, Optional.empty(), 0, 50)
				.getContent().stream().map(NotificacionResumen::id).toList();
	}

	@Test
	@DisplayName("notificaciones: q encuentra por el tipo en espanol con otras mayusculas y tildes, y no trae otros tipos")
	void por_tipo_en_espanol() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long vencida = fila(org, "SUSCRIPCION_VENCIDA", "a@ejemplo.test");
		long porVencer = fila(org, "SUSCRIPCION_POR_VENCER", "b@ejemplo.test");
		long turno = fila(org, "TURNO_RESERVADO", "c@ejemplo.test");

		assertThat(listar(org, "SUSCRIPCION VENCIDA")).containsExactly(vencida);
		assertThat(listar(org, "suscripción por vencer")).containsExactly(porVencer);
		assertThat(listar(org, "SUSCRIPCIÓN")).containsExactlyInAnyOrder(vencida, porVencer);
		assertThat(listar(org, "turno RESERVADO")).containsExactly(turno);
		assertThat(listar(org, "TURNO_RESERVADO")).containsExactly(turno);
		assertThat(listar(org, "pago a revisar")).isEmpty();
	}

	@Test
	@DisplayName("notificaciones: sin coincidencia de tipo no falla; el destinatario solo coincide si es exacto; sin texto trae todas")
	void destinatario_exacto_y_sin_texto() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long a = fila(org, "TURNO_RESERVADO", "persona@ejemplo.test");
		long b = fila(org, "CUPO_LIBERADO", "otra@ejemplo.test");

		assertThat(listar(org, "PERSONA@EJEMPLO.TEST")).containsExactly(a);
		assertThat(listar(org, "persona@")).isEmpty();
		assertThat(listar(org, "zzzz")).isEmpty();
		assertThat(listar(org, null)).containsExactlyInAnyOrder(a, b);
	}

	@Test
	@DisplayName("notificaciones: q encuentra por estado, ultimo error, intentos e id, con otras mayusculas y tildes")
	void por_estado_error_intentos_e_id() {
		long org = new CoberturaFixtures(jdbc).organizacion();
		long agotada = fila(org, "TURNO_RESERVADO", "a@ejemplo.test");
		jdbc.update("UPDATE notification_outbox SET estado = 'AGOTADA', intentos = 5, error_sanitizado = ? WHERE id = ?",
				"Falló la conexión SMTP", agotada);
		long fallida = fila(org, "CUPO_LIBERADO", "b@ejemplo.test");

		var todas = Set.of(OutboxStatus.values());
		java.util.function.Function<String, List<Long>> buscar = q -> consulta
				.listar(new OperatingActor(1L, false, org), org, todas, q, Optional.empty(), 0, 50)
				.getContent().stream().map(NotificacionResumen::id).toList();

		assertThat(buscar.apply("AGOTADA (SIN MAS INTENTOS)")).containsExactly(agotada);
		assertThat(buscar.apply("agotada")).containsExactly(agotada);
		assertThat(buscar.apply("fallida")).containsExactly(fallida);
		assertThat(buscar.apply("FALLO LA CONEXION smtp")).containsExactly(agotada);
		assertThat(buscar.apply("5 de 5")).containsExactly(agotada);
		assertThat(buscar.apply("1 de 5")).containsExactly(fallida);
		assertThat(buscar.apply(String.valueOf(agotada))).contains(agotada);
		assertThat(buscar.apply("zzzz")).isEmpty();
	}
}
