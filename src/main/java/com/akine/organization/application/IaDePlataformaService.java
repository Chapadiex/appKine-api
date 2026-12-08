package com.akine.organization.application;

import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.organization.domain.exception.ClaveDeIaNoCargadaException;
import com.akine.organization.domain.exception.ClaveNoVerificadaException;
import com.akine.organization.domain.exception.IaNoIncluidaException;
import com.akine.organization.domain.exception.IaSinWorkspaceException;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.domain.port.IaWorkspaceRepositoryPort;
import com.akine.organization.domain.port.IaWorkspaceRepositoryPort.Workspace;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.audit.AuditEventFilter;
import com.akine.platform.spi.audit.AuditEventSummary;
import com.akine.platform.spi.audit.AuditQuery;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropic.ClaveDeWorkspace;
import com.akine.platform.spi.modelo.agente.AdminDeAnthropicException;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * La IA integrada de un centro, operada por el administrador de plataforma
 * (docs/diseno/AKINE-ia-con-key-propia.md): el workspace de Anthropic del cliente, su clave y el modelo.
 *
 * <p>Con IA integrada la plataforma presta el servicio con una clave de Anthropic propia de cada cliente, creada
 * en Console dentro de un workspace propio del cliente. La Admin API (opcional) crea el workspace y permite
 * comprobar a que workspace pertenece una clave, pero <b>no crea API keys</b>. Con PROPIA o NINGUNA la
 * plataforma no ve nada de la credencial: ni consumo, ni modelo, ni datos de la clave.
 *
 * <p>Ninguna operacion registra ni devuelve la clave: la auditoria lleva solo {@code ultimos4}.
 */
@Service
public class IaDePlataformaService {

	public enum Estado {
		/** Sin clave de plataforma cargada. */
		FALTA_CLAVE,
		/** Con clave utilizable y sin error en la ultima consulta del asistente. */
		ACTIVA,
		/** La clave no se descifra o la ultima consulta del asistente fallo. */
		NO_FUNCIONA
	}

	/** La clave de plataforma del centro. */
	public record Clave(String ultimos4, Instant cargadaEn, boolean utilizable) {
	}

	public record UltimoError(String detalle, Instant ocurridoEn) {
	}

	/**
	 * Lo que ve la plataforma. Con PROPIA o NINGUNA solo viaja el nivel: el resto es {@code null}.
	 */
	public record Vista(NivelIa nivelIa, Estado estado, Workspace workspace, Clave clave, String modelo,
			Instant ultimaConsultaRespondida, UltimoError ultimoError, boolean adminConfigurada,
			List<String> modelosPermitidos, IaConsumoService.ConsumoDelMes consumo) {

		public Vista(NivelIa nivelIa, Estado estado, Workspace workspace, Clave clave, String modelo,
				Instant ultimaConsultaRespondida, UltimoError ultimoError, boolean adminConfigurada,
				List<String> modelosPermitidos) {
			this(nivelIa, estado, workspace, clave, modelo, ultimaConsultaRespondida, ultimoError, adminConfigurada,
					modelosPermitidos, null);
		}

		static Vista soloNivel(NivelIa nivelIa, boolean adminConfigurada) {
			return new Vista(nivelIa, null, null, null, null, null, null, adminConfigurada, List.of(), null);
		}

		Vista con(IaConsumoService.ConsumoDelMes consumo) {
			return new Vista(nivelIa, estado, workspace, clave, modelo, ultimaConsultaRespondida, ultimoError,
					adminConfigurada, modelosPermitidos, consumo);
		}
	}

	/** El resultado de comprobar que la clave pertenece al workspace del cliente. */
	enum Pertenencia { PERTENECE, OTRO_WORKSPACE }

	static final Duration PLAZO_DE_VERIFICACION = Duration.ofSeconds(10);
	private static final Pattern ID_DE_WORKSPACE = Pattern.compile("[A-Za-z0-9_-]{3,80}");
	private static final Duration VENTANA_DE_CONSULTAS = Duration.ofDays(30);
	private static final String EVENTO_DE_CONSULTA = "ASISTENTE_CONSULTA";

