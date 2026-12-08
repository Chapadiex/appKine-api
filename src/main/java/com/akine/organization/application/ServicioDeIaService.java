package com.akine.organization.application;

import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.PermissionCode;
import com.akine.organization.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.organization.domain.exception.ClaveDeIaNoCargadaException;
import com.akine.organization.domain.exception.ClaveNoVerificadaException;
import com.akine.organization.domain.exception.DemasiadasVerificacionesException;
import com.akine.organization.domain.exception.IaModalidadNoPermiteClaveException;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.spi.NivelIa;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * El servicio de IA del centro: con que nivel lo tiene (la define el plan) y, con IA propia, su clave de
 * Anthropic (docs/diseno/AKINE-ia-con-key-propia.md).
 *
 * <p>Leer el nivel alcanza con ser miembro. Los datos de la clave son solo del ORG_ADMIN
 * ({@code tenant:update}), y solo con IA propia: un centro con IA integrada no ve nada de la credencial de
 * plataforma, ni siquiera si existe. Cargar, borrar y probar la clave exigen cuenta propia (409
 * {@code ia-modalidad-no-permite-clave}).
 *
 * <p>La clave nunca vuelve: lo que sale es sus ultimos cuatro caracteres, quien la cargo y cuando. Antes de
 * guardarla se verifica con Anthropic (sin generar texto); una clave que Anthropic no acepta, o que no se pudo
 * verificar, no se guarda. Solo se aceptan claves de API: un token de suscripcion ({@code sk-ant-oat...}) o una
 * clave de administracion ({@code sk-ant-admin...}) se rechazan antes de llamar a nadie.
 */
@Service
public class ServicioDeIaService {

	/**
	 * Lo minimo para mandarla a Anthropic: {@code sk-ant-} y caracteres de clave. Si es valida lo decide
	 * Anthropic: un formato propio mas estricto rechazaria claves buenas si Console cambia el formato.
	 */
	static final Pattern FORMA_DE_CLAVE = Pattern.compile("sk-ant-[A-Za-z0-9_-]{20,300}");
	private static final Pattern ESPACIOS = Pattern.compile("\\s+");
	static final Duration PLAZO_DE_VERIFICACION = Duration.ofSeconds(10);
	/** Verificaciones por centro en la ventana: alcanza para corregir un error de copiado, no para probar claves. */
	static final int VERIFICACIONES_POR_VENTANA = 6;
	static final Duration VENTANA = Duration.ofMinutes(10);

	private final IaDelCentroService ia;
	private final IaCredencialRepositoryPort credenciales;
	private final FabricaDeClaude claude;
	private final PermissionEvaluator permisos;
	private final AccountIdentityDirectory identidades;
	private final AuditTrail auditTrail;
	private final TransactionTemplate transaccion;
	private final Clock clock;
	private final IaConsumoService consumo;
	private final Map<Long, Deque<Instant>> verificaciones = new ConcurrentHashMap<>();

	@Autowired
	public ServicioDeIaService(IaDelCentroService ia, IaCredencialRepositoryPort credenciales, FabricaDeClaude claude,
			PermissionEvaluator permisos, AccountIdentityDirectory identidades, AuditTrail auditTrail,
			PlatformTransactionManager transactionManager, IaConsumoService consumo) {
		this(ia, credenciales, claude, permisos, identidades, auditTrail, new TransactionTemplate(transactionManager),
				Clock.systemUTC(), consumo);
	}

	ServicioDeIaService(IaDelCentroService ia, IaCredencialRepositoryPort credenciales, FabricaDeClaude claude,
			PermissionEvaluator permisos, AccountIdentityDirectory identidades, AuditTrail auditTrail,
			TransactionTemplate transaccion, Clock clock) {
		this(ia, credenciales, claude, permisos, identidades, auditTrail, transaccion, clock, null);
	}

	ServicioDeIaService(IaDelCentroService ia, IaCredencialRepositoryPort credenciales, FabricaDeClaude claude,
			PermissionEvaluator permisos, AccountIdentityDirectory identidades, AuditTrail auditTrail,
			TransactionTemplate transaccion, Clock clock, IaConsumoService consumo) {
		this.consumo = consumo;
		this.ia = ia;
		this.credenciales = credenciales;
		this.claude = claude;
		this.permisos = permisos;
		this.identidades = identidades;
		this.auditTrail = auditTrail;
		this.transaccion = transaccion;
		this.clock = clock;
	}

