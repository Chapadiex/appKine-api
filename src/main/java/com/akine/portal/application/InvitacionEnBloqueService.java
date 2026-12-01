package com.akine.portal.application;

import com.akine.person.spi.PacientesVigentesDirectory;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.problem.ProblemType;
import com.akine.portal.domain.PortalInvitacionEnBloque;
import com.akine.portal.domain.exception.ReglaDelPortalException;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * "Invitar a los pacientes actuales" (diseno §5.3): un pedido que un job avanza por tandas de
 * {@value #TANDA}, una transaccion por tanda. Idempotente: quien ya tiene acceso se saltea.
 */
@Service
public class InvitacionEnBloqueService {

	static final int TANDA = 50;

	private final PortalRepositoryPorts.InvitacionEnBloquePort pedidos;
	private final ConfiguracionDelPortalService configuracion;
	private final AccesoAlPortalService accesos;
	private final PacientesVigentesDirectory pacientes;
	private final AuditTrail auditTrail;
	private final org.springframework.transaction.support.TransactionTemplate transacciones;
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(InvitacionEnBloqueService.class);

	public InvitacionEnBloqueService(PortalRepositoryPorts.InvitacionEnBloquePort pedidos,
			ConfiguracionDelPortalService configuracion, AccesoAlPortalService accesos,
			PacientesVigentesDirectory pacientes, AuditTrail auditTrail,
			org.springframework.transaction.PlatformTransactionManager transactionManager) {
		this.transacciones = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
		this.transacciones.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
		this.pedidos = pedidos;
		this.configuracion = configuracion;
		this.accesos = accesos;
		this.pacientes = pacientes;
		this.auditTrail = auditTrail;
	}

	public record PedidoView(long id, String estado, int invitados, int salteadosSinEmail,
			int salteadosSinDocumento, int salteadosOtros, Instant iniciadoEn, Instant terminadoEn) {

		static PedidoView de(PortalInvitacionEnBloque p) {
			return new PedidoView(p.getId(), p.getEstado(), p.getInvitados(), p.getSalteadosSinEmail(),
					p.getSalteadosSinDocumento(), p.getSalteadosOtros(), p.getIniciadoEn(), p.getTerminadoEn());
		}
	}

	@Transactional
	public PedidoView iniciar(OperatingActor actor, long organizationId) {
		configuracion.exigirAdministrador(actor, organizationId);
		if (!configuracion.politicaDe(organizationId).isHabilitado()) {
			throw ReglaDelPortalException.conflicto(ProblemType.PORTAL_APAGADO, "Portal apagado",
					"Prende el portal antes de invitar a los pacientes.");
		}
		if (pedidos.ultimoDe(organizationId).filter(PortalInvitacionEnBloque::enCurso).isPresent()) {
			throw enCurso();
		}
		PortalInvitacionEnBloque pedido;
		try {
			pedido = pedidos.saveAndFlush(new PortalInvitacionEnBloque(organizationId, actor.accountId(), Instant.now()));
		} catch (DataIntegrityViolationException otroPedidoGanoLaCarrera) {
			throw enCurso();
		}
		auditTrail.record(new AuditEntry(organizationId, null, actor.accountId(),
				AuditEvents.PORTAL_INVITACION_EN_BLOQUE, AuditEvents.ENTITY_ORGANIZATION, organizationId, null,
				PortalInvitacionEnBloque.EN_CURSO, Map.of("pedidoId", String.valueOf(pedido.getId())), null,
				AuditEvents.correlationId(), Instant.now()));
		return PedidoView.de(pedido);
	}

	@Transactional(readOnly = true)
	public Optional<PedidoView> ultimo(OperatingActor actor, long organizationId) {
		configuracion.exigirAdministrador(actor, organizationId);
		return pedidos.ultimoDe(organizationId).map(PedidoView::de);
	}

	private record Tanda(long pedidoId, long organizationId, long actorAccountId, List<Long> personas) {
	}

	/**
	 * Avanza una tanda del pedido en curso que hace mas que no avanza. {@code false} si no habia ninguno.
	 *
	 * <p><b>Una transaccion por persona</b>, no una por tanda: si una invitacion falla (una carrera con
	 * la invitacion manual, el outbox), en una sola transaccion la tanda entera se revertia y el
	 * proximo tick volvia a fallar en la misma persona, para siempre. Asi la falla cuenta como
	 * salteada y el cursor sigue. Sin el metodo transaccional: cada paso abre la suya.
	 */
	public boolean procesarUnaTanda() {
		Tanda tanda = transacciones.execute(estado -> tomarTanda());
		if (tanda == null) {
			return false;
		}
		int invitados = 0;
		int sinEmail = 0;
		int sinDocumento = 0;
		int otros = 0;
		for (Long personaId : tanda.personas()) {
			AccesoAlPortalService.Resultado resultado;
			try {
				resultado = accesos.invitarSiCorresponde(tanda.organizationId(), personaId, tanda.actorAccountId());
			} catch (RuntimeException falla) {
				log.warn("Invitacion en bloque: no se pudo invitar a personaId={} organizationId={}", personaId,
						tanda.organizationId(), falla);
				resultado = AccesoAlPortalService.Resultado.OTRO;
			}
			switch (resultado) {
				case INVITADO -> invitados++;
				case SIN_EMAIL -> sinEmail++;
				case SIN_DOCUMENTO -> sinDocumento++;
				case OTRO -> otros++;
				case YA_TENIA_ACCESO -> { }
			}
		}
		int i = invitados;
		int e = sinEmail;
		int d = sinDocumento;
		int o = otros;
		transacciones.executeWithoutResult(estado -> cerrarTanda(tanda, i, e, d, o));
		return true;
	}

	private Tanda tomarTanda() {
		Optional<PortalInvitacionEnBloque> tomado = pedidos.tomarUnoEnCurso();
		if (tomado.isEmpty()) {
			return null;
		}
		PortalInvitacionEnBloque pedido = tomado.get();
		long org = pedido.getOrganizationId();
		List<Long> personas = configuracion.politicaDe(org).isHabilitado()
				? pacientes.siguientes(org, pedido.getUltimoPersonaId(), TANDA)
				: List.of();
		return new Tanda(pedido.getId(), org, pedido.getPedidoPorAccountId(), personas);
	}

	private void cerrarTanda(Tanda tanda, int invitados, int sinEmail, int sinDocumento, int otros) {
		PortalInvitacionEnBloque pedido = pedidos.porId(tanda.pedidoId()).orElseThrow();
		pedido.sumar(invitados, sinEmail, sinDocumento, otros);
		if (!tanda.personas().isEmpty()) {
			pedido.avanzar(tanda.personas().getLast());
		}
		if (tanda.personas().size() < TANDA && pedido.enCurso()) {
			pedido.terminar(Instant.now());
		}
		pedidos.saveAndFlush(pedido);
	}

	private static ReglaDelPortalException enCurso() {
		return ReglaDelPortalException.conflicto(ProblemType.PORTAL_INVITACION_EN_BLOQUE_EN_CURSO,
				"Invitacion en curso", "Ya se estan invitando los pacientes de este centro.");
	}
}
