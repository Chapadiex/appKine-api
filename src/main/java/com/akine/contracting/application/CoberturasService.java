package com.akine.contracting.application;

import com.akine.contracting.application.CoberturaViews.FinanciadorView;
import com.akine.contracting.application.CoberturaViews.PlanView;
import com.akine.contracting.application.CoberturaViews.PracticaView;
import com.akine.contracting.application.CoberturaViews.ReglaCommand;
import com.akine.contracting.application.CoberturaViews.ReglaView;
import com.akine.contracting.application.CoberturaViews.SimulacionView;
import com.akine.contracting.domain.Financiador;
import com.akine.contracting.domain.PlanCobertura;
import com.akine.contracting.domain.PracticaArancel;
import com.akine.contracting.domain.ReglaCobertura;
import com.akine.contracting.domain.Vigencia;
import com.akine.contracting.domain.exception.FinanciadorNotAccessibleException;
import com.akine.contracting.domain.exception.PracticaNoAccesibleException;
import com.akine.contracting.domain.exception.ReglaCoberturaNotAccessibleException;
import com.akine.contracting.domain.exception.ReglaCoberturaSolapadaException;
import com.akine.contracting.domain.exception.SedeNoAccesibleException;
import com.akine.contracting.domain.port.CoberturaRepositoryPorts.PracticaArancelRepositoryPort;
import com.akine.contracting.domain.port.CoberturaRepositoryPorts.ReglaCoberturaRepositoryPort;
import com.akine.contracting.domain.port.ContractingRepositoryPorts.FinanciadorRepositoryPort;
import com.akine.contracting.domain.port.ContractingRepositoryPorts.PlanCoberturaRepositoryPort;
import com.akine.contracting.spi.CoberturaDePractica;
import com.akine.contracting.spi.CoberturaPorReglasDirectory;
import com.akine.contracting.spi.CoberturaResuelta;
import com.akine.contracting.spi.CoberturaResuelta.Origen;
import com.akine.contracting.spi.ReglaDeCobertura;
import com.akine.contracting.spi.ResolutorDeCobertura;
import com.akine.contracting.spi.TipoDeCobertura;
import com.akine.offering.spi.ServicioDirectory;
import com.akine.offering.spi.ServicioDirectory.ServicioSnapshot;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.ZonaDeOrganizacion;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.transaccion.FilaLockPrevia;
import com.akine.resource.spi.CatalogoDirectory;
import com.akine.resource.spi.CatalogoSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * La pantalla Coberturas (V65): aranceles por practica, reglas de cobertura y el resultado de
 * aplicarlas. Coseguro = arancel − lo que paga la obra social.
 *
 * <h2>No calcula: pregunta</h2>
 *
 * <p>Todo importe sale de {@link CoberturaPorReglasDirectory} o de {@link ResolutorDeCobertura}, que
 * son los mismos que usa el registro de la prestacion. Esta clase valida, guarda y pone nombres.
 *
 * <h2>Dos reglas de la misma combinacion no se superponen</h2>
 *
 * <p>Ningun indice expresa una interseccion de periodos. Las escrituras de las reglas de un
 * financiador se serializan con la fila del financiador tomada {@code FOR UPDATE}, en
 * {@code READ_COMMITTED} y ANTES de leer las reglas: es la misma receta que los convenios.
 *
 * <h2>Alcance</h2>
 *
 * <p>Aranceles y reglas son de la organizacion, no de una sede. Leer exige {@code convenio:read};
 * escribir, {@code convenio:manage} en la sede del contexto.
 */
@Service
public class CoberturasService {

	private static final Logger log = LoggerFactory.getLogger(CoberturasService.class);

	static final String REGLA_CREATED = "REGLA_COBERTURA_CREATED";
	static final String REGLA_UPDATED = "REGLA_COBERTURA_UPDATED";
	static final String ENTITY_REGLA = "ReglaCobertura";
	static final String ARANCEL_DEFINIDO = "PRACTICA_ARANCEL_DEFINIDO";
	static final String ENTITY_PRACTICA_ARANCEL = "PracticaArancel";

	private static final String TODOS_LOS_NOMBRES = "%";
	private static final int SOLO_ACTIVOS = 1;

