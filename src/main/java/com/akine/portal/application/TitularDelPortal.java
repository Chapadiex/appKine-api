package com.akine.portal.application;

import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import com.akine.platform.spi.problem.ProblemType;
import com.akine.portal.domain.PortalAcceso;
import com.akine.portal.domain.PortalPolitica;
import com.akine.portal.domain.exception.ReglaDelPortalException;
import com.akine.portal.domain.port.PortalRepositoryPorts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quien es el paciente que pregunta (diseno §5.4). <b>Es la unica fuente del {@code personaId}
 * en toda la API del portal</b>: ningun endpoint lo recibe, todos lo sacan de aca.
 */
@Service
public class TitularDelPortal {

	static final String ROL_PACIENTE = "PACIENTE";

	private final PortalRepositoryPorts.AccesoPort accesos;
	private final ConfiguracionDelPortalService configuracion;
	private final PacienteDirectory pacientes;

	public TitularDelPortal(PortalRepositoryPorts.AccesoPort accesos, ConfiguracionDelPortalService configuracion,
			PacienteDirectory pacientes) {
		this.accesos = accesos;
		this.configuracion = configuracion;
		this.pacientes = pacientes;
	}

	public record Titular(long organizationId, long accountId, long personaId, PacienteSnapshot paciente,
			PortalPolitica politica) {
	}

	/** @throws ReglaDelPortalException 403 {@code portal-sin-acceso} si algo de las cuatro cosas falla */
	@Transactional(readOnly = true)
	public Titular exigir(OperatingActor actor) {
		if (actor.contextOrganizationId() == null || !ROL_PACIENTE.equals(actor.roleCode())) {
			throw sinAcceso();
		}
		long org = actor.contextOrganizationId();
		PortalAcceso acceso = accesos.activoDeLaCuenta(org, actor.accountId()).orElseThrow(TitularDelPortal::sinAcceso);
		PortalPolitica politica = configuracion.politicaDe(org);
		if (!politica.isHabilitado()) {
			throw sinAcceso();
		}
		PacienteSnapshot paciente = pacientes.find(org, acceso.getPersonaId())
				.filter(PacienteSnapshot::esPacienteVigente)
				.orElseThrow(TitularDelPortal::sinAcceso);
		return new Titular(org, actor.accountId(), acceso.getPersonaId(), paciente, politica);
	}

	private static ReglaDelPortalException sinAcceso() {
		return new ReglaDelPortalException(403, ProblemType.PORTAL_SIN_ACCESO, "Sin acceso al portal",
				"Tu acceso al portal no esta activo. Consulta con tu centro.");
	}
}