	/**
	 * Lo que se le muestra a quien consulta.
	 *
	 * @param clave  la clave del centro: solo con IA propia, solo al ORG_ADMIN y solo si cargo una; si no, {@code null}
	 * @param modelo el modelo con el que se atiende, solo con IA propia y solo al ORG_ADMIN
	 */
	public record Estado(NivelIa nivelIa, ClaveDelCentro clave, String modelo,
			IaConsumoService.ConsumoDelMes consumo) {

		public Estado(NivelIa nivelIa, ClaveDelCentro clave, String modelo) {
			this(nivelIa, clave, modelo, null);
		}
	}

	/**
	 * @param utilizable false si no se puede descifrar (cambio la clave del despliegue): hay que volver a cargarla
	 */
	public record ClaveDelCentro(String ultimos4, boolean utilizable, String cargadaPor, Instant cargadaEn) {
	}

	/** @param accountId quien consulta, para saber si ve los datos de la clave */
	public Estado ver(long organizationId, long accountId) {
		NivelIa nivelIa = ia.nivel(organizationId);
		if (nivelIa == NivelIa.INTEGRADA && consumo != null) {
			return new Estado(nivelIa, null, null, consumo.mesEnCurso(organizationId, nivelIa));
		}
		if (nivelIa != NivelIa.PROPIA || !esAdministrador(accountId, organizationId)) {
			return new Estado(nivelIa, null, null);
		}
		Estado estado = estadoDeCuentaPropia(organizationId);
		return consumo == null ? estado : new Estado(estado.nivelIa(), estado.clave(), estado.modelo(),
				consumo.mesEnCurso(organizationId, nivelIa));
	}

	/**
	 * Verifica la clave con Anthropic y, si la acepta, la guarda cifrada (reemplaza a la anterior).
	 *
	 * @throws IaModalidadNoPermiteClaveException si el plan no es de cuenta propia
	 * @throws ClaveDeAnthropicInvalidaException  si no es una clave de API o Anthropic la rechaza
	 * @throws ClaveNoVerificadaException         si no se pudo hablar con Anthropic
	 */
	public Estado cargarClave(long organizationId, long accountId, String clave) {
		exigirCuentaPropia(organizationId);
		String limpia = limpiar(clave);
		exigirForma(limpia);
		contarVerificacion(organizationId);
		VerificacionDeClave verificacion = claude.verificar(limpia, ia.modeloPorDefecto(), PLAZO_DE_VERIFICACION);
		switch (verificacion.resultado()) {
			case VALIDA -> {
			}
			case RECHAZADA, SIN_MODELO -> throw new ClaveDeAnthropicInvalidaException(verificacion.detalle());
			case SIN_RESPUESTA -> throw new ClaveNoVerificadaException(verificacion.detalle());
		}
		transaccion.executeWithoutResult(status -> {
			credenciales.guardar(organizationId, IaCredencial.Origen.CENTRO, limpia, accountId, Instant.now(clock),
					null, null);
			auditar(AuditEvents.ORGANIZATION_IA_CLAVE_CARGADA, organizationId, accountId,
					Map.of("ultimos4", IaCredencial.ultimos4(limpia)));
		});
		return estadoDeCuentaPropia(organizationId);
	}

	/** Borra la clave del centro: sin ella la IA del centro no responde hasta que cargue otra. */
	public Estado borrarClave(long organizationId, long accountId) {
		exigirCuentaPropia(organizationId);
		transaccion.executeWithoutResult(status -> {
			if (credenciales.borrar(organizationId, IaCredencial.Origen.CENTRO)) {
				auditar(AuditEvents.ORGANIZATION_IA_CLAVE_BORRADA, organizationId, accountId, Map.of());
			}
		});
		return estadoDeCuentaPropia(organizationId);
	}

	/**
	 * Vuelve a verificar la clave guardada, sin cambiar nada.
	 *
	 * @throws ClaveDeIaNoCargadaException si el centro no cargo una clave utilizable
	 */
	public VerificacionDeClave probar(long organizationId) {
		exigirCuentaPropia(organizationId);
		String clave = credenciales.buscar(organizationId).filter(c -> c.origen() == IaCredencial.Origen.CENTRO)
				.map(IaCredencial::clave).orElse(null);
		if (clave == null) {
			throw new ClaveDeIaNoCargadaException();
		}
		contarVerificacion(organizationId);
		return claude.verificar(clave, ia.modeloPorDefecto(), PLAZO_DE_VERIFICACION);
	}