	private final FinanciadorRepositoryPort financiadores;
	private final PlanCoberturaRepositoryPort planes;
	private final ReglaCoberturaRepositoryPort reglas;
	private final PracticaArancelRepositoryPort aranceles;
	private final CoberturaPorReglasDirectory coberturas;
	private final ServicioDirectory servicios;
	private final CatalogoDirectory catalogo;
	private final ConsultorioDirectory consultorios;
	private final ZonaDeOrganizacion zona;
	private final PermissionGuard permissionGuard;
	private final AuditTrail auditTrail;
	private final TransactionTemplate transaccionReadCommitted;

	@SuppressWarnings("java:S107")
	public CoberturasService(
			FinanciadorRepositoryPort financiadores,
			PlanCoberturaRepositoryPort planes,
			ReglaCoberturaRepositoryPort reglas,
			PracticaArancelRepositoryPort aranceles,
			CoberturaPorReglasDirectory coberturas,
			ServicioDirectory servicios,
			CatalogoDirectory catalogo,
			ConsultorioDirectory consultorios,
			ZonaDeOrganizacion zona,
			PermissionGuard permissionGuard,
			AuditTrail auditTrail,
			PlatformTransactionManager transactionManager) {

		this.financiadores = financiadores;
		this.planes = planes;
		this.reglas = reglas;
		this.aranceles = aranceles;
		this.coberturas = coberturas;
		this.servicios = servicios;
		this.catalogo = catalogo;
		this.consultorios = consultorios;
		this.zona = zona;
		this.permissionGuard = permissionGuard;
		this.auditTrail = auditTrail;
		this.transaccionReadCommitted = FilaLockPrevia.transaccionDeNegocio(
				transactionManager, Isolation.READ_COMMITTED);
	}

	// =================================================================================
	// Lecturas
	// =================================================================================

	/** Las obras sociales activas con sus planes y cuantas reglas tienen. Tres consultas, no una por fila. */
	@Transactional(readOnly = true)
	public List<FinanciadorView> financiadores(OperatingActor actor) {
		long organizationId = AutorizacionDeCatalogo.exigirLectura(
				permissionGuard, actor, "Listar coberturas");
		LocalDate hoy = zona.hoy(organizationId);

		Map<Long, List<ReglaCobertura>> reglasPorFinanciador = reglas.findAllByOrganizacion(organizationId)
				.stream().collect(Collectors.groupingBy(ReglaCobertura::getFinanciadorId));
		Map<Long, List<PlanCobertura>> planesPorFinanciador =
				planes.findAllByOrganizationIdAndActiveOrderByNombreAsc(organizationId, true)
						.stream().collect(Collectors.groupingBy(PlanCobertura::getFinanciadorId));

		return financiadores.buscar(organizationId, TODOS_LOS_NOMBRES, SOLO_ACTIVOS, null).stream()
				.map(financiador -> {
					List<ReglaCobertura> suyas =
							reglasPorFinanciador.getOrDefault(financiador.getId(), List.of());
					List<PlanView> susPlanes = planesPorFinanciador
							.getOrDefault(financiador.getId(), List.of()).stream()
							.map(plan -> new PlanView(plan.getId(), plan.getNombre(), suyas.stream()
									.anyMatch(regla -> plan.getId().equals(regla.getPlanId())
											&& regla.vigencia().cubre(hoy))))
							.toList();
					return new FinanciadorView(financiador.getId(), financiador.getNombre(),
							financiador.getTipo().name(), susPlanes, suyas.size());
				})
				.toList();
	}

	/**
	 * Una fila por practica con arancel: cuanto paga la obra social y el coseguro, para ese plan y
	 * esa sede. Sin financiador es la atencion particular.
	 *
	 * @param fecha dia de la atencion; {@code null} = hoy
	 */
	@Transactional(readOnly = true)
	public List<PracticaView> practicas(
			OperatingActor actor, Long financiadorId, Long planId, Long consultorioId, LocalDate fecha) {

		long organizationId = AutorizacionDeCatalogo.exigirLectura(
				permissionGuard, actor, "Consultar coberturas");
		if (financiadorId != null) {
			cargarFinanciador(organizationId, financiadorId);
			if (planId != null) {
				exigirPlanDelFinanciador(organizationId, financiadorId, planId);
			}
		}
		if (consultorioId != null) {
			exigirSede(organizationId, consultorioId);
		}
		LocalDate dia = fecha == null ? zona.hoy(organizationId) : fecha;
		Nombres nombres = new Nombres(organizationId, financiadorId);

		return coberturas.resolverTodas(organizationId, financiadorId, planId, consultorioId, dia).stream()
				// Una practica dada de baja deja de ofrecerse aunque conserve su arancel (V73).
				.filter(practica -> nombres.vigente(practica.practicaId()))
				.map(practica -> practicaView(practica, nombres, dia))
				.sorted(Comparator.comparing(PracticaView::nombre, String.CASE_INSENSITIVE_ORDER))
				.toList();
	}

