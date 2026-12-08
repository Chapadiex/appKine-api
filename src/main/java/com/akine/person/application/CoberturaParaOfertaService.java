package com.akine.person.application;

import com.akine.contracting.spi.CoberturaDePractica;
import com.akine.contracting.spi.CoberturaPorReglasDirectory;
import com.akine.contracting.spi.ResolucionDeArancel;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.ZonaDeSede;
import com.akine.offering.spi.PracticaDeOferta;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.offering.spi.PrecioDeOferta;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.person.application.CoberturaParaOferta.Aplicable;
import com.akine.person.application.CoberturaParaOferta.Condicion;
import com.akine.person.application.CoberturaParaOferta.Motivo;
import com.akine.person.application.CoberturaParaOferta.NoAplicable;
import com.akine.person.application.CoberturaParaOferta.Practica;
import com.akine.person.domain.CoberturaPaciente;
import com.akine.person.domain.exception.OfertaNoAccesibleEnSedeException;
import com.akine.person.domain.exception.PersonaNotAccessibleException;
import com.akine.person.domain.port.PersonRepositoryPorts.PersonaRepositoryPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Resolver la cobertura aplicable por Oferta de Servicio (B-3, RF-M08-006) y ofrecer la condicion
 * particular cuando no aplica (RF-M08-007).
 *
 * <h2>El algoritmo</h2>
 *
 * <pre>
 *   oferta de la sede del contexto (404 si no)
 *   practica de la oferta: la de la practica de la sede (V83, OfertaSnapshot.practicaId());
 *     una grupal no tiene
 *   por cada cobertura FINANCIADA vigente de la persona (principal primero, B-2):
 *     la oferta no admite obra social   -&gt; no aplica, OFERTA_NO_ADMITE_OBRA_SOCIAL
 *     la oferta no tiene practica       -&gt; no aplica, OFERTA_SIN_PRACTICAS
 *     arancel de la practica bajo la cobertura
 *     resolvio                          -&gt; aplica
 *     no resolvio                       -&gt; no aplica, con su motivo
 *   condicion sugerida: COBERTURA si alguna aplica, si no PARTICULAR con el precio del dia
 * </pre>
 *
 * <p><b>"No aplicar cobertura solo porque el paciente la posee"</b> (validacion de RF-M08-006) es
 * exactamente que una cobertura vigente pueda salir en {@code noAplicables}. Y RN-M08-005 —la
 * cobertura no implica que toda oferta sea facturable— es el primer corte, el de la oferta.
 *
 * <p><b>La misma practica que se cobra al cerrar</b>: el turno copia la de la oferta al reservar
 * (AKINE-turno-por-practica). El detalle por practica sigue viajando con un solo elemento.
 *
 * <p>Solo lectura, sin auditoria: es una consulta preliminar, igual que la elegibilidad
 * administrativa. Se autoriza con {@code paciente:read} —como {@code GET .../coberturas}— y
 * exige sede en el contexto, porque el convenio es de la sede (RN-M16-001). El numero de afiliado no sale.
 */
@Service
public class CoberturaParaOfertaService {

	private final PersonaRepositoryPort personas;
	private final CoberturasAplicablesService coberturas;
	private final OfertaDirectory ofertas;
	private final PermissionGuard permissionGuard;
	private final ConsultorioDirectory consultorios;
	private final CoberturaPorReglasDirectory reglas;
	private final Clock clock;

	@Autowired
	public CoberturaParaOfertaService(
			PersonaRepositoryPort personas,
			CoberturasAplicablesService coberturas,
			OfertaDirectory ofertas,
			PermissionGuard permissionGuard,
			ConsultorioDirectory consultorios,
			CoberturaPorReglasDirectory reglas) {

		this(personas, coberturas, ofertas, permissionGuard, consultorios, reglas,
				Clock.systemUTC());
	}

	/** Con reloj propio: "hoy" es el de la sede, y un test necesita fijar la hora. */
	CoberturaParaOfertaService(
			PersonaRepositoryPort personas,
			CoberturasAplicablesService coberturas,
			OfertaDirectory ofertas,
			PermissionGuard permissionGuard,
			ConsultorioDirectory consultorios,
			CoberturaPorReglasDirectory reglas,
			Clock clock) {

		this.reglas = reglas;
		this.consultorios = consultorios;
		this.clock = clock;
		this.personas = personas;
		this.coberturas = coberturas;
		this.ofertas = ofertas;
		this.permissionGuard = permissionGuard;
	}

