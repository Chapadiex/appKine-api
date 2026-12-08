package com.akine.offering.infrastructure;

import com.akine.offering.spi.PracticaDeOferta;
import com.akine.offering.spi.PracticasDeOfertaDirectory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Desde V83 una oferta individual tiene UNA práctica ({@code oferta.practica_id}) y una grupal
 * ninguna. Este directorio la expone con la forma vieja —lista con la principal— mientras los
 * consumidores migran a {@code OfertaSnapshot.practicaId()} y, para lo cobrado, a la práctica del
 * turno.
 */
@Component
public class OfferingPracticasDeOfertaDirectory implements PracticasDeOfertaDirectory {

	private final OfertaRepository ofertas;

	public OfferingPracticasDeOfertaDirectory(OfertaRepository ofertas) {
		this.ofertas = ofertas;
	}

	@Override
	public List<PracticaDeOferta> practicasHabilitadas(
			long organizationId, long consultorioId, long ofertaId) {
		return practicaPrincipal(organizationId, consultorioId, ofertaId)
				.map(practicaId -> List.of(new PracticaDeOferta(practicaId, true)))
				.orElse(List.of());
	}

	@Override
	public Optional<Long> practicaPrincipal(long organizationId, long consultorioId, long ofertaId) {
		return ofertas.findByIdAndOrganizationIdAndConsultorioId(ofertaId, organizationId, consultorioId)
				.map(oferta -> oferta.getPracticaId());
	}
}