	/**
	 * Las reglas de una obra social: primero las vigentes, de la mas general a la mas especifica;
	 * al final las no vigentes.
	 */
	@Transactional(readOnly = true)
	public List<ReglaView> reglas(OperatingActor actor, long financiadorId) {
		long organizationId = AutorizacionDeCatalogo.exigirLectura(
				permissionGuard, actor, "Listar reglas de cobertura");
		cargarFinanciador(organizationId, financiadorId);
		LocalDate hoy = zona.hoy(organizationId);
		Nombres nombres = new Nombres(organizationId, financiadorId);

		return reglas.findAllByFinanciador(organizationId, financiadorId).stream()
				.sorted(Comparator
						.comparing((ReglaCobertura regla) -> !regla.vigencia().cubre(hoy))
						.thenComparingInt(regla -> regla.comoRegla().puntaje())
						.thenComparing(ReglaCobertura::getVigenciaDesde, Comparator.reverseOrder())
						.thenComparing(ReglaCobertura::getId))
				.map(regla -> reglaView(regla, nombres, hoy))
				.toList();
	}

	/**
	 * "Así queda": la frase y un ejemplo con la practica de la regla o, si vale para todas, con la
	 * primera del servicio que tenga arancel. No guarda nada. Valida lo mismo que el alta, menos el
	 * solapamiento, que solo tiene sentido al guardar.
	 */
	@Transactional(readOnly = true)
	public SimulacionView simular(OperatingActor actor, long financiadorId, ReglaCommand command) {
		long organizationId = AutorizacionDeCatalogo.exigirLectura(
				permissionGuard, actor, "Simular una regla de cobertura");
		Financiador financiador = cargarFinanciador(organizationId, financiadorId);
		Alcance alcance = validar(organizationId, financiadorId, command);
		BigDecimal valor = ReglaCobertura.valorValido(command.tipo(), command.valor());
		Vigencia vigencia = new Vigencia(command.vigenciaDesde(), command.vigenciaHasta());

		Optional<PracticaArancel> ejemplo = command.practicaId() != null
				? aranceles.findByPractica(organizationId, command.practicaId())
				: aranceles.findAllByOrganizacion(organizationId).stream()
						.filter(arancel -> command.servicioId() == null
								|| command.servicioId().equals(arancel.getServicioId()))
						.findFirst();

		String frase = frase(financiador.getNombre(), alcance, command.tipo(), valor);
		if (ejemplo.isEmpty()) {
			return new SimulacionView(frase, null, null, null, null, null, false);
		}
		PracticaArancel arancel = ejemplo.get();
		CoberturaResuelta resultado = ResolutorDeCobertura.conRegla(
				new ReglaDeCobertura(0L, command.planId(), command.servicioId(), command.practicaId(),
						command.consultorioId(), command.tipo(), valor, vigencia.desde(), vigencia.hasta()),
				arancel.getImporte());
		return new SimulacionView(
				frase, arancel.getPracticaId(),
				nombreDePractica(organizationId, arancel.getPracticaId()),
				resultado.arancel(), resultado.pagaFinanciador(), resultado.coseguro(),
				ResolutorDeCobertura.superaElArancel(command.tipo(), valor, arancel.getImporte()));
	}

	// =================================================================================
	// Reglas
	// =================================================================================

	public ReglaView crearRegla(OperatingActor actor, long financiadorId, ReglaCommand command) {
		long organizationId = exigirGestion(actor, "Crear una regla de cobertura");
		return transaccionReadCommitted.execute(estado -> {
			cargarFinanciador(organizationId, financiadorId);
			validar(organizationId, financiadorId, command);
			ReglaCobertura regla = new ReglaCobertura(
					organizationId, financiadorId, command.planId(), command.servicioId(),
					command.practicaId(), command.consultorioId(), command.tipo(), command.valor(),
					command.vigenciaDesde(), command.vigenciaHasta());
			regla.definirTope(command.limiteSesionesMensual());

			// EL ORDEN ES LA GARANTIA: primero el lock, despues la lectura de las reglas.
			bloquear(organizationId, financiadorId);
			exigirSinSolapamiento(organizationId, financiadorId, regla, null);

			ReglaCobertura creada = reglas.saveAndFlush(regla);
			auditar(REGLA_CREATED, ENTITY_REGLA, creada.getId(), organizationId,
					creada.getConsultorioId(), actor, descripcion(creada));
			log.info("Regla de cobertura creada: reglaId={} financiadorId={}", creada.getId(), financiadorId);
			return reglaView(creada, new Nombres(organizationId, financiadorId), zona.hoy(organizationId));
		});
	}

