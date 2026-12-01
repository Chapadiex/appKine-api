package com.akine.contracting.domain.port;

import com.akine.contracting.domain.PracticaArancel;
import com.akine.contracting.domain.ReglaCobertura;

import java.util.List;
import java.util.Optional;

/** Puertos de persistencia de aranceles por practica y reglas de cobertura (V65). */
public final class CoberturaRepositoryPorts {

	private CoberturaRepositoryPorts() {
	}

	public interface ReglaCoberturaRepositoryPort {

		ReglaCobertura saveAndFlush(ReglaCobertura regla);

		Optional<ReglaCobertura> findByIdAndScope(Long id, Long organizationId, Long financiadorId);

		List<ReglaCobertura> findAllByFinanciador(Long organizationId, Long financiadorId);

		List<ReglaCobertura> findAllByOrganizacion(Long organizationId);

		/**
		 * Toma la fila del financiador {@code FOR UPDATE}: serializa las escrituras de sus reglas.
		 * La fila existe siempre, asi que no hace falta una fila-lock aparte.
		 */
		Optional<Long> lockDelFinanciador(long organizationId, long financiadorId);
	}

	public interface PracticaArancelRepositoryPort {

		PracticaArancel saveAndFlush(PracticaArancel arancel);

		Optional<PracticaArancel> findByPractica(Long organizationId, Long practicaId);

		List<PracticaArancel> findAllByOrganizacion(Long organizationId);
	}
}
