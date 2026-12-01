package com.akine.person.infrastructure;

import com.akine.person.domain.ClaveDeBusqueda;
import com.akine.person.domain.Persona;
import com.akine.person.domain.port.PersonRepositoryPorts.PersonaRepositoryPort;
import com.akine.person.spi.IdentidadDelPaciente;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;

@Component
public class PersonIdentidadDelPaciente implements IdentidadDelPaciente {

	private final PersonaRepositoryPort personas;

	public PersonIdentidadDelPaciente(PersonaRepositoryPort personas) {
		this.personas = personas;
	}

	@Override
	@Transactional(readOnly = true)
	public boolean documentoCoincide(long organizationId, long personaId, String numeroDocumento) {
		String clave = ClaveDeBusqueda.deDocumento(numeroDocumento);
		return clave != null && clave.equals(claveDe(organizationId, personaId).orElse(null));
	}

	@Override
	@Transactional(readOnly = true)
	public boolean tieneDocumento(long organizationId, long personaId) {
		return claveDe(organizationId, personaId).isPresent();
	}

	private Optional<String> claveDe(long organizationId, long personaId) {
		return personas.findByIdAndOrganizationId(personaId, organizationId)
				.map(Persona::getDocumentoClave)
				.filter(Objects::nonNull);
	}
}
