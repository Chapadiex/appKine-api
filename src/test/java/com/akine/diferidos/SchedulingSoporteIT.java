package com.akine.diferidos;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.exception.PermissionDeniedException;

import com.akine.scheduling.application.AgendaUnificadaService;
import com.akine.scheduling.application.OperatingActor;
import com.akine.scheduling.application.RecepcionService;
import com.akine.scheduling.domain.exception.TurnoNotAccessibleException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * R13 del threat model: las lecturas de {@code scheduling} amparadas por un acceso de soporte dejan
 * {@code SUPPORT_ACCESS_USED} en {@code audit_event}, contra MySQL.
 *
 * <p>Es el mismo escenario que {@code ActividadAislamientoIT} prueba para {@code activity}: el
 * {@code PLATFORM_ADMIN} tiene {@code turno:read} con alcance {@code SOPORTE}, y hasta R13 los
 * servicios de la agenda descartaban la decision del evaluador. Se entra por el servicio, con la
 * organizacion en el actor, porque hoy ninguna ruta de {@code scheduling} la lleva.
 *
 * <p>Lo que importa probar contra la base y no con un mock: que la fila <b>llegue</b>. Las
 * lecturas son {@code readOnly} —flush manual— y una que termina en 404 hace rollback; las dos
 * cosas se llevaban puesta la auditoria escrita en la transaccion del negocio.
 */
class SchedulingSoporteIT extends BaseEscenarioDiferido {

	@Autowired
	private RecepcionService recepcionService;

	@Autowired
	private AgendaUnificadaService agendaUnificadaService;

	@Test
	@DisplayName("01/12/2026 · el PLATFORM_ADMIN no lee la agenda de un centro, ni con soporte, y no deja SUPPORT_ACCESS_USED")
	void la_plataforma_no_lee_la_agenda_ni_con_soporte() {
		Sesion a = altaCompleta("r13-soporte");
		long soporte = altaCompleta("r13-soporte-admin").cuentaId();
		sembrarRolDePlataforma(soporte);
		OperatingActor actor = new OperatingActor(soporte, true, a.organizationId(), null);

		// Para la plataforma el centro no existe: 404, con o sin un acceso de soporte vigente.
		assertThatThrownBy(() -> recepcionService.delDia(actor, a.consultorioId(), LocalDate.now()))
				.isInstanceOf(OrganizationNotFoundException.class);
		concederSoporte(a.organizationId(), soporte);
		assertThatThrownBy(() -> recepcionService.delDia(actor, a.consultorioId(), LocalDate.now()))
				.isInstanceOf(OrganizationNotFoundException.class);
		assertThatThrownBy(() -> agendaUnificadaService.delDia(actor, a.consultorioId(), LocalDate.now()))
				.isInstanceOf(OrganizationNotFoundException.class);
		assertThat(usos(soporte, a.organizationId())).as("sin lectura no hay uso que auditar").isEmpty();

		// El ORG_ADMIN del centro lee por su membership: no es soporte y no deja fila.
		OperatingActor propio = new OperatingActor(a.cuentaId(), false, a.organizationId(), a.consultorioId());
		recepcionService.delDia(propio, a.consultorioId(), LocalDate.now());
		assertThat(usos(a.cuentaId(), a.organizationId())).as("una lectura propia no es soporte").isEmpty();
	}

	private void concederSoporte(long organizationId, long cuentaId) {
		jdbc.update("""
				INSERT INTO support_access (organization_id, account_id, reason,
				                            granted_by_account_id, valid_from, valid_until,
				                            active, version, created_at, updated_at)
				VALUES (?, ?, 'Incidente sintetico de test de integracion', ?,
				        (CURRENT_TIMESTAMP - INTERVAL '1 minutes'),
				        (CURRENT_TIMESTAMP + INTERVAL '1 hours'), true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, cuentaId, cuentaId);
	}

	private List<Map<String, Object>> usos(long cuentaId, long organizationId) {
		return jdbc.queryForList("""
				SELECT consultorio_id, entity_type, details FROM audit_event
				 WHERE event_type = 'SUPPORT_ACCESS_USED' AND actor_account_id = ?
				   AND organization_id = ?
				""", cuentaId, organizationId);
	}
}
