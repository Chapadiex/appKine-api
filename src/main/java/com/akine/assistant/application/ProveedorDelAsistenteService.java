package com.akine.assistant.application;

import com.akine.assistant.domain.AsistenteAjustes;
import com.akine.assistant.domain.EleccionDeProveedor;
import com.akine.assistant.domain.ProveedorDelCentro;
import com.akine.assistant.domain.exception.AsistenteDeshabilitadoException;
import com.akine.assistant.domain.exception.AsistenteSinClaveException;
import com.akine.assistant.domain.exception.ClaveDeAnthropicInvalidaException;
import com.akine.assistant.domain.exception.ClaveNoVerificadaException;
import com.akine.assistant.domain.exception.DemasiadasVerificacionesException;
import com.akine.assistant.domain.exception.SedeNoEncontradaException;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.identity.AccountIdentity;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.modelo.agente.ConfiguracionDelAgente;
import com.akine.platform.spi.modelo.agente.ConfiguracionDelAgente.ProveedorConfigurado;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude;
import com.akine.platform.spi.modelo.agente.FabricaDeClaude.VerificacionDeClave;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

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
 * Con que modelo responde el asistente de un centro y su clave de Anthropic
 * (docs/diseno/AKINE-asistente-clave-anthropic.md). Todo exige {@code tenant:update} (el ORG_ADMIN).
 *
 * <p>La clave nunca vuelve: lo que sale es si hay una, sus ultimos cuatro caracteres, quien la cargo y
 * cuando. Antes de guardarla se verifica con Anthropic (sin generar texto); una clave que Anthropic no
 * acepta, o que no se pudo verificar, no se guarda. Solo se aceptan claves de API: un token de
 * suscripcion ({@code sk-ant-oat...}) o una clave de administracion ({@code sk-ant-admin...}) se rechazan
 * antes de llamar a nadie.
 */
@Service
public class ProveedorDelAsistenteService {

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

	private final AsistenteAjustes ajustes;
	private final ProveedoresDeLosCentros centros;
	private final FabricaDeClaude claude;
	private final ConfiguracionDelAgente servidor;
	private final PermissionGuard permissionGuard;
	private final AccountIdentityDirectory identidades;
	private final AuditoriaDelAsistente auditoria;
	private final Clock clock;
	private final Map<Long, Deque<Instant>> verificaciones = new ConcurrentHashMap<>();

	@Autowired
	public ProveedorDelAsistenteService(AsistenteAjustes ajustes, ProveedoresDeLosCentros centros,
			FabricaDeClaude claude, ConfiguracionDelAgente servidor, PermissionGuard permissionGuard,
			AccountIdentityDirectory identidades, AuditoriaDelAsistente auditoria) {
		this(ajustes, centros, claude, servidor, permissionGuard, identidades, auditoria, Clock.systemUTC());
	}

	ProveedorDelAsistenteService(AsistenteAjustes ajustes, ProveedoresDeLosCentros centros, FabricaDeClaude claude,
			ConfiguracionDelAgente servidor, PermissionGuard permissionGuard, AccountIdentityDirectory identidades,
			AuditoriaDelAsistente auditoria, Clock clock) {
		this.ajustes = ajustes;
		this.centros = centros;
		this.claude = claude;
		this.servidor = servidor;
		this.permissionGuard = permissionGuard;
		this.identidades = identidades;
		this.auditoria = auditoria;
		this.clock = clock;
	}

	/**
	 * Lo que el centro eligio y lo que se puede mostrar de su clave.
	 *
	 * @param claveUtilizable hay clave y se pudo descifrar (si cambio la clave del despliegue, no)
	 * @param modeloDelServidor el modelo del proveedor del despliegue, para nombrarlo; puede ser nulo
	 */
	public record EstadoDelProveedor(EleccionDeProveedor eleccion, boolean tieneClave, boolean claveUtilizable,
			String ultimos4, String cargadaPor, Instant cargadaEn, String modeloClaude, String proveedorDelServidor,
			String modeloDelServidor) {
	}

	public EstadoDelProveedor ver(ActorDelAsistente actor, long organizationId) {
		exigirAdministrador(actor, organizationId);
		return estado(organizationId);
	}

