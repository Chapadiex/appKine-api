package com.akine.contracting.infrastructure;

import com.akine.contracting.domain.PracticaArancel;
import com.akine.contracting.domain.ReglaCobertura;
import com.akine.contracting.spi.CoberturaDePractica;
import com.akine.contracting.spi.CoberturaPorReglasDirectory;
import com.akine.contracting.spi.CoberturaResuelta;
import com.akine.contracting.spi.ReglaDeCobertura;
import com.akine.contracting.spi.ResolutorDeCobertura;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Adaptador de {@link CoberturaPorReglasDirectory}: trae el arancel y las reglas, y delega la
 * eleccion en {@link ResolutorDeCobertura}. No decide nada por su cuenta.
 *
 * <p>Lee sin lock: no escribe, y que no existan dos reglas de la misma combinacion superpuestas lo
 * garantiza la escritura.
 */
@Component
public class ContractingCoberturaPorReglas implements CoberturaPorReglasDirectory {

	private final PracticaArancelRepository aranceles;
	private final ReglaCoberturaRepository reglas;

	public ContractingCoberturaPorReglas(
			PracticaArancelRepository aranceles, ReglaCoberturaRepository reglas) {

		this.aranceles = aranceles;
		this.reglas = reglas;
	}

	@Override
	@Transactional(readOnly = true)
	public List<CoberturaDePractica> resolverTodas(
			long organizationId, Long financiadorId, Long planId, Long consultorioId, LocalDate fecha) {

		List<ReglaDeCobertura> delFinanciador = reglasDe(organizationId, financiadorId);
		return aranceles.findAllByOrganizacion(organizationId).stream()
				.map(arancel -> resolver(arancel, financiadorId, delFinanciador, planId, consultorioId, fecha))
				.toList();
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<CoberturaDePractica> resolver(
			long organizationId, Long financiadorId, Long planId, long practicaId, Long consultorioId,
			LocalDate fecha) {

		return aranceles.findByPractica(organizationId, practicaId)
				.map(arancel -> resolver(arancel, financiadorId,
						reglasDe(organizationId, financiadorId), planId, consultorioId, fecha));
	}

	private List<ReglaDeCobertura> reglasDe(long organizationId, Long financiadorId) {
		if (financiadorId == null) {
			return List.of();
		}
		return reglas.findAllByFinanciador(organizationId, financiadorId).stream()
				.map(ReglaCobertura::comoRegla)
				.toList();
	}

	private static CoberturaDePractica resolver(
			PracticaArancel arancel, Long financiadorId, List<ReglaDeCobertura> reglas, Long planId,
			Long consultorioId, LocalDate fecha) {

		CoberturaResuelta cobertura = financiadorId == null
				? ResolutorDeCobertura.particular(arancel.getImporte())
				: ResolutorDeCobertura.resolver(reglas, planId, arancel.getServicioId(),
						arancel.getPracticaId(), consultorioId, fecha, arancel.getImporte());
		return new CoberturaDePractica(
				arancel.getPracticaId(), arancel.getServicioId(), arancel.getMoneda(),
				arancel.getVersion(), cobertura);
	}
}