	private final IaDelCentroService ia;
	private final IaCredencialRepositoryPort credenciales;
	private final IaWorkspaceRepositoryPort workspaces;
	private final FabricaDeClaude claude;
	private final AdminDeAnthropic admin;
	private final AuditTrail auditTrail;
	private final AuditQuery auditQuery;
	private final OrganizationRepositoryPort organizaciones;
	private final TransactionTemplate transaccion;
	private final Clock clock;
	private final List<String> modelosPermitidos;
	private final IaConsumoService consumo;
	private final LimiteDeVerificaciones limite = new LimiteDeVerificaciones();

	@Autowired
	public IaDePlataformaService(IaDelCentroService ia, IaCredencialRepositoryPort credenciales,
			IaWorkspaceRepositoryPort workspaces, FabricaDeClaude claude, AdminDeAnthropic admin,
			AuditTrail auditTrail, AuditQuery auditQuery, OrganizationRepositoryPort organizaciones,
			PlatformTransactionManager transactionManager,
			@Value("${akine.ia.modelos-permitidos:claude-sonnet-5-5,claude-haiku-5-5}") List<String> modelosPermitidos,
			IaConsumoService consumo) {
		this(ia, credenciales, workspaces, claude, admin, auditTrail, auditQuery, organizaciones,
				transaccionPropia(transactionManager), Clock.systemUTC(), modelosPermitidos, consumo);
	}

	IaDePlataformaService(IaDelCentroService ia, IaCredencialRepositoryPort credenciales,
			IaWorkspaceRepositoryPort workspaces, FabricaDeClaude claude, AdminDeAnthropic admin,
			AuditTrail auditTrail, AuditQuery auditQuery, OrganizationRepositoryPort organizaciones,
			TransactionTemplate transaccion, Clock clock, List<String> modelosPermitidos) {
		this(ia, credenciales, workspaces, claude, admin, auditTrail, auditQuery, organizaciones, transaccion, clock,
				modelosPermitidos, null);
	}

	IaDePlataformaService(IaDelCentroService ia, IaCredencialRepositoryPort credenciales,
			IaWorkspaceRepositoryPort workspaces, FabricaDeClaude claude, AdminDeAnthropic admin,
			AuditTrail auditTrail, AuditQuery auditQuery, OrganizationRepositoryPort organizaciones,
			TransactionTemplate transaccion, Clock clock, List<String> modelosPermitidos, IaConsumoService consumo) {
		this.consumo = consumo;
		this.ia = ia;
		this.credenciales = credenciales;
		this.workspaces = workspaces;
		this.claude = claude;
		this.admin = admin;
		this.auditTrail = auditTrail;
		this.auditQuery = auditQuery;
		this.organizaciones = organizaciones;
		this.transaccion = transaccion;
		this.clock = clock;
		this.modelosPermitidos = modelosPermitidos.stream().map(String::strip).filter(m -> !m.isEmpty()).toList();
	}

	/**
	 * Siempre una transaccion nueva: {@link #alDejarDeSerIncluida} corre despues del commit del cambio de plan,
	 * y sumarse a esa transaccion ya cerrada perderia el borrado y su auditoria.
	 */
	private static TransactionTemplate transaccionPropia(PlatformTransactionManager transactionManager) {
		TransactionTemplate transaccion = new TransactionTemplate(transactionManager);
		transaccion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		return transaccion;
	}

	public List<String> modelosPermitidos() {
		return modelosPermitidos;
	}

	// ---------------------------------------------------------------------------------------------
	// Lectura
	// ---------------------------------------------------------------------------------------------

	/** Estado de la IA del centro. La lectura se audita (sin la clave). */
	public Vista ver(long organizationId, long accountId) {
		exigirOrganizacion(organizationId);
		NivelIa nivelIa = ia.nivel(organizationId);
		// Solo con IA integrada la plataforma ve consumo: con IA propia es del centro y no se le muestra.
		Vista vista = nivelIa == NivelIa.INTEGRADA
				? vistaIncluida(organizationId).con(consumo == null ? null : consumo.mesEnCurso(organizationId, nivelIa))
				: Vista.soloNivel(nivelIa, admin.configurada());
		transaccion.executeWithoutResult(status -> auditar(AuditEvents.IA_PLATAFORMA_CONSULTADA, organizationId,
				accountId, Map.of("nivelIa", nivelIa.name())));
		return vista;
	}