	/**
	 * Reemplaza la regla. Lo ya atendido no cambia: la prestacion guardo su copia. Para cambiar una
	 * cobertura hacia adelante lo natural es cerrar esta con "vigente hasta" y cargar otra.
	 */
	public ReglaView editarRegla(
			OperatingActor actor, long financiadorId, long reglaId, ReglaCommand command,
			long expectedVersion) {

		long organizationId = exigirGestion(actor, "Editar una regla de cobertura");
		return transaccionReadCommitted.execute(estado -> {
			cargarFinanciador(organizationId, financiadorId);
			validar(organizationId, financiadorId, command);

			bloquear(organizationId, financiadorId);
			ReglaCobertura regla = reglas.findByIdAndScope(reglaId, organizationId, financiadorId)
					.orElseThrow(() -> new ReglaCoberturaNotAccessibleException(reglaId));
			if (regla.getVersion() != expectedVersion) {
				throw new OptimisticLockingFailureException(
						"La regla de cobertura fue modificada por otra operacion");
			}
			String antes = descripcion(regla).toString();
			regla.definir(command.planId(), command.servicioId(), command.practicaId(),
					command.consultorioId(), command.tipo(), command.valor(), command.vigenciaDesde(),
					command.vigenciaHasta());
			regla.definirTope(command.limiteSesionesMensual());
			exigirSinSolapamiento(organizationId, financiadorId, regla, reglaId);

			ReglaCobertura guardada = reglas.saveAndFlush(regla);
			Map<String, String> detalles = descripcion(guardada);
			detalles.put("antes", antes);
			auditar(REGLA_UPDATED, ENTITY_REGLA, reglaId, organizationId,
					guardada.getConsultorioId(), actor, detalles);
			return reglaView(guardada, new Nombres(organizationId, financiadorId), zona.hoy(organizationId));
		});
	}

	// =================================================================================
	// Arancel de la practica
	// =================================================================================

	/**
	 * Define el arancel de una practica y el servicio al que pertenece. Si la practica todavia no
	 * tenia arancel, la suma a la pantalla.
	 *
	 * @param servicioId      {@code null} = no cambia (obligatorio la primera vez)
	 * @param expectedVersion version leida; {@code null} solo si la practica no tenia arancel
	 */
	@Transactional
	public PracticaView definirArancel(
			OperatingActor actor, long practicaId, Long servicioId, BigDecimal importe,
			Long expectedVersion) {

		long organizationId = exigirGestion(actor, "Definir el arancel de una práctica");
		catalogo.findPractica(organizationId, practicaId, Instant.now())
				.orElseThrow(() -> new PracticaNoAccesibleException(practicaId));
		if (servicioId != null) {
			exigirServicio(organizationId, servicioId);
		}

		Optional<PracticaArancel> existente = aranceles.findByPractica(organizationId, practicaId);
		PracticaArancel arancel;
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("practicaId", String.valueOf(practicaId));
		if (existente.isPresent()) {
			arancel = existente.get();
			if (expectedVersion == null || arancel.getVersion() != expectedVersion) {
				throw new OptimisticLockingFailureException(
						"El arancel fue modificado por otra operacion");
			}
			Long servicio = servicioId == null ? arancel.getServicioId() : servicioId;
			if (arancel.getServicioId() != null && !arancel.getServicioId().equals(servicio)) {
				exigirSinReglasDeLaPractica(organizationId, practicaId);
			}
			detalles.put("importe", arancel.getImporte() + " -> " + importe);
			arancel.definir(servicio, importe);
		}
		else {
			arancel = new PracticaArancel(organizationId, practicaId, servicioId, importe);
			detalles.put("importe", String.valueOf(importe));
		}
		PracticaArancel guardado = aranceles.saveAndFlush(arancel);
		auditar(ARANCEL_DEFINIDO, ENTITY_PRACTICA_ARANCEL, guardado.getId(), organizationId, null,
				actor, detalles);

		CoberturaDePractica particular = new CoberturaDePractica(
				practicaId, guardado.getServicioId(), guardado.getMoneda(), guardado.getVersion(),
				ResolutorDeCobertura.particular(guardado.getImporte()));
		return practicaView(particular, new Nombres(organizationId, null), zona.hoy(organizationId));
	}

