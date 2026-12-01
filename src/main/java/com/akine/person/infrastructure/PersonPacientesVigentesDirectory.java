package com.akine.person.infrastructure;

import com.akine.person.spi.PacientesVigentesDirectory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class PersonPacientesVigentesDirectory implements PacientesVigentesDirectory {

	private final PerfilPacienteRepository perfiles;

	public PersonPacientesVigentesDirectory(PerfilPacienteRepository perfiles) {
		this.perfiles = perfiles;
	}

	@Override
	@Transactional(readOnly = true)
	public List<Long> siguientes(long organizationId, long despuesDePersonaId, int limite) {
		return perfiles.personasVigentesDesde(organizationId, despuesDePersonaId, limite);
	}
}
