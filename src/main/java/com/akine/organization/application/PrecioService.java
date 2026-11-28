package com.akine.organization.application;

import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Plan;
import com.akine.organization.domain.Precio;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Precios y descuentos de la suscripcion (27/11/2026, docs/diseno/AKINE-pago-mercadopago.md §4).
 *
 * <p>La plataforma carga una <b>tanda completa</b> (todos los precios y todos los escalones) con un
 * mismo {@code vigenteDesde}; nunca se edita una fila. Lo vigente es lo del mayor
 * {@code vigenteDesde <= instante}. Funciona con o sin el pago en linea.
 */
@Service
public class PrecioService {

	/**
	 * Tope de un precio mensual: tres lineas (plan, segundo servicio, IA) por 12 meses tienen que
	 * entrar en el {@code NUMERIC(12,2)} del total del intento y del cobro.
	 */
	static final BigDecimal MONTO_MAXIMO = new BigDecimal("277777777.77");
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

	/** Precios y escalones vigentes en {@code instante}; listas vacias si todavia no se cargo nada. */
	@Transactional(readOnly = true)
	public PreciosVigentes vigentes(Instant instante) {
		return new PreciosVigentes(precios.preciosVigentes(instante), precios.escalonesVigentes(instante));
	}

	/**
	 * Carga una tanda completa. Sin escalones, la tanda deja un escalon de 2 meses al 0 %: sin una
	 * fila nueva seguirian vigentes los descuentos de la tanda anterior.
	 *
	 * @throws IllegalArgumentException si algun dato es invalido (400)
	 */
	@Transactional
	public PreciosVigentes cargar(CargaDePrecios carga, long actorAccountId) {
		Instant ahora = Instant.now();
		Instant desde = (carga.vigenteDesde() != null ? carga.vigenteDesde() : ahora)
				.truncatedTo(ChronoUnit.MICROS);
		if (desde.isBefore(ahora.minus(1, ChronoUnit.MINUTES))) {
			throw new IllegalArgumentException(
					"La vigencia no puede ser anterior a ahora: un precio retroactivo cambiaria cotizaciones pasadas");
		}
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
		auditTrail.record(new AuditEntry(
				null, null, actorAccountId, AuditEvents.PRECIOS_CAMBIADOS, AuditEvents.ENTITY_PRECIO, null,
				null, desde.toString(), detalles, null, AuditEvents.correlationId(), Instant.now()));
		return new PreciosVigentes(nuevosPrecios, nuevosEscalones);
	}

	/** Todas las tandas cargadas, la mas nueva primero. */
	@Transactional(readOnly = true)
	public List<PreciosVigentes> historial() {
		Map<Instant, List<Precio>> preciosPorTanda = new TreeMap<>(java.util.Comparator.reverseOrder());
		Map<Instant, List<DescuentoPorMeses>> escalonesPorTanda = new TreeMap<>(java.util.Comparator.reverseOrder());
		for (Precio p : precios.historialDePrecios()) {
			preciosPorTanda.computeIfAbsent(p.vigenteDesde(), k -> new ArrayList<>()).add(p);
		}
		for (DescuentoPorMeses e : precios.historialDeEscalones()) {
			escalonesPorTanda.computeIfAbsent(e.vigenteDesde(), k -> new ArrayList<>()).add(e);
		}
		Set<Instant> instantes = new HashSet<>(preciosPorTanda.keySet());
		instantes.addAll(escalonesPorTanda.keySet());
		return instantes.stream()
				.sorted(java.util.Comparator.reverseOrder())
				.map(i -> new PreciosVigentes(
						preciosPorTanda.getOrDefault(i, List.of()), escalonesPorTanda.getOrDefault(i, List.of())))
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
			validarCodigo(p.concepto(), codigo);
			BigDecimal monto = p.montoMensual();
			if (monto == null || monto.signum() <= 0 || monto.compareTo(MONTO_MAXIMO) > 0
					|| monto.stripTrailingZeros().scale() > 2) {
				throw new IllegalArgumentException("El precio de " + p.concepto()
						+ (codigo == null ? "" : " " + codigo) + " tiene que ser mayor a cero y hasta "
						+ MONTO_MAXIMO.toPlainString() + ", con hasta dos decimales");
			}
			if (!vistos.add(p.concepto() + "|" + codigo)) {
				throw new IllegalArgumentException("El precio de " + p.concepto()
						+ (codigo == null ? "" : " " + codigo) + " esta repetido");
			}
			salida.add(new Precio(p.concepto(), codigo, monto.setScale(2), desde));
		}
		return salida;
	}

	/** La tanda lleva exactamente un precio por cada plan ofrecido, el segundo servicio y la IA. */
	private void exigirTandaCompleta(List<Precio> cargados) {
		Set<String> esperados = new HashSet<>();
		for (Plan plan : planes.findAllByActiveTrueOrderByCodeAsc()) {
			if (plan.isOfrecido()) {
				esperados.add(ConceptoDePrecio.PLAN + "|" + plan.getCode());
			}
		}
		esperados.add(ConceptoDePrecio.SEGUNDO_SERVICIO + "|null");
		esperados.add(ConceptoDePrecio.ADICIONAL + "|" + Adicional.IA.name());
		Set<String> recibidos = new HashSet<>();
		for (Precio p : cargados) {
			recibidos.add(p.concepto() + "|" + p.codigo());
		}
		Set<String> faltan = new java.util.TreeSet<>(esperados);
		faltan.removeAll(recibidos);
		Set<String> sobran = new java.util.TreeSet<>(recibidos);
		sobran.removeAll(esperados);
		if (!faltan.isEmpty() || !sobran.isEmpty()) {
			throw new IllegalArgumentException("La tanda tiene que traer un precio por cada plan ofrecido, el "
					+ "segundo servicio y la IA. Faltan: " + faltan + ". Sobran: " + sobran);
		}
	}

	private static void validarCodigo(ConceptoDePrecio concepto, String codigo) {
		switch (concepto) {
			case SEGUNDO_SERVICIO -> {
				if (codigo != null) {
					throw new IllegalArgumentException("El segundo servicio no lleva codigo");
				}
			}
			case PLAN -> {
				if (codigo == null) {
					throw new IllegalArgumentException("El precio de un plan necesita el codigo del plan");
				}
			}
			case ADICIONAL -> {
				if (codigo == null || java.util.Arrays.stream(Adicional.values())
						.noneMatch(a -> a.name().equals(codigo))) {
					throw new IllegalArgumentException("Adicional desconocido: " + codigo);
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

		public record PrecioNuevo(ConceptoDePrecio concepto, String codigo, BigDecimal montoMensual) {
		}

		public record EscalonNuevo(int mesesDesde, BigDecimal porcentaje) {
		}
	}

	/** Precios y escalones de un instante (o de una tanda del historial). */
	public record PreciosVigentes(List<Precio> precios, List<DescuentoPorMeses> escalones) {

		public PreciosVigentes {
			precios = List.copyOf(Objects.requireNonNull(precios));
			escalones = List.copyOf(Objects.requireNonNull(escalones));
		}
	}
}