	// =================================================================================
	// Invariantes
	// =================================================================================

	/** Lo que la regla nombra tiene que existir y ser coherente entre si. Devuelve los nombres. */
	private Alcance validar(long organizationId, long financiadorId, ReglaCommand command) {
		if (command.tipo() == null) {
			throw new IllegalArgumentException("La regla necesita un tipo de cobertura");
		}
		String plan = command.planId() == null ? null
				: exigirPlanDelFinanciador(organizationId, financiadorId, command.planId()).getNombre();
		String servicio = command.servicioId() == null ? null
				: exigirServicio(organizationId, command.servicioId()).nombre();
		String practica = null;
		if (command.practicaId() != null) {
			PracticaArancel arancel = aranceles.findByPractica(organizationId, command.practicaId())
					.orElseThrow(() -> new IllegalArgumentException(
							"La práctica todavía no tiene arancel: cargalo antes de darle reglas"));
			if (command.servicioId() != null && !command.servicioId().equals(arancel.getServicioId())) {
				throw new IllegalArgumentException("La práctica no pertenece al servicio elegido");
			}
			practica = nombreDePractica(organizationId, arancel.getPracticaId());
		}
		String sede = command.consultorioId() == null ? null
				: exigirSede(organizationId, command.consultorioId()).name();
		return new Alcance(plan, servicio, practica, sede);
	}

	/** Se llama SIEMPRE con el lock del financiador tomado. */
	private void exigirSinSolapamiento(
			long organizationId, long financiadorId, ReglaCobertura regla, Long excluirId) {

		reglas.findAllByFinanciador(organizationId, financiadorId).stream()
				.filter(existente -> !existente.getId().equals(excluirId))
				.filter(existente -> existente.comoRegla().mismaCombinacionQue(regla.getPlanId(),
						regla.getServicioId(), regla.getPracticaId(), regla.getConsultorioId()))
				.filter(existente -> existente.vigencia().seSolapaCon(regla.vigencia()))
				.findFirst()
				.ifPresent(choque -> {
					throw new ReglaCoberturaSolapadaException(
							choque.getId(), choque.vigencia().toString());
				});
	}

	/** Mover una practica de servicio dejaria sus reglas puntuales apuntando a un servicio que ya no es el suyo. */
	private void exigirSinReglasDeLaPractica(long organizationId, long practicaId) {
		boolean tieneReglas = reglas.findAllByOrganizacion(organizationId).stream()
				.anyMatch(regla -> Long.valueOf(practicaId).equals(regla.getPracticaId()));
		if (tieneReglas) {
			throw new IllegalArgumentException(
					"La práctica tiene reglas de cobertura propias: no se la puede cambiar de servicio");
		}
	}

	private void bloquear(long organizationId, long financiadorId) {
		reglas.lockDelFinanciador(organizationId, financiadorId)
				.orElseThrow(() -> new FinanciadorNotAccessibleException(financiadorId));
	}

	private long exigirGestion(OperatingActor actor, String operacion) {
		AutorizacionDeCatalogo.exigirGestionDelCatalogo(permissionGuard, actor, operacion);
		return actor.contextOrganizationId();
	}

	private Financiador cargarFinanciador(long organizationId, long financiadorId) {
		return financiadores.findByIdAndOrganizationId(financiadorId, organizationId)
				.orElseThrow(() -> new FinanciadorNotAccessibleException(financiadorId));
	}

	private PlanCobertura exigirPlanDelFinanciador(long organizationId, long financiadorId, long planId) {
		return planes.findByIdAndOrganizationIdAndFinanciadorId(planId, organizationId, financiadorId)
				.orElseThrow(() -> new IllegalArgumentException(
						"El plan no pertenece a esa obra social"));
	}

	private ServicioSnapshot exigirServicio(long organizationId, long servicioId) {
		return servicios.find(organizationId, servicioId)
				.orElseThrow(() -> new IllegalArgumentException("El servicio no existe"));
	}

