package com.akine.diferidos;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.application.AuditQueryService;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.organization.application.ConsultorioService;
import com.akine.organization.application.MembershipService;
import com.akine.organization.application.MembershipView;
import com.akine.organization.application.OperatingActor;
import com.akine.organization.domain.exception.ConsultorioNotAccessibleException;
import com.akine.organization.domain.exception.MembershipNotAccessibleException;
import com.akine.organization.domain.exception.PermissionDeniedException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * El acceso de soporte sobre las LECTURAS de colaboradores, contra MySQL real.
 *
 * <h2>Por que este test no puede ser unitario</h2>
 *
 * <p>El bug que cierra es puramente transaccional: {@code MembershipService.list},
 * {@code find} y {@code grants} corren con {@code @Transactional(readOnly = true)}, y en una
 * transaccion de solo lectura Hibernate deja el flush en MANUAL. La entrada
 * {@code SUPPORT_ACCESS_USED} se escribia ahi adentro y <b>nunca llegaba a la base</b>: sin
 * error, sin log, sin fila. Un test con mocks ve el {@code auditTrail.record(...)} y pasa en
 * verde con la auditoria perdida — que es exactamente como esto sobrevivio hasta ahora, y el
 * mismo modo de falla que se llevo puesta una revocacion de familia de refresh en 01.02.
 *
 * <p>Por eso las dos aserciones que importan son {@code SELECT ... FROM audit_event}, y no
 * "el metodo no lanzo".
 *
 * <p>Reusa el harness de {@link BaseEscenarioDiferido}: cuenta, organizacion y sede se crean
 * por el camino real. Lo unico que se siembra es el rol de plataforma y el acceso de soporte,
 * que en produccion entran por endpoints que exigen ser ya administrador de plataforma.
 */
class SoporteEnLecturasIT extends BaseEscenarioDiferido {

	@Autowired
	private MembershipService membershipService;

	@Autowired
	private AuthorizationGuard authorizationGuard;

	@Autowired
	private ConsultorioService consultorioService;

	@Autowired
	private AuditQueryService auditQueryService;

	// 01/12/2026, decision del usuario: la cuenta de plataforma no entra a ningun centro, ni con un
	// acceso de soporte vigente. Para ella el centro no existe (404) y, como no hay lectura, no hay
	// SUPPORT_ACCESS_USED que escribir. Estos casos recorren las mismas puertas que antes probaban
	// el rastro del soporte y ahora prueban que siguen cerradas.

	@Test
	@DisplayName("Con soporte vigente, la plataforma no lista los colaboradores y no deja rastro")
	void con_soporte_la_plataforma_no_lista_colaboradores() {
		Sesion tenant = altaCompleta("soporte-lectura");
		long soporte = administradorDePlataformaConSoporte(tenant.organizationId());

		assertThatThrownBy(() -> membershipService
				.list(actorDeSoporte(soporte), tenant.organizationId(), PageRequest.of(0, 20)))
				.isInstanceOf(OrganizationNotFoundException.class);
		assertThat(usosDeSoporte(soporte, tenant.organizationId())).isEmpty();
	}

	@Test
	@DisplayName("Sin soporte y con soporte, la plataforma no pasa las puertas del perfil y la suscripcion")
	void la_plataforma_no_pasa_las_puertas_del_centro() {
		Sesion tenant = altaCompleta("guard-sin-soporte");
		long admin = administradorDePlataformaSinSoporte();
		assertThatThrownBy(() ->
				authorizationGuard.requireMember(admin, tenant.organizationId(), null, true))
				.isInstanceOf(OrganizationNotFoundException.class);
		assertThatThrownBy(() ->
				authorizationGuard.requireOrgAdmin(admin, tenant.organizationId(), null, true))
				.isInstanceOf(OrganizationNotFoundException.class);

		long soporte = administradorDePlataformaConSoporte(tenant.organizationId());
		assertThatThrownBy(() ->
				authorizationGuard.requireMember(soporte, tenant.organizationId(), null, true))
				.isInstanceOf(OrganizationNotFoundException.class);
		assertThat(usosDeSoporte(admin, tenant.organizationId())).isEmpty();
		assertThat(usosDeSoporte(soporte, tenant.organizationId())).isEmpty();
	}

	@Test
	@DisplayName("Con soporte vigente, la plataforma no lee sedes ni la auditoria del centro")
	void con_soporte_la_plataforma_no_lee_sedes_ni_auditoria() {
		Sesion tenant = altaCompleta("soporte-sede-404");
		long soporte = administradorDePlataformaConSoporte(tenant.organizationId());

		assertThatThrownBy(() -> consultorioService.find(
				actorDeSoporte(soporte), tenant.organizationId(), tenant.consultorioId()))
				.isInstanceOf(OrganizationNotFoundException.class);
		assertThatThrownBy(() -> auditQueryService.porPeriodo(
				actorDeSoporte(soporte), tenant.organizationId(),
				Instant.now().minus(1, ChronoUnit.DAYS), Instant.now().plusSeconds(60),
				PageRequest.of(0, 20)))
				.isInstanceOf(OrganizationNotFoundException.class);
		assertThat(usosDeSoporte(soporte, tenant.organizationId())).isEmpty();
	}

	// =================================================================================
	// Fixtures
	// =================================================================================

	/** {@code PLATFORM_ADMIN} sin ningun acceso de soporte sobre ningun tenant. */
	private long administradorDePlataformaSinSoporte() {
		long cuenta = altaCompleta("soporte-admin-pelado").cuentaId();
		sembrarRolDePlataforma(cuenta);
		return cuenta;
	}

	/** Un actor de plataforma no tiene sede propia: opera con alcance organizacion. */
	private static OperatingActor actorDeSoporte(long accountId) {
		return new OperatingActor(accountId, true, null);
	}

	/**
	 * Cuenta con {@code PLATFORM_ADMIN} y un acceso de soporte vigente sobre el tenant.
	 *
	 * <p>{@code valid_from} un minuto en el pasado por el mismo motivo que
	 * {@link #sembrarRolDePlataforma(long)}: los relojes del contenedor y de la JVM no estan
	 * sincronizados al microsegundo y la vigencia puede quedar en el futuro.
	 */
	private long administradorDePlataformaConSoporte(long organizationId) {
		long cuenta = altaCompleta("soporte-admin").cuentaId();
		sembrarRolDePlataforma(cuenta);
		jdbc.update("""
				INSERT INTO support_access (organization_id, account_id, reason,
				                            granted_by_account_id, valid_from, valid_until,
				                            active, version, created_at, updated_at)
				VALUES (?, ?, 'Incidente sintetico de test de integracion', ?,
				        (CURRENT_TIMESTAMP - INTERVAL '1 minutes'),
				        (CURRENT_TIMESTAMP + INTERVAL '1 hours'), true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, cuenta, cuenta);
		return cuenta;
	}

	private List<Map<String, Object>> usosDeSoporte(long accountId, long organizationId) {
		return jdbc.queryForList("""
				SELECT entity_type, details FROM audit_event
				WHERE event_type = 'SUPPORT_ACCESS_USED'
				  AND actor_account_id = ? AND organization_id = ?
				""", accountId, organizationId);
	}
}