	private Estado estadoDeCuentaPropia(long organizationId) {
		ClaveDelCentro clave = credenciales.buscar(organizationId).filter(c -> c.origen() == IaCredencial.Origen.CENTRO)
				.map(c -> new ClaveDelCentro(c.ultimos4(), c.utilizable(), nombreDe(c.cargadaPor()), c.cargadaEn()))
				.orElse(null);
		return new Estado(NivelIa.PROPIA, clave, ia.modeloPorDefecto());
	}

	private String nombreDe(Long cuentaId) {
		return cuentaId == null ? null
				: identidades.identidadesDe(List.of(cuentaId)).values().stream()
						.map(AccountIdentity::nombreCompleto).findFirst().orElse(null);
	}

	private boolean esAdministrador(long accountId, long organizationId) {
		return permisos.evaluate(PermissionQuery.of(accountId, PermissionCode.TENANT_UPDATE.code(), organizationId, Instant.now(clock)))
				.granted();
	}

	private void exigirCuentaPropia(long organizationId) {
		NivelIa nivelIa = ia.nivel(organizationId);
		if (nivelIa != NivelIa.PROPIA) {
			throw new IaModalidadNoPermiteClaveException(nivelIa);
		}
	}

	private void auditar(String evento, long organizationId, long accountId, Map<String, String> detalles) {
		auditTrail.record(new AuditEntry(organizationId, null, accountId, evento, AuditEvents.ENTITY_ORGANIZATION,
				organizationId, null, null, detalles, null, AuditEvents.correlationId(), Instant.now(clock)));
	}

	/**
	 * Sin espacios ni saltos de linea (ninguna clave los tiene: aparecen al copiarla partida) y sin las
	 * comillas o el {@code ANTHROPIC_API_KEY=} de un archivo .env.
	 */
	static String limpiar(String clave) {
		String limpia = clave == null ? "" : ESPACIOS.matcher(clave).replaceAll("");
		if (limpia.startsWith("ANTHROPIC_API_KEY=")) {
			limpia = limpia.substring("ANTHROPIC_API_KEY=".length());
		}
		if (limpia.length() >= 2 && (limpia.startsWith("\"") && limpia.endsWith("\"")
				|| limpia.startsWith("'") && limpia.endsWith("'"))) {
			limpia = limpia.substring(1, limpia.length() - 1);
		}
		return limpia;
	}

	static void exigirForma(String clave) {
		if (clave.startsWith("sk-ant-oat")) {
			throw new ClaveDeAnthropicInvalidaException("Eso es un token de una suscripción de Claude (claude setup-token), "
					+ "no una clave de API. Anthropic no permite usar la suscripción en otras aplicaciones: "
					+ "creá una clave de API en Claude Console.");
		}
		if (clave.startsWith("sk-ant-admin")) {
			throw new ClaveDeAnthropicInvalidaException("Eso es una clave de administración de Anthropic, que da "
					+ "control de toda la organización. El asistente necesita una clave de API común: creala en "
					+ "Claude Console → API keys.");
		}
		if (!clave.startsWith("sk-ant-")) {
			throw new ClaveDeAnthropicInvalidaException("Eso no parece una clave de API de Anthropic: tiene que empezar "
					+ "con sk-ant-. Copiala entera desde Claude Console → API keys.");
		}
		if (!FORMA_DE_CLAVE.matcher(clave).matches()) {
			throw new ClaveDeAnthropicInvalidaException("La clave empieza bien pero tiene " + clave.length()
					+ " caracteres o alguno que una clave no lleva. Copiala de nuevo, entera, desde Claude Console.");
		}
	}

	/** Ventana deslizante por centro, en memoria: con una instancia alcanza. */
	private void contarVerificacion(long organizationId) {
		Instant ahora = Instant.now(clock);
		Deque<Instant> recientes = verificaciones.computeIfAbsent(organizationId, id -> new ArrayDeque<>());
		synchronized (recientes) {
			while (!recientes.isEmpty() && recientes.peekFirst().isBefore(ahora.minus(VENTANA))) {
				recientes.pollFirst();
			}
			if (recientes.size() >= VERIFICACIONES_POR_VENTANA) {
				throw new DemasiadasVerificacionesException();
			}
			recientes.addLast(ahora);
		}
	}
}