	private Vista vistaIncluida(long organizationId) {
		Optional<IaCredencial> credencial = dePlataforma(organizationId);
		Workspace workspace = workspaces.buscar(organizationId).orElse(null);
		String modelo = modeloDelCentro(organizationId, credencial);
		if (credencial.isEmpty()) {
			return new Vista(NivelIa.INTEGRADA, Estado.FALTA_CLAVE, workspace, null, modelo, null, null,
					admin.configurada(), modelosPermitidos, null);
		}
		IaCredencial c = credencial.get();
		Clave clave = new Clave(c.ultimos4(), c.cargadaEn(), c.utilizable());
		Instant ahora = Instant.now(clock);
		// Solo cuentan las consultas posteriores a la carga de la clave: una clave nueva borra el error de la vieja.
		List<AuditEventSummary> consultas = auditQuery.porPeriodo(
				new AuditEventFilter(organizationId, null, null, null, null, ahora.minus(VENTANA_DE_CONSULTAS), ahora,
						EVENTO_DE_CONSULTA),
				PageRequest.of(0, 200)).getContent().stream()
				.filter(e -> EVENTO_DE_CONSULTA.equals(e.eventType()))
				.filter(e -> e.occurredAt().isAfter(c.cargadaEn()))
				.sorted(Comparator.comparing(AuditEventSummary::occurredAt).reversed()).toList();
		Instant ultimaRespondida = consultas.stream().filter(e -> !"ERROR".equals(e.details().get("resultado")))
				.map(AuditEventSummary::occurredAt).findFirst().orElse(null);
		AuditEventSummary ultima = consultas.isEmpty() ? null : consultas.get(0);
		UltimoError error = ultima != null && "ERROR".equals(ultima.details().get("resultado"))
				? new UltimoError(ultima.details().getOrDefault("error", "ERROR"), ultima.occurredAt()) : null;
		if (!c.utilizable()) {
			error = new UltimoError("La clave guardada no se puede descifrar (cambió AKINE_IA_CLAVE): hay que volver a cargarla.",
					c.cargadaEn());
		}
		Estado estado = error != null ? Estado.NO_FUNCIONA : Estado.ACTIVA;
		return new Vista(NivelIa.INTEGRADA, estado, workspace, clave, modelo, ultimaRespondida, error,
				admin.configurada(), modelosPermitidos, null);
	}

	// ---------------------------------------------------------------------------------------------
	// Workspace
	// ---------------------------------------------------------------------------------------------

	/**
	 * Registra el workspace del cliente. Con {@code workspaceId} se registra el que el administrador creo a mano en
	 * Console; sin el, con Admin API, se crea {@code akine-centro-<orgId>-<slug>}.
	 *
	 * <p>Si el centro ya tiene uno (por ejemplo, porque volvio a la IA integrada: {@link #alDejarDeSerIncluida} lo
	 * conserva), sin {@code workspaceId} se reusa el registrado y no se crea otro en Anthropic; con un
	 * {@code workspaceId} distinto se reemplaza, y la auditoria guarda el anterior.
	 *
	 * @throws IaNoIncluidaException        si el centro no tiene IA integrada
	 * @throws CampoInvalidoException       si falta el id, no hay Admin API y el centro no tiene workspace
	 * @throws AdminDeAnthropicException    si la Admin API falla
	 */
	public Vista registrarWorkspace(long organizationId, long accountId, String workspaceId, String nombre) {
		var organizacion = exigirOrganizacion(organizationId);
		exigirIncluida(organizationId);
		Optional<Workspace> previo = workspaces.buscar(organizationId);
		String id = workspaceId == null ? null : workspaceId.strip();
		if (previo.isPresent() && (id == null || id.isEmpty() || id.equals(previo.get().workspaceId()))) {
			return vistaIncluida(organizationId);
		}
		String nombreFinal;
		String evento;
		if (id != null && !id.isEmpty()) {
			if (!ID_DE_WORKSPACE.matcher(id).matches()) {
				throw new CampoInvalidoException("workspaceId", "El id del workspace tiene caracteres que no lleva.");
			}
			nombreFinal = nombre == null || nombre.isBlank() ? id : nombre.strip();
			evento = AuditEvents.IA_PLATAFORMA_WORKSPACE_REGISTRADO;
		}
		else {
			if (!admin.configurada()) {
				throw new CampoInvalidoException("workspaceId", "Sin la Admin API de Anthropic configurada hay que "
						+ "indicar el id del workspace que se creó a mano en Claude Console.");
			}
			var creado = admin.crearWorkspace(nombreDeWorkspace(organizationId, organizacion.getSlug()));
			id = creado.id();
			nombreFinal = creado.nombre();
			evento = AuditEvents.IA_PLATAFORMA_WORKSPACE_CREADO;
		}
		String idGuardado = id;
		String nombreGuardado = nombreFinal;
		String eventoGuardado = evento;
		transaccion.executeWithoutResult(status -> {
			workspaces.guardar(organizationId, idGuardado, nombreGuardado, accountId, Instant.now(clock));
			Map<String, String> detalles = new LinkedHashMap<>();
			detalles.put("workspaceId", idGuardado);
			detalles.put("nombre", nombreGuardado);
			previo.ifPresent(w -> detalles.put("workspaceAnterior", w.workspaceId()));
			auditar(eventoGuardado, organizationId, accountId, detalles);
		});
		return vistaIncluida(organizationId);
	}

