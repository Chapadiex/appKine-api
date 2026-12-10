package com.akine.clinical.domain.port;

import com.akine.clinical.domain.ActividadDelCaso;
import com.akine.clinical.domain.MetaDelCaso;

import java.util.List;
import java.util.Optional;

/** Puertos de las metas y las actividades del caso (V95, V96). */
public final class SeguimientoDelCasoPorts {

	private SeguimientoDelCasoPorts() {
	}

	public interface MetaDelCasoRepositoryPort {

		MetaDelCaso save(MetaDelCaso meta);

		MetaDelCaso saveAndFlush(MetaDelCaso meta);

		Optional<MetaDelCaso> buscar(long organizationId, long casoId, long metaId);

		List<MetaDelCaso> vivasDelCaso(long organizationId, long casoId);
	}

	public interface ActividadDelCasoRepositoryPort {

		ActividadDelCaso save(ActividadDelCaso actividad);

		ActividadDelCaso saveAndFlush(ActividadDelCaso actividad);

		Optional<ActividadDelCaso> buscarPorId(long organizationId, long actividadId);

		List<ActividadDelCaso> vivasDelCaso(long organizationId, long casoId);

		List<ActividadDelCaso> todasDelCaso(long organizationId, long casoId);
	}
}
