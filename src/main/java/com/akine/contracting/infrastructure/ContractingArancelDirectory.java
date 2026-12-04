package com.akine.contracting.infrastructure;

import com.akine.contracting.domain.Convenio;
import com.akine.contracting.domain.PracticaArancel;
import com.akine.contracting.domain.PlanCobertura;
import com.akine.contracting.domain.ReglaCobertura;
import com.akine.contracting.domain.ResolutorDeArancel;
import com.akine.contracting.spi.ArancelCongelado;
import com.akine.contracting.spi.ArancelDirectory;
import com.akine.contracting.spi.ArancelVigente;
import com.akine.contracting.spi.CoberturaResuelta;
import com.akine.contracting.spi.ConvenioDeLaSede;
import com.akine.contracting.spi.MotivoSinArancel;
import com.akine.contracting.spi.ReglaDeCobertura;
import com.akine.contracting.spi.ResolucionDeArancel;
import com.akine.contracting.spi.ResolutorDeCobertura;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Adaptador de {@link ArancelDirectory} sobre las tablas de M16.
 *
 * <h2>Por que la resolucion no se escribe aca</h2>
 *
 * <p>Vive en {@code ResolutorDeArancel}, en el dominio, y este adaptador solo trae los conjuntos y
 * la llama. La misma resolucion la necesita {@code ArancelService} para el endpoint de
 * administracion: si cada uno la escribiera, el importe que la pantalla muestra y el que
 * {@code billing} devenga podrian divergir sin que ninguna prueba lo note.
 *
 * <h2>{@code resolver} y {@code congelar} hacen cosas OPUESTAS</h2>
 *
 * <p>La primera es una lectura viva —para decidir y mostrar—; la segunda es la copia que el
 * consumidor guarda. Ver {@link com.akine.contracting.spi.ArancelCongelado}: confundirlas es lo que
 * RN-M16-003 prohibe.
 *
 * <p><b>Las dos leen SIN lock</b>, y eso es correcto: no escriben nada, y el lock existe para
 * serializar escrituras. Una lectura concurrente con una escritura puede devolver el estado de
 * antes o el de despues, y las dos respuestas son legitimas — lo que no puede pasar es que existan
 * dos convenios solapados para que la lectura elija mal, y eso lo garantiza la escritura.
 */
@Component
public class ContractingArancelDirectory implements ArancelDirectory {

	private final ConvenioRepository convenios;
	private final ConvenioArancelRepository aranceles;
	private final PracticaArancelRepository arancelesDePractica;
	private final ReglaCoberturaRepository reglas;
	private final PlanCoberturaRepository planes;

	public ContractingArancelDirectory(
			ConvenioRepository convenios,
			ConvenioArancelRepository aranceles,
			PracticaArancelRepository arancelesDePractica,
			ReglaCoberturaRepository reglas,
			PlanCoberturaRepository planes) {

		this.convenios = convenios;
		this.aranceles = aranceles;
		this.arancelesDePractica = arancelesDePractica;
		this.reglas = reglas;
		this.planes = planes;
	}

	@Override
	@Transactional(readOnly = true)
	@SuppressWarnings("java:S107")
	public ResolucionDeArancel resolver(
			long organizationId,
			long consultorioId,
			long financiadorId,
			long planId,
			long practicaId,
			Long ofertaId,
			LocalDate fecha) {

		List<Convenio> candidatos =
				convenios.findActivosPorAlcance(organizationId, consultorioId, financiadorId, planId);

		// V66: una practica con arancel propio (V65) se resuelve por reglas de cobertura. El convenio
		// del plan, si hay uno vigente, sigue aportando requisitos y tope de sesiones (D3).
		Optional<PracticaArancel> arancelDePractica =
				arancelesDePractica.findByPractica(organizationId, practicaId);
		if (arancelDePractica.isPresent()) {
			return porReglas(organizationId, consultorioId, financiadorId, planId,
					arancelDePractica.get(), ResolutorDeArancel.convenioAplicable(candidatos, fecha),
					fecha);
		}

		// Los aranceles se leen solo si hay convenio: en el caso mas frecuente —paciente
		// particular, sin convenio con ese plan— esa segunda consulta no se usaria para nada.
		return ResolutorDeArancel.convenioAplicable(candidatos, fecha)
				.map(convenio -> ResolutorDeArancel.resolver(
						List.of(convenio),
						aranceles.findActivosPorPractica(organizationId, convenio.getId(), practicaId),
						practicaId,
						ofertaId,
						fecha))
				.orElseGet(() -> ResolutorDeArancel.resolver(List.of(), List.of(), practicaId, fecha));
	}