	static String nombreDeWorkspace(long organizationId, String slug) {
		return "akine-centro-" + organizationId + "-" + slug;
	}

	// ---------------------------------------------------------------------------------------------
	// Clave
	// ---------------------------------------------------------------------------------------------

	/**
	 * Carga o reemplaza la clave de plataforma. Misma limpieza y mismos rechazos que la carga del centro
	 * (token de suscripcion, clave de administracion). La verifica con Anthropic con el modelo del centro y, con
	 * Admin API, comprueba ademas que pertenezca al workspace del cliente (ver {@link #pertenencia}).
	 *
	 * @throws ClaveDeAnthropicInvalidaException si no es una clave de API, Anthropic la rechaza o es de otro workspace
	 * @throws ClaveNoVerificadaException        si no se pudo hablar con Anthropic
	 * @throws IaSinWorkspaceException           con Admin API y sin workspace registrado
	 */
	public Vista cargarClave(long organizationId, long accountId, String clave) {
		exigirOrganizacion(organizationId);
		exigirIncluida(organizationId);
		String limpia = ServicioDeIaService.limpiar(clave);
		ServicioDeIaService.exigirForma(limpia);
		Workspace workspace = workspaces.buscar(organizationId).orElse(null);
		if (admin.configurada() && workspace == null) {
			throw new IaSinWorkspaceException("Antes de cargar la clave hay que crear o registrar el workspace "
					+ "de Anthropic del centro: con la Admin API configurada la clave se comprueba contra él.");
		}
		Optional<String> modeloElegido = modeloElegido(organizationId, dePlataforma(organizationId));
		String modelo = modeloElegido.orElse(ia.modeloPorDefecto());
		limite.contar(organizationId, Instant.now(clock));
		ServicioDeIaService.exigirValida(claude.verificar(limpia, modelo, PLAZO_DE_VERIFICACION));
		String apiKeyId = null;
		if (admin.configurada()) {
			List<ClaveDeWorkspace> delWorkspace = admin.listarClaves(workspace.workspaceId());
			Optional<ClaveDeWorkspace> propia = claveDelWorkspace(limpia, delWorkspace);
			if (propia.isEmpty()) {
				throw new ClaveDeAnthropicInvalidaException("La clave es válida pero no pertenece al workspace "
						+ "del cliente (" + workspace.nombre() + "): creala en Claude Console dentro de ese workspace.");
			}
			apiKeyId = propia.get().id();
		}
		String idDeLaClave = apiKeyId;
		String modeloGuardado = modeloElegido.orElse(null);
		transaccion.executeWithoutResult(status -> {
			credenciales.guardar(organizationId, IaCredencial.Origen.PLATAFORMA, limpia, accountId, Instant.now(clock),
					workspace == null ? null : workspace.workspaceId(), modeloGuardado);
			if (idDeLaClave != null) {
				credenciales.fijarApiKeyId(organizationId, idDeLaClave);
			}
			Map<String, String> detalles = new LinkedHashMap<>();
			detalles.put("ultimos4", IaCredencial.ultimos4(limpia));
			detalles.put("verificadaContraWorkspace", String.valueOf(idDeLaClave != null));
			auditar(AuditEvents.IA_PLATAFORMA_CLAVE_CARGADA, organizationId, accountId, detalles);
		});
		return vistaIncluida(organizationId);
	}

