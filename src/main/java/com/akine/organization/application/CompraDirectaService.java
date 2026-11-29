package com.akine.organization.application;

import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.application.PasarelaDePago.PreferenciaCreada;
import com.akine.organization.application.PasarelaDePago.SolicitudDePreferencia;
import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.Plan;
import com.akine.organization.domain.SubscriptionCobro;
import com.akine.organization.domain.exception.IntentoDePagoNotFoundException;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import com.akine.organization.domain.exception.TerminosDelPedidoException;
import com.akine.organization.domain.port.CompraDirectaRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.CompraDirectaPagada;
import com.akine.organization.spi.Servicio;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.identity.CuentaDelSistema;
import com.akine.platform.spi.terminos.TerminosVigentes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Compra directa de un centro desde la landing (28/11/2026, tramo B, docs/diseno/AKINE-compra-directa.md
 * §4 y §9).
 *
 * <p>Publico y sin cuenta. Crear la compra es lo mismo que el pago del centro (tramo A,
 * {@link PagoService}): cotizar en el servidor, guardar el intento congelado y la compra en una
 * transaccion corta, pedir la preferencia <b>fuera</b> de toda transaccion y guardar lo que respondio
 * Mercado Pago en otra. El centro no se crea aca: lo crea {@code identity} cuando el pago se aprueba
 * ({@link ProcesadorDePago}, {@link AltaPorCompraService}).
 *
 * <h2>Defensas del endpoint publico</h2>
 *
 * <ul>
 *   <li>Limite por IP ({@code RateLimitFilter}), largos maximos y correo valido (el DTO).</li>
 *   <li>Campo trampa: con texto responde con la misma forma (referencia al azar e {@code initPoint}
 *       a la propia pagina de resultado, que mostrara "vencida") y no guarda nada (§9.9).</li>
 *   <li>Terminos: la version aceptada tiene que ser la vigente, como el pedido de prueba.</li>
 *   <li>Idempotencia por clave y por el pedido entero: la misma clave con otro pedido es 409 (§9.7).</li>
 * </ul>
 *
 * <p>La consulta del estado ({@link #ver}) no expone datos del comprador salvo el correo enmascarado.
 */
@Service
public class CompraDirectaService {

	private static final Logger log = LoggerFactory.getLogger(CompraDirectaService.class);

	private static final int CLAVE_MAXIMA = 100;

	/** Ruta del frontend a la que vuelve el comprador; la referencia va como {@code ?ref=}. */
	static final String RUTA_DE_RESULTADO = "/compra/resultado?ref=";

	/** Una compra PROVISIONANDO sin novedades por mas de esto se relanza desde la consulta publica (§3.3). */
	static final Duration RELANZAR_DESPUES_DE = Duration.ofMinutes(2);

	private final IntentoDePagoRepositoryPort intentos;
	private final CompraDirectaRepositoryPort compras;
	private final PlanCatalogService planes;
	private final CotizadorDeSuscripcion cotizador;
	private final PasarelaDePago pasarela;
	private final ProcesadorDePago procesador;
	private final TerminosVigentes terminos;
	private final CuentaDelSistema cuentaDelSistema;
	private final AuditTrail auditTrail;
	private final ApplicationEventPublisher eventos;
	private final TransactionTemplate tx;

	public CompraDirectaService(IntentoDePagoRepositoryPort intentos, CompraDirectaRepositoryPort compras,
			PlanCatalogService planes, CotizadorDeSuscripcion cotizador, PasarelaDePago pasarela,
			ProcesadorDePago procesador, TerminosVigentes terminos, CuentaDelSistema cuentaDelSistema,
			AuditTrail auditTrail, ApplicationEventPublisher eventos, PlatformTransactionManager transactionManager) {
		this.intentos = intentos;
		this.compras = compras;
		this.planes = planes;
		this.cotizador = cotizador;
		this.pasarela = pasarela;
		this.procesador = procesador;
		this.terminos = terminos;
		this.cuentaDelSistema = cuentaDelSistema;
		this.auditTrail = auditTrail;
		this.eventos = eventos;
		this.tx = new TransactionTemplate(transactionManager);
	}

	/**
	 * El formulario de la landing. {@code trampa} es el campo oculto para bots.
	 *
	 * @param zonaHoraria IANA; nula o vacia = {@code America/Argentina/Cordoba}
	 */
	public record Pedido(String planCode, Set<Servicio> servicios, Set<Adicional> adicionales, int meses,
			String nombre, String apellido, String email, String telefono, String nombreCentro, String ciudad,
			String zonaHoraria, Boolean aceptaTerminos, String versionTerminos, String trampa) {

		public Pedido {
			servicios = servicios == null || servicios.isEmpty() ? Set.of() : Set.copyOf(servicios);
			adicionales = adicionales == null || adicionales.isEmpty() ? Set.of() : Set.copyOf(adicionales);
		}
	}

	/** La referencia publica de la compra y la URL de Checkout Pro. */
	public record CompraIniciada(UUID referencia, String initPoint) {
	}

	/** Lo unico que ve la consulta publica: el estado y el correo enmascarado (§4). */
	public record EstadoDeCompraView(UUID referencia, EstadoPublicoDeCompra estado, String emailEnmascarado) {
	}

	/**
	 * Crea el intento, la compra y la preferencia de Mercado Pago.
	 *
	 * @throws IntentoDePagoNotFoundException si el pago en linea esta apagado (404)
	 * @throws TerminosDelPedidoException     si no se aceptaron los terminos vigentes (400)
	 * @throws IllegalArgumentException       dato invalido (400)
	 * @throws PlanNotFoundException          el plan no existe o no se ofrece (404)
	 * @throws com.akine.organization.domain.exception.PrecioNoDefinidoException falta un precio (409)
	 * @throws IdempotencyKeyConflictException la clave ya se uso con otro pedido (409)
	 * @throws PagoNoDisponibleException      Mercado Pago no respondio (502)
	 */
	public CompraIniciada crear(Pedido pedido, String idempotencyKey) {
		exigirHabilitada();
		if (esTrampa(pedido.trampa())) {
			return trampa();
		}
		if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > CLAVE_MAXIMA) {
			throw new IllegalArgumentException("El header Idempotency-Key es obligatorio, de hasta "
					+ CLAVE_MAXIMA + " caracteres");
		}
		String versionAceptada = exigirTerminos(pedido);
		if (pedido.servicios().isEmpty()) {
			throw new IllegalArgumentException("Elegí al menos un servicio");
		}
		if (pedido.meses() < 1 || pedido.meses() > SubscriptionCobro.MESES_MAXIMOS) {
			throw new IllegalArgumentException("Los meses van de 1 a " + SubscriptionCobro.MESES_MAXIMOS);
		}
		String zona = pedido.zonaHoraria() == null || pedido.zonaHoraria().isBlank()
				? OrganizationService.TIMEZONE_POR_DEFECTO : ZonasHorarias.exigirValida(pedido.zonaHoraria().strip());
		String clave = idempotencyKey.strip();
		String hash = hashDe(pedido, zona);

		Optional<IntentoDePago> previo = leerPorClave(clave);
		if (previo.isPresent()) {
			return repetido(previo.get(), hash, clave);
		}
		Nueva nueva;
		try {
			nueva = tx.execute(estado -> guardarNueva(pedido, zona, versionAceptada, clave, hash));
		} catch (DataIntegrityViolationException carrera) {
			IntentoDePago ganador = leerPorClave(clave).orElseThrow(() -> carrera);
			return repetido(ganador, hash, clave);
		}
		return pedirPreferencia(nueva);
	}

	/** El campo trampa llego con texto: lo lleno un bot. */
	public static boolean esTrampa(String trampa) {
		return trampa != null && !trampa.isBlank();
	}

	/**
	 * La respuesta al campo trampa (§9.9): la misma forma que una compra real, sin guardar nada y
	 * sin mirar el resto del pedido ni la clave de idempotencia, para que el bot no aprenda nada de
	 * un 400. El {@code initPoint} apunta a la propia pagina de resultado, que de una referencia que
	 * no existe muestra "vencida"; la web solo redirige a hosts de Mercado Pago, asi que no la sigue.
	 *
	 * @throws IntentoDePagoNotFoundException si el pago en linea esta apagado (404), como a cualquiera
	 */
	public CompraIniciada trampa() {
		exigirHabilitada();
		UUID falsa = UUID.randomUUID();
		log.info("Compra directa descartada por el campo trampa");
		return new CompraIniciada(falsa, pasarela.urlPublica(RUTA_DE_RESULTADO + falsa));
	}

	/**
	 * El estado de una compra, para la pagina de resultado. Una referencia que no existe responde
	 * {@code VENCIDA} (es lo que ve quien llego por el campo trampa) y no revela nada.
	 *
	 * <p>Si el intento todavia puede cambiar en Mercado Pago, lo busca por {@code external_reference}
	 * y lo procesa por el mismo camino que la notificacion, como el retorno del tramo A. Si la compra
	 * lleva mas de {@link #RELANZAR_DESPUES_DE} en PROVISIONANDO, relanza el alta (el proceso pudo
	 * morir despues del commit, §3.3).
	 *
	 * @throws IntentoDePagoNotFoundException si el pago en linea esta apagado (404)
	 */
	public EstadoDeCompraView ver(UUID referencia) {
		exigirHabilitada();
		Optional<IntentoDePago> leido = leer(referencia);
		if (leido.isEmpty()) {
			return new EstadoDeCompraView(referencia, EstadoPublicoDeCompra.VENCIDA, null);
		}
		IntentoDePago intento = leido.get();
		if (PagoService.puedeCambiarEnMercadoPago(intento)) {
			try {
				Optional<PagoInformado> pago = pasarela.buscarPorReferencia(referencia);
				if (pago.isPresent() && referencia.equals(pago.get().referenciaExterna())) {
					procesador.procesar(pago.get());
					intento = leer(referencia).orElse(intento);
				}
			} catch (RuntimeException falla) {
				log.warn("No se pudo consultar el pago en Mercado Pago al leer la compra: intento={} motivo={}",
						referencia, falla.getMessage());
			}
		}
		long intentoId = intento.getId();
		CompraDirecta compra = tx.execute(estado -> compras.findByIntentoId(intentoId)).orElseThrow();
		if (compra.getEstado() == EstadoDeCompra.PROVISIONANDO) {
			relanzarSiTrabada(compra, referencia);
		}
		return new EstadoDeCompraView(referencia, estadoPublico(intento, compra), compra.emailEnmascarado());
	}

	private void relanzarSiTrabada(CompraDirecta compra, UUID referencia) {
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Integer tomada = tx.execute(estado -> compras.marcarRelanzamiento(compra.getId(),
				ahora.minus(RELANZAR_DESPUES_DE), ahora));
		if (tomada != null && tomada == 1) {
			log.warn("Compra directa trabada en PROVISIONANDO, se relanza el alta: intento={}", referencia);
			// Fuera de toda transaccion: el listener de identity corre en el acto (fallbackExecution).
			eventos.publishEvent(new CompraDirectaPagada(referencia));
		}
	}

	static EstadoPublicoDeCompra estadoPublico(IntentoDePago intento, CompraDirecta compra) {
		return switch (compra.getEstado()) {
			case LISTA -> EstadoPublicoDeCompra.LISTA;
			case PROVISIONANDO -> EstadoPublicoDeCompra.PROVISIONANDO;
			case A_REVISAR -> EstadoPublicoDeCompra.A_REVISAR;
			// Cerrada sola por una devolucion: el comprador ve "Tu pago fue devuelto". Cerrada por la
			// plataforma (o con un segundo pago encima) sigue a revisar: AKINE le escribe.
			case CERRADA -> compra.getCausaRevision() == CausaDeRevision.DEVUELTO
					? EstadoPublicoDeCompra.DEVUELTA : EstadoPublicoDeCompra.A_REVISAR;
			case ESPERANDO_PAGO -> switch (intento.estadoEfectivo(Instant.now())) {
				case CREADO -> EstadoPublicoDeCompra.ESPERANDO_PAGO;
				case PENDIENTE -> EstadoPublicoDeCompra.PAGO_PENDIENTE;
				case RECHAZADO -> EstadoPublicoDeCompra.RECHAZADO;
				case VENCIDO -> EstadoPublicoDeCompra.VENCIDA;
				case APROBADO -> EstadoPublicoDeCompra.PROVISIONANDO;
				case A_REVISAR -> EstadoPublicoDeCompra.A_REVISAR;
				case DEVUELTO -> EstadoPublicoDeCompra.DEVUELTA;
			};
		};
	}

	private Optional<IntentoDePago> leer(UUID referencia) {
		return tx.execute(estado -> intentos.findCompraByReferencia(referencia));
	}

	private Optional<IntentoDePago> leerPorClave(String clave) {
		return tx.execute(estado -> intentos.findCompraByIdempotencyKey(clave));
	}

	private record Nueva(IntentoDePago intento, String planNombre, String email) {
	}

	private Nueva guardarNueva(Pedido pedido, String zona, String versionAceptada, String clave, String hash) {
		Plan plan = planes.requireOfrecido(pedido.planCode());
		Instant ahora = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Set<Adicional> adicionales = pedido.adicionales().isEmpty()
				? EnumSet.noneOf(Adicional.class) : EnumSet.copyOf(pedido.adicionales());
		Cotizacion cotizacion = cotizador.cotizar(plan.getCode(), EnumSet.copyOf(pedido.servicios()), adicionales,
				pedido.meses(), ahora);
		long sistema = cuentaDelSistema.accountId();
		IntentoDePago intento = intentos.saveAndFlush(IntentoDePago.paraCompra(plan.getCode(), pedido.servicios(),
				adicionales, pedido.meses(), cotizacion.mensualUsd(), cotizacion.porcentajeDescuento(),
				cotizacion.totalUsd(), cotizacion.arsPorUsd(), cotizacion.totalArs(), clave, hash, sistema, ahora));
		String email = pedido.email().strip().toLowerCase(Locale.ROOT);
		compras.saveAndFlush(new CompraDirecta(intento.getId(), limpio(pedido.nombre()), limpio(pedido.apellido()),
				email, limpio(pedido.telefono()), limpio(pedido.nombreCentro()), limpio(pedido.ciudad()), zona,
				versionAceptada));

		// Sin datos personales en la auditoria: sale en la consola de la plataforma.
		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("intentoId", intento.getReferencia().toString());
		detalles.put("plan", plan.getCode());
		detalles.put("meses", String.valueOf(pedido.meses()));
		detalles.put("total", intento.getTotal().toPlainString());
		detalles.put("moneda", intento.getMoneda());
		detalles.put("totalUsd", intento.getTotalUsd().toPlainString());
		detalles.put("arsPorUsd", intento.getArsPorUsd().toPlainString());
		auditTrail.record(new AuditEntry(null, null, sistema, AuditEvents.COMPRA_DIRECTA_CREADA,
				AuditEvents.ENTITY_INTENTO_DE_PAGO, intento.getId(), null, EstadoDeIntento.CREADO.name(),
				detalles, null, AuditEvents.correlationId(), ahora));
		return new Nueva(intento, plan.getName(), email);
	}

	private CompraIniciada pedirPreferencia(Nueva nueva) {
		IntentoDePago intento = nueva.intento();
		int meses = intento.getMeses();
		SolicitudDePreferencia solicitud = new SolicitudDePreferencia(intento.getReferencia(),
				"AKINE — " + nueva.planNombre() + " — " + meses + (meses == 1 ? " mes" : " meses"),
				intento.getTotal(), intento.getMoneda(), intento.getExpiraEn(), nueva.email(),
				RUTA_DE_RESULTADO + intento.getReferencia());
		PreferenciaCreada preferencia;
		try {
			preferencia = pasarela.crearPreferencia(solicitud);
		} catch (RuntimeException falla) {
			String detalle = falla instanceof PagoNoDisponibleException
					? falla.getMessage() : "Error inesperado al crear la preferencia";
			log.warn("No se pudo crear la preferencia de una compra directa: intento={} motivo={}",
					intento.getReferencia(), detalle);
			actualizar(intento, i -> i.sinPreferencia(detalle, Instant.now()));
			throw falla instanceof PagoNoDisponibleException noDisponible
					? noDisponible : new PagoNoDisponibleException(detalle, falla);
		}
		actualizar(intento, i -> i.preferenciaCreada(preferencia.preferenciaId(), preferencia.initPoint()));
		return new CompraIniciada(intento.getReferencia(), preferencia.initPoint());
	}

	private void actualizar(IntentoDePago leido, Consumer<IntentoDePago> cambio) {
		tx.executeWithoutResult(estado -> {
			IntentoDePago intento = intentos.findCompraByReferencia(leido.getReferencia()).orElseThrow();
			cambio.accept(intento);
			intentos.saveAndFlush(intento);
		});
	}

	/** Un reintento con la misma clave: la misma compra, si el pedido es el mismo. */
	private static CompraIniciada repetido(IntentoDePago intento, String hash, String clave) {
		if (!hash.equals(intento.getRequestHash())) {
			throw new IdempotencyKeyConflictException(clave);
		}
		if (intento.getInitPoint() != null) {
			return new CompraIniciada(intento.getReferencia(), intento.getInitPoint());
		}
		if (intento.getEstado() == EstadoDeIntento.RECHAZADO) {
			throw new PagoNoDisponibleException(intento.getDetalleEstadoMp() == null
					? "Mercado Pago no respondio" : intento.getDetalleEstadoMp());
		}
		throw new PagoNoDisponibleException("La compra se esta creando; reintenta en unos segundos");
	}

	/**
	 * SHA-256 del pedido entero, normalizado (correo en minusculas, textos sin espacios a los
	 * costados, servicios ordenados): la misma clave con otro pedido es 409 (§9.7).
	 */
	static String hashDe(Pedido p, String zona) {
		String canonico = String.join("\u001f",
				String.valueOf(p.planCode()), new TreeSet<>(p.servicios().stream().map(Enum::name).toList()).toString(),
				new TreeSet<>(p.adicionales().stream().map(Enum::name).toList()).toString(), String.valueOf(p.meses()),
				String.valueOf(limpio(p.nombre())), String.valueOf(limpio(p.apellido())),
				p.email() == null ? "" : p.email().strip().toLowerCase(Locale.ROOT), String.valueOf(limpio(p.telefono())),
				String.valueOf(limpio(p.nombreCentro())), String.valueOf(limpio(p.ciudad())), zona);
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(canonico.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 no disponible", e);
		}
	}

	/** Como el pedido de prueba: la version vigente o nada si el despliegue no exige terminos (tests). */
	private String exigirTerminos(Pedido pedido) {
		String vigente = terminos.version().orElse(null);
		if (vigente == null) {
			return null;
		}
		if (!Boolean.TRUE.equals(pedido.aceptaTerminos())) {
			throw new TerminosDelPedidoException("aceptaTerminos", "Aceptá los términos y condiciones para comprar");
		}
		if (pedido.versionTerminos() == null || !vigente.equals(pedido.versionTerminos().strip())) {
			throw new TerminosDelPedidoException("versionTerminos",
					"Los términos cambiaron (versión " + vigente + "). Volvé a leerlos y aceptá la versión actual");
		}
		return vigente;
	}

	private void exigirHabilitada() {
		if (!pasarela.habilitada()) {
			throw new IntentoDePagoNotFoundException("El pago en linea esta apagado en este despliegue");
		}
	}

	private static String limpio(String valor) {
		return valor == null || valor.isBlank() ? null : valor.strip();
	}
}