	private ConsultorioSnapshot exigirSede(long organizationId, long consultorioId) {
		return consultorios.find(organizationId, consultorioId)
				.orElseThrow(() -> new SedeNoAccesibleException(consultorioId));
	}

	// =================================================================================
	// Nombres y textos
	// =================================================================================

	private record Alcance(String plan, String servicio, String practica, String sede) {
	}

	/** Los nombres que hacen legible una regla, leidos una vez por pedido. */
	private final class Nombres {

		private final long organizationId;
		private final Long financiadorId;
		private final Map<Long, String> planes;
		private final Map<Long, CatalogoSnapshot> practicas;
		private final Set<Long> vigentes;
		private final Map<Long, String> serviciosVistos = new HashMap<>();
		private final Map<Long, String> sedesVistas = new HashMap<>();

		Nombres(long organizationId, Long financiadorId) {
			this.organizationId = organizationId;
			this.financiadorId = financiadorId;
			this.planes = financiadorId == null ? Map.of()
					: CoberturasService.this.planes
							.findAllByOrganizationIdAndFinanciadorIdOrderByNombreAsc(organizationId, financiadorId)
							.stream().collect(Collectors.toMap(PlanCobertura::getId, PlanCobertura::getNombre));
			this.practicas = new HashMap<>(catalogo.practicasVigentes(organizationId, Instant.now())
					.stream().collect(Collectors.toMap(CatalogoSnapshot::id, Function.identity(),
							(a, b) -> a)));
			this.vigentes = Set.copyOf(practicas.keySet());
		}

		boolean vigente(long practicaId) {
			return vigentes.contains(practicaId);
		}

		String plan(Long planId) {
			return planId == null ? null : planes.getOrDefault(planId, "Plan " + planId);
		}

		/** Una practica dada de baja no esta entre las vigentes y aun asi hay que nombrarla. */
		Optional<CatalogoSnapshot> practica(Long practicaId) {
			if (practicaId == null) {
				return Optional.empty();
			}
			return Optional.ofNullable(practicas.computeIfAbsent(practicaId, id ->
					catalogo.findPractica(organizationId, id, Instant.now()).orElse(null)));
		}

		String servicio(Long servicioId) {
			if (servicioId == null) {
				return null;
			}
			return serviciosVistos.computeIfAbsent(servicioId, id -> servicios.find(organizationId, id)
					.map(ServicioSnapshot::nombre).orElse("Servicio " + id));
		}

		String sede(Long consultorioId) {
			return consultorioId == null ? null
					: sedesVistas.computeIfAbsent(consultorioId, id -> consultorios
							.find(organizationId, id).map(ConsultorioSnapshot::name).orElse("Sede " + id));
		}
	}

	private String nombreDePractica(long organizationId, long practicaId) {
		return catalogo.findPractica(organizationId, practicaId, Instant.now())
				.map(CatalogoSnapshot::name).orElse("Práctica " + practicaId);
	}

	private PracticaView practicaView(CoberturaDePractica practica, Nombres nombres, LocalDate dia) {
		CoberturaResuelta cobertura = practica.cobertura();
		Optional<CatalogoSnapshot> catalogada = nombres.practica(practica.practicaId());
		ReglaView regla = cobertura.regla() == null ? null
				: reglaView(cobertura.regla(), nombres, dia);
		return new PracticaView(
				practica.practicaId(),
				catalogada.map(CatalogoSnapshot::codigo).orElse(""),
				catalogada.map(CatalogoSnapshot::name).orElse("Práctica " + practica.practicaId()),
				catalogada.map(c -> !c.esGlobal()).orElse(false),
				practica.servicioId(),
				nombres.servicio(practica.servicioId()),
				cobertura.arancel(),
				practica.moneda(),
				practica.arancelVersion(),
				cobertura.porcentajeFinanciador(),
				cobertura.pagaFinanciador(),
				cobertura.coseguro(),
				cobertura.origen().name(),
				etiqueta(cobertura.origen(), regla),
				regla);
	}

	private ReglaView reglaView(ReglaCobertura regla, Nombres nombres, LocalDate hoy) {
		return reglaView(regla.comoRegla(), regla.getFinanciadorId(), regla.getVersion(), nombres, hoy,
				regla.getLimiteSesionesMensual());
	}

	/** La regla que aplico una resolucion: no trae su version ni hace falta para mostrarla. */
	private ReglaView reglaView(ReglaDeCobertura regla, Nombres nombres, LocalDate hoy) {
		return reglaView(regla, nombres.financiadorId == null ? 0L : nombres.financiadorId, 0L, nombres, hoy,
				null);
	}