	/**
	 * Vuelve a verificar la clave guardada, sin cambiar nada. Cuenta para el limite de verificaciones.
	 *
	 * @throws ClaveDeIaNoCargadaException si no hay clave de plataforma utilizable
	 */
	public VerificacionDeClave probar(long organizationId, long accountId) {
		exigirOrganizacion(organizationId);
		exigirIncluida(organizationId);
		Optional<IaCredencial> credencial = dePlataforma(organizationId);
		IaCredencial c = credencial.filter(IaCredencial::utilizable).orElseThrow(ClaveDeIaNoCargadaException::new);
		limite.contar(organizationId, Instant.now(clock));
		VerificacionDeClave resultado = claude.verificar(c.clave(), modeloDelCentro(organizationId, credencial),
				PLAZO_DE_VERIFICACION);
		transaccion.executeWithoutResult(status -> auditar(AuditEvents.IA_PLATAFORMA_CLAVE_PROBADA, organizationId,
				accountId, Map.of("ultimos4", c.ultimos4(), "resultado", resultado.resultado().name())));
		return resultado;
	}

	/**
	 * Elige el modelo del centro (lista cerrada), haya o no clave cargada. Con una clave utilizable la verifica
	 * contra el modelo nuevo antes de guardar; sin ella queda elegido y se verifica al cargar la clave.
	 */
	public Vista cambiarModelo(long organizationId, long accountId, String modelo) {
		exigirOrganizacion(organizationId);
		exigirIncluida(organizationId);
		String elegido = modelo == null ? "" : modelo.strip();
		if (!modelosPermitidos.contains(elegido)) {
			throw new CampoInvalidoException("modelo", "Modelo no admitido. Opciones: " + String.join(", ", modelosPermitidos) + ".");
		}
		Optional<IaCredencial> credencial = dePlataforma(organizationId);
		String anterior = modeloDelCentro(organizationId, credencial);
		credencial.filter(IaCredencial::utilizable).ifPresent(c -> {
					limite.contar(organizationId, Instant.now(clock));
					ServicioDeIaService.exigirValida(claude.verificar(c.clave(), elegido, PLAZO_DE_VERIFICACION));
				});
		transaccion.executeWithoutResult(status -> {
			credenciales.elegirModelo(organizationId, elegido, accountId, Instant.now(clock));
			// La credencial lleva su copia (es la que se usa al atender); sin credencial no toca nada.
			credenciales.cambiarModelo(organizationId, elegido);
			auditar(AuditEvents.IA_PLATAFORMA_MODELO_CAMBIADO, organizationId, accountId,
					Map.of("anterior", anterior, "nuevo", elegido));
		});
		return vistaIncluida(organizationId);
	}

	// ---------------------------------------------------------------------------------------------
	// Dejar de ser IA integrada
	// ---------------------------------------------------------------------------------------------

	/**
	 * El centro dejo de tener IA integrada (cambio de plan o baja): borra la credencial de plataforma. El workspace
	 * registrado y el modelo elegido se conservan: atribuyen el costo oficial historico del centro, y si vuelve a la
	 * IA integrada {@link #registrarWorkspace} reusa ese workspace. Con Admin API archiva antes la key en Anthropic;
	 * sin ella (o si falla) deja un aviso en la auditoria para archivarla a mano. Nunca lanza: corre despues del
	 * commit del cambio de plan.
	 */
	public void alDejarDeSerIncluida(long organizationId) {
		try {
			Optional<IaCredencial> credencial = credenciales.buscar(organizationId)
					.filter(c -> c.origen() == IaCredencial.Origen.PLATAFORMA);
			if (credencial.isEmpty()) {
				return;
			}
			String ultimos4 = credencial.get().ultimos4();
			String apiKeyId = credenciales.apiKeyIdDe(organizationId).orElse(null);
			String archivada = "no";
			String motivo = null;
			if (admin.configurada() && apiKeyId != null) {
				try {
					admin.archivarClave(apiKeyId);
					archivada = "si";
				}
				catch (AdminDeAnthropicException e) {
					motivo = e.getMotivo().name();
				}
			}
			else {
				motivo = admin.configurada() ? "SIN_API_KEY_ID" : "NO_CONFIGURADA";
			}
			String archivadaFinal = archivada;
			String motivoFinal = motivo;
			String workspaceId = credencial.get().workspaceId();
			transaccion.executeWithoutResult(status -> {
				credenciales.borrar(organizationId, IaCredencial.Origen.PLATAFORMA);
				Map<String, String> detalles = new LinkedHashMap<>();
				detalles.put("ultimos4", ultimos4);
				if (workspaceId != null) {
					detalles.put("workspaceId", workspaceId);
				}
				if ("si".equals(archivadaFinal)) {
					detalles.put("apiKeyId", apiKeyId);
					auditar(AuditEvents.IA_PLATAFORMA_CLAVE_ARCHIVADA, organizationId, null, detalles);
				}
				else {
					detalles.put("motivo", motivoFinal);
					if (apiKeyId != null) {
						detalles.put("apiKeyId", apiKeyId);
					}
					detalles.put("aviso", "Archivar la API key a mano en Claude Console");
					auditar(AuditEvents.IA_PLATAFORMA_CLAVE_PARA_ARCHIVAR_A_MANO, organizationId, null, detalles);
				}
			});
		}
		catch (RuntimeException e) {
			org.slf4j.LoggerFactory.getLogger(IaDePlataformaService.class)
					.error("IA: no se pudo limpiar la credencial de plataforma del centro {} al dejar la IA integrada",
							organizationId, e);
		}
	}