	/**
	 * La regla que se aplica, como arancel vigente: A es el arancel de la practica, B lo que paga la
	 * obra social y el coseguro ya viene calculado. Sin cobertura (sin regla o con exclusion) no hay
	 * arancel: se cobra como particular, igual que sin convenio.
	 */
	@SuppressWarnings("java:S107")
	private ResolucionDeArancel porReglas(
			long organizationId, long consultorioId, long financiadorId, long planId,
			PracticaArancel arancel, Optional<Convenio> convenio, LocalDate fecha) {

		List<ReglaDeCobertura> delFinanciador =
				reglas.findAllByFinanciador(organizationId, financiadorId).stream()
						.map(ReglaCobertura::comoRegla)
						.toList();
		CoberturaResuelta cobertura = ResolutorDeCobertura.resolver(delFinanciador, planId,
				arancel.getServicioId(), arancel.getPracticaId(), consultorioId, fecha,
				arancel.getImporte());
		if (!cobertura.conCobertura()) {
			// Sin regla o con "No se atiende": la obra social no paga esta practica ese dia.
			return ResolucionDeArancel.sinArancel(MotivoSinArancel.SIN_ARANCEL_VIGENTE);
		}
		ReglaDeCobertura regla = cobertura.regla();
		Convenio delPlan = convenio.orElse(null);
		// Autorizacion y credencial (04/12/2026): las pide el convenio o el plan. Una obra social
		// cargada solo con reglas no tiene convenio, y sin esto no exigia nada: la sesion 11 de una
		// autorizacion por 10 pasaba sin aviso. La recepcion la marca OBSERVADA, igual que con el
		// convenio (ElegibilidadAdministrativaService).
		PlanCobertura plan = planes.findById(planId)
				.filter(p -> p.getOrganizationId() == organizationId)
				.orElse(null);
		boolean pideAutorizacion = (delPlan != null && delPlan.isRequiereAutorizacion())
				|| (plan != null && plan.isRequiereAutorizacion());
		boolean pideCredencial = (delPlan != null && delPlan.isRequiereCredencial())
				|| (plan != null && plan.isRequiereCredencial());
		return ResolucionDeArancel.resuelta(new ArancelVigente(
				delPlan == null ? null : delPlan.getId(),
				delPlan == null ? null : delPlan.getCodigo(),
				delPlan == null ? null : delPlan.getNombre(),
				delPlan == null ? null : delPlan.getModalidad().name(),
				financiadorId,
				planId,
				arancel.getPracticaId(),
				null,
				cobertura.arancel(),
				cobertura.pagaFinanciador(),
				cobertura.coseguro(),
				arancel.getMoneda(),
				delPlan != null && delPlan.isRequiereOrden(),
				pideAutorizacion,
				pideCredencial,
				delPlan == null ? null : delPlan.getLimiteSesionesMensual(),
				delPlan == null ? null : delPlan.getVigenciaDesde(),
				delPlan == null ? null : delPlan.getVigenciaHasta(),
				regla.vigenciaDesde(),
				regla.vigenciaHasta(),
				fecha,
				null,
				regla.id()));
	}

	@Override
	@Transactional(readOnly = true)
	public Integer topeDeSesionesMensual(long organizationId, long convenioId) {
		return convenios.findById(convenioId)
				.filter(convenio -> convenio.getOrganizationId() == organizationId)
				.map(Convenio::getLimiteSesionesMensual)
				.orElse(null);
	}

	@Override
	@Transactional(readOnly = true)
	@SuppressWarnings("java:S107")
	public Optional<ArancelCongelado> congelar(
			long organizationId,
			long consultorioId,
			long financiadorId,
			long planId,
			long practicaId,
			Long ofertaId,
			LocalDate fecha) {

		return resolver(
				organizationId, consultorioId, financiadorId, planId, practicaId, ofertaId, fecha)
				.valor()
				.map(vigente -> ResolutorDeArancel.congelar(vigente, Instant.now()));
	}

	@Override
	@Transactional(readOnly = true)
	public List<ConvenioDeLaSede> conveniosActivos(long organizationId, long consultorioId) {
		return convenios.findActivosDeLaSede(organizationId, consultorioId).stream()
				.map(c -> new ConvenioDeLaSede(c.getId(), c.getCodigo(), c.getNombre(),
						c.getFinanciadorId(), c.getPlanId(), c.esDelPlan(),
						c.getLimiteSesionesMensual()))
				.toList();
	}
}
