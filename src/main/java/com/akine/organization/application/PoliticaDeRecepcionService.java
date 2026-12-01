package com.akine.organization.application;

import java.time.Instant;
import java.util.Map;

import com.akine.organization.domain.OrganizationRecepcion;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.port.OrganizationRecepcionRepositoryPort;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.CobroPrevioDelCentro;
import com.akine.organization.spi.ModoCobroPrevio;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cobro previo por centro: el ORG_ADMIN decide si la recepcion cobra antes de atender, y con que
 * fuerza. Reemplaza a la politica de prepago por oferta, que ya no se consulta.
 */
@Service
public class PoliticaDeRecepcionService implements CobroPrevioDelCentro {

	private final OrganizationRepositoryPort organizationRepository;
	private final OrganizationRecepcionRepositoryPort recepcionRepository;
	private final AuditTrail auditTrail;

	public PoliticaDeRecepcionService(
			OrganizationRepositoryPort organizationRepository,
			OrganizationRecepcionRepositoryPort recepcionRepository,
			AuditTrail auditTrail) {
		this.organizationRepository = organizationRepository;
		this.recepcionRepository = recepcionRepository;
		this.auditTrail = auditTrail;
	}

	@Override
	@Transactional(readOnly = true)
	public ModoCobroPrevio modo(long organizationId) {
		return recepcionRepository.findByOrganizationId(organizationId)
				.map(OrganizationRecepcion::getCobroPrevio)
				.orElse(ModoCobroPrevio.APAGADO);
	}

	@Transactional(readOnly = true)
	public PoliticaDeRecepcionView ver(long organizationId) {
		exigirVigente(organizationId);
		return recepcionRepository.findByOrganizationId(organizationId)
				.map(PoliticaDeRecepcionService::vista)
				.orElseGet(() -> new PoliticaDeRecepcionView(organizationId, 0L, ModoCobroPrevio.APAGADO));
	}

	/**
	 * Cambia el modo. No toca las recepciones abiertas: el modo se lee en cada transicion.
	 *
	 * @throws OptimisticLockingFailureException la version quedo vieja (409 concurrent-modification)
	 */
	@Transactional
	public PoliticaDeRecepcionView actualizar(
			long organizationId, ModoCobroPrevio cobroPrevio, long versionEsperada, Long actorAccountId) {
		exigirVigente(organizationId);
		recepcionRepository.asegurarFila(organizationId);
		OrganizationRecepcion recepcion = recepcionRepository.findByOrganizationId(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
		if (recepcion.getVersion() != versionEsperada) {
			throw new OptimisticLockingFailureException(
					"La politica de recepcion fue modificada por otra operacion");
		}
		ModoCobroPrevio anterior = recepcion.getCobroPrevio();
		recepcion.cambiarCobroPrevio(cobroPrevio);
		OrganizationRecepcion guardada = recepcionRepository.saveAndFlush(recepcion);

		auditTrail.record(new AuditEntry(
				organizationId, null, actorAccountId, AuditEvents.ORGANIZATION_RECEPCION_UPDATED,
				AuditEvents.ENTITY_ORGANIZATION, organizationId, null, null,
				Map.of("cobroPrevioAnterior", anterior.name(), "cobroPrevio", cobroPrevio.name()), null,
				AuditEvents.correlationId(), Instant.now()));
		return vista(guardada);
	}

	private static PoliticaDeRecepcionView vista(OrganizationRecepcion recepcion) {
		return new PoliticaDeRecepcionView(
				recepcion.getOrganizationId(), recepcion.getVersion(), recepcion.getCobroPrevio());
	}

	private void exigirVigente(long organizationId) {
		if (organizationRepository.findByIdAndActiveTrue(organizationId).isEmpty()) {
			throw new OrganizationNotFoundException(organizationId);
		}
	}
}