	private ReglaView reglaView(
			ReglaDeCobertura regla, long financiadorId, long version, Nombres nombres, LocalDate hoy,
			Integer limiteSesionesMensual) {

		return new ReglaView(
				regla.id(), financiadorId,
				regla.planId(), nombres.plan(regla.planId()),
				regla.servicioId(), nombres.servicio(regla.servicioId()),
				regla.practicaId(),
				nombres.practica(regla.practicaId()).map(CatalogoSnapshot::name).orElse(null),
				regla.consultorioId(), nombres.sede(regla.consultorioId()),
				regla.tipo(), regla.valor(), regla.vigenciaDesde(), regla.vigenciaHasta(),
				regla.vigenteEl(hoy), version, limiteSesionesMensual);
	}

	/** "Regla general", "Excepción plan 210", "Excepción de la práctica", "No se atiende en Norte"… */
	static String etiqueta(Origen origen, ReglaView regla) {
		return switch (origen) {
			case PARTICULAR -> "Particular";
			case SIN_REGLA -> "Sin regla cargada";
			case REGLA_GENERAL -> "Regla general";
			case EXCLUSION -> "No se atiende"
					+ (regla.consultorioNombre() == null ? "" : " en " + regla.consultorioNombre());
			case EXCEPCION -> regla.planNombre() == null && regla.consultorioNombre() == null
					? "Excepción de la práctica"
					: "Excepción"
							+ (regla.planNombre() == null ? "" : " plan " + regla.planNombre())
							+ (regla.consultorioNombre() == null ? "" : " sede " + regla.consultorioNombre());
		};
	}

	/** "OSDE plan 210 paga $ 15.000 fijos en Hidrokinesia." */
	static String frase(String financiador, Alcance alcance, TipoDeCobertura tipo, BigDecimal valor) {
		String quien = financiador
				+ (alcance.plan() == null ? " (todos los planes)" : " plan " + alcance.plan());
		String donde = (alcance.practica() == null
				? (alcance.servicio() == null
						? "en todas las prácticas"
						: "en todas las prácticas de " + alcance.servicio())
				: "en " + alcance.practica())
				+ (alcance.sede() == null ? "" : ", solo en sede " + alcance.sede());
		return switch (tipo) {
			case NO_CUBRE -> quien + " no se atiende " + donde + ".";
			case TOTAL -> quien + " cubre el arancel completo " + donde + ".";
			case PORCENTAJE -> quien + " paga el " + numero(valor) + "% del arancel " + donde + ".";
			case MONTO -> quien + " paga $ " + numero(valor) + " fijos " + donde + ".";
		};
	}

	private static String numero(BigDecimal valor) {
		DecimalFormatSymbols simbolos = new DecimalFormatSymbols(Locale.of("es", "AR"));
		simbolos.setGroupingSeparator('.');
		simbolos.setDecimalSeparator(',');
		boolean conDecimales = valor.stripTrailingZeros().scale() > 0;
		return new DecimalFormat(conDecimales ? "#,##0.00" : "#,##0", simbolos).format(valor);
	}

	private static Map<String, String> descripcion(ReglaCobertura regla) {
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("financiadorId", String.valueOf(regla.getFinanciadorId()));
		detalles.put("planId", String.valueOf(regla.getPlanId()));
		detalles.put("servicioId", String.valueOf(regla.getServicioId()));
		detalles.put("practicaId", String.valueOf(regla.getPracticaId()));
		detalles.put("consultorioId", String.valueOf(regla.getConsultorioId()));
		detalles.put("tipo", regla.getTipo().name());
		detalles.put("valor", String.valueOf(regla.getValor()));
		detalles.put("vigencia", regla.vigencia().toString());
		detalles.put("limiteSesionesMensual", String.valueOf(regla.getLimiteSesionesMensual()));
		return detalles;
	}

	@SuppressWarnings("java:S107")
	private void auditar(
			String evento, String entidad, Long entidadId, long organizationId, Long consultorioId,
			OperatingActor actor, Map<String, String> detalles) {

		auditTrail.record(new AuditEntry(
				organizationId, consultorioId, actor.accountId(), evento, entidad, entidadId,
				null, null, detalles, null, AuditEvents.correlationId(), Instant.now()));
	}
}
