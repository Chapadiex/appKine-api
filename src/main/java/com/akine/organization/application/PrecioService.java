package com.akine.organization.application;

import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Plan;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.port.PlanRepositoryPort;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Precios y descuentos de la suscripcion (28/11/2026, docs/diseno/AKINE-pago-mercadopago.md §16).
 *
 * <p>Los precios estan en dolares: uno por plan y combinacion de servicios, mas el adicional de IA,
 * igual en todos los planes. La plataforma carga una <b>tanda completa</b> (todos los precios y
 * todos los escalones) con un mismo {@code vigenteDesde}; nunca se edita una fila. Lo vigente es lo
 * del mayor {@code vigenteDesde <= instante}. El tipo de cambio se carga aparte
 * ({@link TipoDeCambioService}). Funciona con o sin el pago en linea.
 */
@Service
public class PrecioService {

	/**
	 * Tope de un precio mensual, en dolares: plan e IA por 12 meses al tipo de cambio maximo
	 * ({@link TipoDeCambioService#ARS_POR_USD_MAXIMO}) tienen que entrar en el {@code NUMERIC(12,2)}
	 * del total en pesos del intento y del cobro: (4000 + 4000) x 12 x 100000 = 9.600.000.000.
	 */
	static final BigDecimal MONTO_MAXIMO = new BigDecimal("4000.00");
	private static final BigDecimal PORCENTAJE_MAXIMO = BigDecimal.valueOf(50);

	private final PrecioRepositoryPort precios;
	private final CotizadorDeSuscripcion cotizador;
	private final ContratacionService contratacion;
	private final AuditTrail auditTrail;

	private final PlanRepositoryPort planes;

	public PrecioService(PrecioRepositoryPort precios, PlanRepositoryPort planes, CotizadorDeSuscripcion cotizador,
			ContratacionService contratacion, AuditTrail auditTrail) {
		this.precios = precios;
		this.planes = planes;
		this.cotizador = cotizador;
		this.contratacion = contratacion;
		this.auditTrail = auditTrail;
	}

	/**
	 * Precios, escalones y tipo de cambio vigentes en {@code instante}; listas vacias y tipo de
	 * cambio nulo si todavia no se cargo nada.
	 */
	@Transactional(readOnly = true)
	public PreciosVigentes vigentes(Instant instante) {
		return new PreciosVigentes(precios.preciosVigentes(instante), precios.escalonesVigentes(instante),
				precios.tipoDeCambioVigente(instante).orElse(null));
	}

	/**
	 * Carga una tanda completa. Sin escalones, la tanda deja un escalon de 2 meses al 0 %: sin una
	 * fila nueva seguirian vigentes los descuentos de la tanda anterior.
	 *
	 * @throws IllegalArgumentException si algun dato es invalido (400)
	 */
	@Transactional
	public PreciosVigentes cargar(CargaDePrecios carga, long actorAccountId) {
		Instant desde = vigenciaNoRetroactiva(carga.vigenteDesde(), "un precio retroactivo");
		List<Precio> nuevosPrecios = validarPrecios(carga.precios(), desde);
		exigirTandaCompleta(nuevosPrecios);
		List<DescuentoPorMeses> nuevosEscalones = validarEscalones(carga.escalones(), desde);

		// Una sola tanda a la vez, y una vigencia no se comparte con otra tanda.
		precios.bloquearCargas();
		if (precios.existeVigenteDesde(desde)) {
			throw new IllegalArgumentException("Ya hay una tanda de precios con esa vigencia: elegi otro instante");
		}
		precios.insertarTanda(nuevosPrecios, nuevosEscalones, actorAccountId);

		Map<String, String> detalles = new LinkedHashMap<>();
		detalles.put("vigenteDesde", desde.toString());
		detalles.put("precios", String.valueOf(nuevosPrecios.size()));
		detalles.put("escalones", String.valueOf(nuevosEscalones.size()));
		detalles.put("moneda", "USD");
		auditTrail.record(new AuditEntry(
				null, null, actorAccountId, AuditEvents.PRECIOS_CAMBIADOS, AuditEvents.ENTITY_PRECIO, null,
				null, desde.toString(), detalles, null, AuditEvents.correlationId(), Instant.now()));
		return new PreciosVigentes(nuevosPrecios, nuevosEscalones, null);
	}

	/**
	 * La vigencia pedida (ahora si es nula), a microsegundos. Mas de un minuto en el pasado es 400:
	 * cambiaria cotizaciones ya hechas.
	 */
	static Instant vigenciaNoRetroactiva(Instant pedida, String que) {
		Instant ahora = Instant.now();
		Instant desde = (pedida != null ? pedida : ahora).truncatedTo(ChronoUnit.MICROS);
		if (desde.isBefore(ahora.minus(1, ChronoUnit.MINUTES))) {
			throw new IllegalArgumentException(
					"La vigencia no puede ser anterior a ahora: " + que + " cambiaria cotizaciones pasadas");
		}
		return desde;
	}

