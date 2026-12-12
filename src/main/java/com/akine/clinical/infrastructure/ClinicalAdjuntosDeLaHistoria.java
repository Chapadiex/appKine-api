package com.akine.clinical.infrastructure;

import com.akine.clinical.domain.AdjuntoClinico;
import com.akine.clinical.domain.OrigenDato;
import com.akine.clinical.domain.port.ClinicalRepositoryPorts.AdjuntoClinicoRepositoryPort;
import com.akine.clinical.spi.AdjuntoDeLaHistoriaSnapshot;
import com.akine.clinical.spi.AdjuntosDeLaHistoria;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/** {@link AdjuntosDeLaHistoria} sobre la misma consulta del timeline: los vigentes por alta. */
@Component
class ClinicalAdjuntosDeLaHistoria implements AdjuntosDeLaHistoria {

	private final AdjuntoClinicoRepositoryPort adjuntos;

	ClinicalAdjuntosDeLaHistoria(AdjuntoClinicoRepositoryPort adjuntos) {
		this.adjuntos = adjuntos;
	}

	@Override
	@Transactional(readOnly = true)
	public List<AdjuntoDeLaHistoriaSnapshot> subidosEntre(
			long organizationId, long historiaClinicaId, Instant desde, Instant hasta) {
		return adjuntos.buscarParaTimeline(organizationId, historiaClinicaId, hasta, TOPE).stream()
				.filter(a -> a.getSubidoEn().isAfter(desde))
				.sorted(Comparator.comparing(AdjuntoClinico::getSubidoEn))
				.map(a -> new AdjuntoDeLaHistoriaSnapshot(a.getId(),
						a.getTitulo() == null || a.getTitulo().isBlank() ? a.getNombreArchivo() : a.getTitulo(),
						a.getSubidoEn(), a.getOrigen() == OrigenDato.DECLARADO))
				.toList();
	}
}