	/** Si el centro paso de IA integrada a otre nivel al cambiar sus adicionales. */
	static boolean dejoDeSerIncluida(java.util.Set<Adicional> antes,
			java.util.Set<Adicional> despues) {
		return Adicional.nivelIa(antes) == NivelIa.INTEGRADA
				&& Adicional.nivelIa(despues) != NivelIa.INTEGRADA;
	}

	// ---------------------------------------------------------------------------------------------
	// Auxiliares
	// ---------------------------------------------------------------------------------------------

	/**
	 * Busca la clave pegada entre las del workspace. Anthropic devuelve {@code partial_key_hint}: el comienzo y el
	 * final de la clave unidos por {@code ...}. Coincide si la clave empieza y termina con esas partes.
	 *
	 * <p><b>Limites:</b> no es una prueba criptografica, es una comprobacion por pista parcial. Una pista con pocos
	 * caracteres visibles solo descarta las claves que no encajan; dos claves del mismo workspace con el mismo
	 * comienzo y final serian indistinguibles (probabilidad despreciable), y se toma la primera. Una pista sin
     * {@code ...} no se puede comparar y no coincide con nada. Lo que si garantiza: una clave de otro workspace
	 * (otra pista) se rechaza, y la clave ya fue verificada contra Anthropic antes.
	 */
	static Optional<ClaveDeWorkspace> claveDelWorkspace(String clave, List<ClaveDeWorkspace> claves) {
		return claves.stream().filter(k -> k.estado() == null || "active".equalsIgnoreCase(k.estado()))
				.filter(k -> coincideConLaPista(clave, k.pista())).findFirst();
	}

	static boolean coincideConLaPista(String clave, String pista) {
		if (pista == null) {
			return false;
		}
		int corte = pista.indexOf("...");
		if (corte < 0) {
			return false;
		}
		String comienzo = pista.substring(0, corte);
		String fin = pista.substring(corte + 3);
		return !comienzo.isEmpty() && !fin.isEmpty() && clave.length() > comienzo.length() + fin.length()
				&& clave.startsWith(comienzo) && clave.endsWith(fin);
	}

	private Optional<IaCredencial> dePlataforma(long organizationId) {
		return credenciales.buscar(organizationId).filter(c -> c.origen() == IaCredencial.Origen.PLATAFORMA);
	}

	private String modeloDelCentro(long organizationId, Optional<IaCredencial> credencial) {
		return modeloElegido(organizationId, credencial).orElse(ia.modeloPorDefecto());
	}

	/** El de la credencial de plataforma o, si no la hay, el elegido antes de cargarla. */
	private Optional<String> modeloElegido(long organizationId, Optional<IaCredencial> credencial) {
		return credencial.map(IaCredencial::modelo).or(() -> credenciales.modeloElegido(organizationId));
	}

	private com.akine.organization.domain.Organization exigirOrganizacion(long organizationId) {
		return organizaciones.findByIdAndActiveTrue(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
	}

	private void exigirIncluida(long organizationId) {
		NivelIa nivelIa = ia.nivel(organizationId);
		if (nivelIa != NivelIa.INTEGRADA) {
			throw new IaNoIncluidaException(nivelIa);
		}
	}

	private void auditar(String evento, long organizationId, Long accountId, Map<String, String> detalles) {
		auditTrail.record(AuditEvents.deOrganizacion(evento, organizationId, accountId, detalles, Instant.now(clock)));
	}
}