	/** Todas las tandas cargadas, la mas nueva primero. Sin tipo de cambio: tiene su historial. */
	@Transactional(readOnly = true)
	public List<PreciosVigentes> historial() {
		Map<Instant, List<Precio>> preciosPorTanda = new TreeMap<>(Comparator.reverseOrder());
		Map<Instant, List<DescuentoPorMeses>> escalonesPorTanda = new TreeMap<>(Comparator.reverseOrder());
		for (Precio p : precios.historialDePrecios()) {
			preciosPorTanda.computeIfAbsent(p.vigenteDesde(), k -> new ArrayList<>()).add(p);
		}
		for (DescuentoPorMeses e : precios.historialDeEscalones()) {
			escalonesPorTanda.computeIfAbsent(e.vigenteDesde(), k -> new ArrayList<>()).add(e);
		}
		Set<Instant> instantes = new HashSet<>(preciosPorTanda.keySet());
		instantes.addAll(escalonesPorTanda.keySet());
		return instantes.stream()
				.sorted(Comparator.reverseOrder())
				.map(i -> new PreciosVigentes(
						preciosPorTanda.getOrDefault(i, List.of()), escalonesPorTanda.getOrDefault(i, List.of()), null))
				.toList();
	}

	/** Cotiza lo que el centro tiene contratado hoy por {@code meses} meses. */
	@Transactional(readOnly = true)
	public Cotizacion cotizarContratacion(long organizationId, int meses) {
		ContratacionView vista = contratacion.ver(organizationId);
		return cotizador.cotizar(vista.planCode(), vista.servicios(), vista.adicionales(), meses, Instant.now());
	}

	private static List<Precio> validarPrecios(List<CargaDePrecios.PrecioNuevo> entrada, Instant desde) {
		if (entrada == null || entrada.isEmpty()) {
			throw new IllegalArgumentException("Falta cargar los precios");
		}
		Set<String> vistos = new HashSet<>();
		List<Precio> salida = new ArrayList<>();
		for (CargaDePrecios.PrecioNuevo p : entrada) {
			if (p.concepto() == null) {
				throw new IllegalArgumentException("Falta el concepto de un precio");
			}
			String codigo = p.codigo() == null || p.codigo().isBlank() ? null : p.codigo().strip();
			validarCodigo(p.concepto(), codigo, p.servicios());
			String nombre = clave(p.concepto(), codigo, p.servicios());
			BigDecimal monto = p.montoMensual();
			if (monto == null || monto.signum() <= 0 || monto.compareTo(MONTO_MAXIMO) > 0
					|| monto.stripTrailingZeros().scale() > 2) {
				throw new IllegalArgumentException("El precio de " + nombre + " tiene que ser mayor a cero y hasta US$ "
						+ MONTO_MAXIMO.toPlainString() + ", con hasta dos decimales");
			}
			if (!vistos.add(nombre)) {
				throw new IllegalArgumentException("El precio de " + nombre + " esta repetido");
			}
			salida.add(new Precio(p.concepto(), codigo, p.servicios(), monto.setScale(2), desde));
		}
		return salida;
	}

	private static String clave(ConceptoDePrecio concepto, String codigo, CombinacionDeServicios servicios) {
		return concepto + " " + codigo + (servicios == null ? "" : " " + servicios);
	}

	/**
	 * Hay precio vigente para cada plan ofrecido y cada combinacion de servicios, y para la IA: lo
	 * que la landing necesita para vender cualquier combinacion (pagoEnLinea de la consulta publica).
	 */
	@Transactional(readOnly = true)
	public boolean completos(List<Precio> vigentes) {
		return claves(vigentes).containsAll(esperados());
	}

	private Set<String> esperados() {
		Set<String> esperados = new HashSet<>();
		for (Plan plan : planes.findAllByActiveTrueOrderByCodeAsc()) {
			if (plan.isOfrecido()) {
				for (CombinacionDeServicios c : CombinacionDeServicios.values()) {
					esperados.add(clave(ConceptoDePrecio.PLAN, plan.getCode(), c));
				}
			}
		}
		esperados.add(clave(ConceptoDePrecio.ADICIONAL, Adicional.IA.name(), null));
		return esperados;
	}

	/**
	 * Precios que la tanda puede traer o no (06/12/2026): la IA con key propia. Los vigentes son por
	 * clave, asi que una tanda sin ella deja vigente el ultimo cargado (V82 siembra el primero).
	 */
	private static Set<String> opcionales() {
		return Set.of(clave(ConceptoDePrecio.ADICIONAL, Adicional.IA_PROPIA.name(), null));
	}

