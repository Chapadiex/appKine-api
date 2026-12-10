package com.akine.clinical.infrastructure;

import com.akine.clinical.domain.ActividadDelCaso;
import com.akine.clinical.domain.MetaDelCaso;
import com.akine.clinical.spi.ActividadDelCasoSnapshot;
import com.akine.clinical.spi.ActividadesDelCasoDirectory;
import com.akine.clinical.spi.MetaDelCasoSnapshot;
import com.akine.clinical.spi.MetasDelCasoDirectory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Las metas y las actividades del caso para otros modulos (V95, V96). Sin permisos: ver spi. */
@Component
class ClinicalSeguimientoDelCasoDirectory implements MetasDelCasoDirectory, ActividadesDelCasoDirectory {

	private final MetaDelCasoRepository metas;
	private final ActividadDelCasoRepository actividades;

	ClinicalSeguimientoDelCasoDirectory(
			MetaDelCasoRepository metas, ActividadDelCasoRepository actividades) {
		this.metas = metas;
		this.actividades = actividades;
	}

	@Override
	@Transactional(readOnly = true)
	public List<MetaDelCasoSnapshot> vivasDelCaso(long organizationId, long casoId) {
		return metas.vivasDelCaso(organizationId, casoId).stream()
				.map(ClinicalSeguimientoDelCasoDirectory::snapshot)
				.toList();
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<ActividadDelCasoSnapshot> find(long organizationId, long actividadId) {
		return actividades.buscarPorId(organizationId, actividadId)
				.map(ClinicalSeguimientoDelCasoDirectory::snapshot);
	}

	@Override
	@Transactional(readOnly = true)
	public List<ActividadDelCasoSnapshot> delCaso(long organizationId, long casoId) {
		return actividades.todasDelCaso(organizationId, casoId).stream()
				.map(ClinicalSeguimientoDelCasoDirectory::snapshot)
				.toList();
	}

	private static MetaDelCasoSnapshot snapshot(MetaDelCaso meta) {
		return new MetaDelCasoSnapshot(meta.getId(), meta.getCasoId(), meta.getDefinicionId(),
				meta.getLateralidad(), meta.getValor(), meta.getFechaObjetivo(), meta.getCreatedAt());
	}

	private static ActividadDelCasoSnapshot snapshot(ActividadDelCaso actividad) {
		return new ActividadDelCasoSnapshot(actividad.getId(), actividad.getCasoId(),
				actividad.getNombre(), actividad.getOrden(), actividad.estaViva(),
				actividad.getCreatedAt());
	}
}