	@Transactional(readOnly = true)
	public CoberturaParaOferta resolver(
			OperatingActor actor, long personaId, long ofertaId, LocalDate fecha) {

		long organizationId = AutorizacionDePadron.exigirLecturaDelPadron(permissionGuard,
				actor, "Resolver la cobertura aplicable por oferta");
		if (actor.consultorioId() == null) {
			// Sin sede no hay convenio que resolver. Contestar "particular" seria afirmar algo falso.
			throw new AccessDeniedException(
					"La cobertura aplicable por oferta requiere un consultorio activo en el contexto: "
							+ "la oferta y el convenio son de la sede");
		}
		long consultorioId = actor.consultorioId();
		personas.findByIdAndOrganizationId(personaId, organizationId)
				.orElseThrow(() -> new PersonaNotAccessibleException(personaId));
		OfertaSnapshot oferta = ofertas.find(organizationId, consultorioId, ofertaId)
				.orElseThrow(() -> new OfertaNoAccesibleEnSedeException(ofertaId));

		LocalDate dia = fecha == null
				? ZonaDeSede.hoy(consultorios, organizationId, consultorioId, clock)
				: fecha;
		Optional<PrecioDeOferta> precio =
				ofertas.precioVigenteEl(organizationId, consultorioId, ofertaId, dia);
		boolean admiteObraSocial = precio.map(PrecioDeOferta::admiteObraSocial).orElse(false);
		// V83: la practica de la sede es UNA; una grupal no tiene.
		List<PracticaDeOferta> practicas = oferta.practicaId() == null
				? List.of()
				: List.of(new PracticaDeOferta(oferta.practicaId(), true));

		// V83: lo particular de una practica de la sede es su arancel, lo mismo que cobra el cierre
		// (CotizadorDeAtencion.arancelParticular). La grupal sigue con el precio de la oferta.
		Optional<CoberturaDePractica> precioParticular = oferta.practicaId() == null
				? Optional.empty()
				: reglas.resolver(organizationId, null, null, oferta.practicaId(), consultorioId, dia)
						.filter(c -> c.cobertura().arancel().signum() > 0);

		List<Aplicable> aplicables = new ArrayList<>();
		List<NoAplicable> noAplicables = new ArrayList<>();
		for (CoberturaPaciente cobertura : coberturas.vigentes(organizationId, personaId, dia)) {
			if (!admiteObraSocial) {
				noAplicables.add(noAplicable(cobertura, Motivo.OFERTA_NO_ADMITE_OBRA_SOCIAL, List.of()));
				continue;
			}
			if (practicas.isEmpty()) {
				noAplicables.add(noAplicable(cobertura, Motivo.OFERTA_SIN_PRACTICAS, List.of()));
				continue;
			}
			BigDecimal precioA = precioParticular.map(CoberturaDePractica::cobertura)
					.map(c -> c.arancel()).orElse(null);
			List<Practica> detalle = practicas.stream()
					.map(p -> practica(p, coberturas.resolver(
							cobertura, organizationId, consultorioId, p.practicaId(), ofertaId, dia),
							precioA))
					.toList();
			Optional<Practica> primera = detalle.stream().filter(p -> p.arancel() != null).findFirst();
			if (primera.isPresent()) {
				aplicables.add(new Aplicable(
						cobertura.getId(), cobertura.isPrincipal(),
						CoberturasAplicablesService.referencia(cobertura),
						primera.get().practicaId(), primera.get().arancel(),
						cobertura.credencialVencidaEl(dia), cobertura.getCredencialVigenciaHasta(),
						detalle));
			} else {
				noAplicables.add(noAplicable(cobertura, detalle.getFirst().motivo(), detalle));
			}
		}

		return new CoberturaParaOferta(
				personaId,
				ofertaId,
				dia,
				admiteObraSocial,
				aplicables.isEmpty() ? Condicion.PARTICULAR : Condicion.COBERTURA,
				oferta.practicaId() == null
						? precio.filter(PrecioDeOferta::estaTarifada).map(PrecioDeOferta::precioBase).orElse(null)
						: precioParticular.map(c -> c.cobertura().arancel()).orElse(null),
				oferta.practicaId() == null
						? precio.filter(PrecioDeOferta::estaTarifada).map(PrecioDeOferta::moneda).orElse(null)
						: precioParticular.map(CoberturaDePractica::moneda).orElse(null),
				List.copyOf(aplicables),
				List.copyOf(noAplicables));
	}

	/** El coseguro de cada arancel se calcula contra el precio del dia (A − B, V39). */
	private static Practica practica(
			PracticaDeOferta p, ResolucionDeArancel resolucion, BigDecimal precioA) {
		return resolucion.estaResuelta()
				? new Practica(p.practicaId(), p.principal(),
						resolucion.arancel().conPrecio(precioA), null)
				: new Practica(p.practicaId(), p.principal(), null,
						Motivo.valueOf(resolucion.motivo().name()));
	}

	private static NoAplicable noAplicable(
			CoberturaPaciente cobertura, Motivo motivo, List<Practica> detalle) {
		return new NoAplicable(
				cobertura.getId(), cobertura.isPrincipal(),
				CoberturasAplicablesService.referencia(cobertura), motivo, detalle);
	}
}