	private static Set<String> claves(List<Precio> precios) {
		Set<String> claves = new HashSet<>();
		for (Precio p : precios) {
			claves.add(clave(p.concepto(), p.codigo(), p.servicios()));
		}
		return claves;
	}

	/**
	 * La tanda lleva exactamente un precio por cada plan ofrecido y cada combinacion de servicios,
	 * y el de la IA.
	 */
	private void exigirTandaCompleta(List<Precio> cargados) {
		Set<String> esperados = esperados();
		Set<String> recibidos = claves(cargados);
		Set<String> faltan = new TreeSet<>(esperados);
		faltan.removeAll(recibidos);
		Set<String> sobran = new TreeSet<>(recibidos);
		sobran.removeAll(esperados);
		sobran.removeAll(opcionales());
		if (!faltan.isEmpty() || !sobran.isEmpty()) {
			throw new IllegalArgumentException("La tanda tiene que traer un precio por cada plan ofrecido y cada "
					+ "combinacion de servicios, y el de la IA. Faltan: " + faltan + ". Sobran: " + sobran);
		}
	}

	private static void validarCodigo(ConceptoDePrecio concepto, String codigo, CombinacionDeServicios servicios) {
		switch (concepto) {
			case PLAN -> {
				if (codigo == null) {
					throw new IllegalArgumentException("El precio de un plan necesita el codigo del plan");
				}
				if (servicios == null) {
					throw new IllegalArgumentException("El precio del plan " + codigo
							+ " necesita la combinacion de servicios (ACTIVIDADES, KINESIOLOGIA o AMBOS)");
				}
			}
			case ADICIONAL -> {
				if (codigo == null || Arrays.stream(Adicional.values()).noneMatch(a -> a.name().equals(codigo))) {
					throw new IllegalArgumentException("Adicional desconocido: " + codigo);
				}
				if (servicios != null) {
					throw new IllegalArgumentException("El adicional " + codigo
							+ " no lleva servicios: cuesta lo mismo en todos los planes");
				}
			}
		}
	}

	private static List<DescuentoPorMeses> validarEscalones(List<CargaDePrecios.EscalonNuevo> entrada,
			Instant desde) {
		if (entrada == null || entrada.isEmpty()) {
			return List.of(new DescuentoPorMeses(2, BigDecimal.ZERO.setScale(2), desde));
		}
		Set<Integer> vistos = new HashSet<>();
		List<DescuentoPorMeses> salida = new ArrayList<>();
		for (CargaDePrecios.EscalonNuevo e : entrada) {
			BigDecimal porcentaje = e.porcentaje();
			if (e.mesesDesde() < 2 || e.mesesDesde() > 12) {
				throw new IllegalArgumentException("Un escalon arranca entre 2 y 12 meses");
			}
			if (porcentaje == null || porcentaje.signum() < 0 || porcentaje.compareTo(PORCENTAJE_MAXIMO) > 0
					|| porcentaje.stripTrailingZeros().scale() > 2) {
				throw new IllegalArgumentException("El descuento va de 0 a 50 %, con hasta dos decimales");
			}
			if (!vistos.add(e.mesesDesde())) {
				throw new IllegalArgumentException("El escalon de " + e.mesesDesde() + " meses esta repetido");
			}
			salida.add(new DescuentoPorMeses(e.mesesDesde(), porcentaje.setScale(2), desde));
		}
		return salida;
	}

	/** Lo que carga la plataforma. {@code vigenteDesde} {@code null} = ahora. */
	public record CargaDePrecios(List<PrecioNuevo> precios, List<EscalonNuevo> escalones, Instant vigenteDesde) {

		/** Un precio en dolares; {@code servicios} solo en {@code PLAN}. */
		public record PrecioNuevo(ConceptoDePrecio concepto, String codigo, CombinacionDeServicios servicios,
				BigDecimal montoMensual) {
		}

		public record EscalonNuevo(int mesesDesde, BigDecimal porcentaje) {
		}
	}

	/**
	 * Precios y escalones de un instante (o de una tanda del historial).
	 *
	 * @param tipoDeCambio el vigente en ese instante; {@code null} si no hay o en una tanda del historial
	 */
	public record PreciosVigentes(List<Precio> precios, List<DescuentoPorMeses> escalones, TipoDeCambio tipoDeCambio) {

		public PreciosVigentes {
			precios = List.copyOf(Objects.requireNonNull(precios));
			escalones = List.copyOf(Objects.requireNonNull(escalones));
		}
	}
}