	/**
	 * Verifica la clave con Anthropic y, si la acepta, la guarda cifrada (reemplaza a la anterior). No
	 * cambia el modelo elegido: Claude se elige aparte.
	 *
	 * @throws ClaveDeAnthropicInvalidaException si no es una clave de API o Anthropic la rechaza
	 * @throws ClaveNoVerificadaException        si no se pudo hablar con Anthropic
	 */
	public EstadoDelProveedor cargarClave(ActorDelAsistente actor, long organizationId, String clave) {
		exigirAdministrador(actor, organizationId);
		String limpia = limpiar(clave);
		exigirForma(limpia);
		contarVerificacion(organizationId);
		VerificacionDeClave verificacion = claude.verificar(limpia, PLAZO_DE_VERIFICACION);
		switch (verificacion.resultado()) {
			case VALIDA -> {
			}
			case RECHAZADA, SIN_MODELO -> throw new ClaveDeAnthropicInvalidaException(verificacion.detalle());
			case SIN_RESPUESTA -> throw new ClaveNoVerificadaException(verificacion.detalle());
		}
		centros.guardarClave(organizationId, limpia, actor.accountId(), Instant.now(clock));
		auditoria.registrarAccion("ASISTENTE_CLAVE_ANTHROPIC_CARGADA", organizationId, actor.consultorioId(),
				actor.accountId(), Map.of("ultimos4", limpia.substring(limpia.length() - 4)));
		return estado(organizationId);
	}

	/** Borra la clave y vuelve al modelo del servidor. */
	public EstadoDelProveedor borrarClave(ActorDelAsistente actor, long organizationId) {
		exigirAdministrador(actor, organizationId);
		centros.borrarClave(organizationId, Instant.now(clock));
		auditoria.registrarAccion("ASISTENTE_CLAVE_ANTHROPIC_BORRADA", organizationId, actor.consultorioId(),
				actor.accountId(), Map.of());
		return estado(organizationId);
	}

	/** @throws AsistenteSinClaveException si se elige Claude sin una clave utilizable */
	public EstadoDelProveedor elegir(ActorDelAsistente actor, long organizationId, EleccionDeProveedor eleccion) {
		exigirAdministrador(actor, organizationId);
		if (eleccion == EleccionDeProveedor.CLAUDE
				&& centros.buscar(organizationId).map(p -> p.claveAnthropic() == null).orElse(true)) {
			throw new AsistenteSinClaveException();
		}
		centros.elegir(organizationId, eleccion, Instant.now(clock));
		auditoria.registrarAccion("ASISTENTE_PROVEEDOR_ELEGIDO", organizationId, actor.consultorioId(),
				actor.accountId(), Map.of("eleccion", eleccion.name()));
		return estado(organizationId);
	}

	/** Vuelve a verificar la clave guardada, sin cambiar nada. */
	public VerificacionDeClave probar(ActorDelAsistente actor, long organizationId) {
		exigirAdministrador(actor, organizationId);
		String clave = centros.buscar(organizationId).map(ProveedorDelCentro::claveAnthropic).orElse(null);
		if (clave == null) {
			throw new AsistenteSinClaveException();
		}
		contarVerificacion(organizationId);
		return claude.verificar(clave, PLAZO_DE_VERIFICACION);
	}

	private EstadoDelProveedor estado(long organizationId) {
		ProveedorDelCentro p = centros.buscar(organizationId).orElse(ProveedorDelCentro.sinElegir(organizationId));
		String cargadaPor = p.cargadaPor() == null ? null
				: identidades.identidadesDe(List.of(p.cargadaPor())).values().stream()
						.map(AccountIdentity::nombreCompleto).findFirst().orElse(null);
		ProveedorConfigurado delServidor = proveedorDelServidor();
		return new EstadoDelProveedor(p.eleccion(), p.tieneClave(), p.claveAnthropic() != null, p.ultimos4(),
				cargadaPor, p.cargadaEn(), claude.modelo(), delServidor == null ? null : delServidor.nombre(),
				delServidor == null ? null : delServidor.modelo());
	}

	/** El que responde cuando el centro no usa Claude: el principal del despliegue, o su alternativo. */
	private ProveedorConfigurado proveedorDelServidor() {
		ProveedorConfigurado principal = servidor.principal();
		if (principal != null && !"claude".equals(principal.nombre())) {
			return principal;
		}
		return servidor.alternativo() != null ? servidor.alternativo() : principal;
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

	private void exigirAdministrador(ActorDelAsistente actor, long organizationId) {
		if (!ajustes.enabled()) {
			throw new AsistenteDeshabilitadoException();
		}
		if (actor.organizationId() == null) {
			throw new AccessDeniedException("La operacion requiere un contexto de trabajo activo");
		}
		if (actor.organizationId() != organizationId) {
			// Otra organizacion: para quien no tiene acceso, no existe.
			throw new SedeNoEncontradaException();
		}
		permissionGuard.requirePermission(PermissionQuery.of(actor.accountId(), "tenant:update", organizationId,
				Instant.now(clock)));
	}
}
