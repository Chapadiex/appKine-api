package com.akine.person.infrastructure;

import com.akine.organization.spi.ConteoDeUsoDelPlan;
import com.akine.organization.spi.LimitCode;
import com.akine.person.domain.port.PersonRepositoryPorts.PerfilPacienteRepositoryPort;
import org.springframework.stereotype.Component;

/**
 * El uso de {@link LimitCode#MAX_PACIENTES} (28/11/2026): personas con un perfil de paciente
 * vigente en la organizacion. No es el padron: una persona sin perfil no ocupa cupo.
 *
 * <p>{@code organization} lo usa para mostrar el consumo del plan y los excesos al bajar de plan;
 * el alta del perfil lo cuenta dentro del gate, en {@code PerfilPacienteService}.
 */
@Component
public class PersonConteoDePacientesActivos implements ConteoDeUsoDelPlan {

	private final PerfilPacienteRepositoryPort perfiles;

	public PersonConteoDePacientesActivos(PerfilPacienteRepositoryPort perfiles) {
		this.perfiles = perfiles;
	}

	@Override
	public LimitCode limite() {
		return LimitCode.MAX_PACIENTES;
	}

	@Override
	public long contar(long organizationId) {
		return perfiles.contarVigentes(organizationId);
	}
}
