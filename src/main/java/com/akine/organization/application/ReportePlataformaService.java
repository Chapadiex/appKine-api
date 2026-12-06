package com.akine.organization.application;

import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import com.akine.organization.domain.port.ReportePlataformaPort;
import com.akine.organization.domain.port.ReportePlataformaPort.Centro;
import com.akine.organization.domain.port.ReportePlataformaPort.Cobro;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reporte de la plataforma en un solo tablero (01/12/2026): indicadores del momento, la serie por
 * mes (cobrado, vencido sin renovar, altas, bajas, cambios de plan), los centros por tipo, el embudo
 * de las pruebas gratis, los vencimientos próximos y los cargos pendientes.
 *
 * <p><b>Filtros.</b> Plan, servicio e IA recortan los centros y todo lo que cuelga de ellos (cobros,
 * transiciones, cambios, cargos). El rango de meses recorta las series y el embudo; las fotos del
 * momento (por tipo, vencimientos, cargos pendientes) son de hoy.
 *
 * <p><b>Vencido</b> es el período pagado que terminó sin otro cobro que lo continúe, valuado al
 * precio mensual vigente de lo que el centro tiene contratado hoy: lo que dejó de entrar, no una
 * deuda.
 */
@Service
public class ReportePlataformaService {

	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Cordoba");
	private static final List<String> ORDEN_DE_PLANES = List.of("BASE", "CRECIMIENTO", "RED");

	private final ReportePlataformaPort datos;
	private final ContratacionService contratacion;
	private final PrecioRepositoryPort precios;

	public ReportePlataformaService(ReportePlataformaPort datos, ContratacionService contratacion,
			PrecioRepositoryPort precios) {
		this.datos = datos;
		this.contratacion = contratacion;
		this.precios = precios;
	}

	public record Filtro(YearMonth desde, YearMonth hasta, String plan, Servicio servicio, Boolean ia) {
	}

	public record Indicadores(BigDecimal ingresoMensualUsd, long centrosActivos, long centrosEnPrueba,
			long centrosPorVencer30, BigDecimal porVencer30Usd) {
	}

	public record Mes(String mes, BigDecimal cobradoUsd, BigDecimal cobradoArs, BigDecimal vencidoUsd,
			long vencidos, long altas, long bajas, long subidas, long bajadas) {
	}

	public record Cantidad(String clave, long cantidad) {
	}

	public record Embudo(long pedidos, long aprobados, long enPrueba, long convertidos) {
	}

	public record Tramo(int dias, long centros, BigDecimal usd) {
	}

	public record Cargos(long cantidad, BigDecimal usd, long masDe30Dias) {
	}

	public record Reporte(Indicadores indicadores, List<Mes> meses, List<Cantidad> porPlan,
			List<Cantidad> porEstado, List<Cantidad> porServicio, List<Cantidad> porIa, Embudo embudo,
			List<Tramo> vencimientos, Cargos cargosPendientes) {
	}

	@Transactional(readOnly = true)
	public Reporte generar(Filtro filtro) {
		Instant ahora = Instant.now();
		YearMonth hasta = filtro.hasta() != null ? filtro.hasta() : YearMonth.now(ZONA);
		YearMonth desde = filtro.desde() != null ? filtro.desde() : hasta.minusMonths(11);
		if (desde.isAfter(hasta)) {
			YearMonth tmp = desde;
			desde = hasta;
			hasta = tmp;
		}

		List<Centro> todos = datos.centros();
		List<Long> ids = todos.stream().map(Centro::id).toList();
		Map<Long, Set<Servicio>> servicios = contratacion.serviciosDe(ids);
		Set<Long> conIa = contratacion.conIa(ids);
		Set<Long> conIaPropia = contratacion.conIaPropia(ids);
		List<Centro> centros = todos.stream()
				.filter(c -> filtro.plan() == null || filtro.plan().equals(c.planCode()))
				.filter(c -> filtro.servicio() == null
						|| servicios.getOrDefault(c.id(), Set.of()).contains(filtro.servicio()))
				.filter(c -> filtro.ia() == null || filtro.ia() == conIa.contains(c.id()))
				.toList();
		Set<Long> elegidos = centros.stream().map(Centro::id).collect(Collectors.toSet());

		List<Precio> vigentes = precios.preciosVigentes(ahora);
		Function<Long, BigDecimal> mensual = id -> mensualUsd(vigentes,
				todos.stream().filter(c -> c.id() == id).findFirst().map(Centro::planCode).orElse(null),
				servicios.getOrDefault(id, Set.of()),
				!conIa.contains(id) ? null : conIaPropia.contains(id) ? Adicional.IA_PROPIA : Adicional.IA);

		// --- Indicadores del momento -------------------------------------------------------
		List<Centro> activos = centros.stream()
				.filter(c -> "ACTIVA".equals(c.estado()) && (c.pagadoHasta() == null || c.pagadoHasta().isAfter(ahora)))
				.toList();
		BigDecimal ingresoMensual = suma(activos.stream().map(c -> mensual.apply(c.id())).toList());
		long enPrueba = centros.stream().filter(c -> "PRUEBA".equals(c.estado())).count();

		// --- Vencimientos próximos ---------------------------------------------------------
		List<Tramo> vencimientos = new ArrayList<>();
		for (int dias : List.of(30, 60, 90)) {
			Instant limite = ahora.plus(Duration.ofDays(dias));
			List<Centro> vencen = activos.stream()
					.filter(c -> c.pagadoHasta() != null && !c.pagadoHasta().isAfter(limite))
					.toList();
			vencimientos.add(new Tramo(dias, vencen.size(), suma(vencen.stream().map(c -> mensual.apply(c.id())).toList())));
		}

		// --- Serie por mes -----------------------------------------------------------------
		Map<YearMonth, MesEnCurso> porMes = new LinkedHashMap<>();
		for (YearMonth m = desde; !m.isAfter(hasta); m = m.plusMonths(1)) {
			porMes.put(m, new MesEnCurso());
		}
		List<Cobro> cobros = datos.cobros().stream().filter(c -> elegidos.contains(c.organizationId())).toList();
		for (Cobro cobro : cobros) {
			MesEnCurso mes = porMes.get(YearMonth.from(cobro.registradoEn().atZone(ZONA)));
			if (mes != null) {
				mes.cobradoUsd = mes.cobradoUsd.add(cero(cobro.totalUsd()));
				if ("MERCADO_PAGO".equals(cobro.origen())) {
					mes.cobradoArs = mes.cobradoArs.add(cero(cobro.totalArs()));
				}
			}
		}
		Set<String> continuados = cobros.stream()
				.map(c -> c.organizationId() + "@" + c.periodoDesde())
				.collect(Collectors.toCollection(HashSet::new));
		for (Cobro cobro : cobros) {
			boolean renovado = continuados.contains(cobro.organizationId() + "@" + cobro.periodoHasta());
			if (renovado || cobro.periodoHasta().isAfter(ahora)) {
				continue;
			}
			MesEnCurso mes = porMes.get(YearMonth.from(cobro.periodoHasta().atZone(ZONA)));
			if (mes != null) {
				mes.vencidos++;
				mes.vencidoUsd = mes.vencidoUsd.add(mensual.apply(cobro.organizationId()));
			}
		}
		for (Centro centro : centros) {
			MesEnCurso mes = centro.creadoEn() == null ? null : porMes.get(YearMonth.from(centro.creadoEn().atZone(ZONA)));
			if (mes != null) {
				mes.altas++;
			}
		}
		long convertidos = 0;
		YearMonth d = desde;
		YearMonth h = hasta;
		for (var t : datos.transiciones()) {
			if (!elegidos.contains(t.organizationId()) || t.cuando() == null) {
				continue;
			}
			YearMonth m = YearMonth.from(t.cuando().atZone(ZONA));
			MesEnCurso mes = porMes.get(m);
			if (mes != null && !Objects.equals(t.desde(), t.hacia())
					&& ("SUSPENDIDA".equals(t.hacia()) || "CANCELADA".equals(t.hacia()))) {
				mes.bajas++;
			}
			if ("PRUEBA".equals(t.desde()) && "ACTIVA".equals(t.hacia()) && !m.isBefore(d) && !m.isAfter(h)) {
				convertidos++;
			}
		}
		for (var cambio : datos.cambiosDePlan()) {
			if (!elegidos.contains(cambio.organizationId()) || !"APROBADO".equals(cambio.estado())) {
				continue;
			}
			MesEnCurso mes = porMes.get(YearMonth.from(cambio.pedidoEn().atZone(ZONA)));
			if (mes == null) {
				continue;
			}
			int antes = ORDEN_DE_PLANES.indexOf(cambio.planAnterior());
			int despues = ORDEN_DE_PLANES.indexOf(cambio.planNuevo());
			if (despues > antes) {
				mes.subidas++;
			} else if (despues < antes) {
				mes.bajadas++;
			}
		}
		List<Mes> meses = porMes.entrySet().stream()
				.map(e -> new Mes(e.getKey().toString(), e.getValue().cobradoUsd, e.getValue().cobradoArs,
						e.getValue().vencidoUsd, e.getValue().vencidos, e.getValue().altas, e.getValue().bajas,
						e.getValue().subidas, e.getValue().bajadas))
				.toList();

		// --- Centros por tipo (foto de hoy) ------------------------------------------------
		List<Cantidad> porPlan = contar(centros, Centro::planCode, ORDEN_DE_PLANES);
		List<Cantidad> porEstado = contar(centros, Centro::estado, List.of("PRUEBA", "ACTIVA", "SUSPENDIDA", "CANCELADA"));
		List<Cantidad> porServicio = contar(centros,
				c -> CombinacionDeServicios.de(servicios.getOrDefault(c.id(), Set.of())).name(),
				List.of("KINESIOLOGIA", "ACTIVIDADES", "AMBOS"));
		List<Cantidad> porIa = contar(centros,
				c -> !conIa.contains(c.id()) ? "SIN_IA" : conIaPropia.contains(c.id()) ? "CON_IA_PROPIA" : "CON_IA",
				List.of("CON_IA", "CON_IA_PROPIA", "SIN_IA"));

		// --- Embudo de pruebas gratis (los pedidos no tienen plan: solo el rango los recorta) ---
		var pedidos = datos.pedidosDePrueba().stream()
				.filter(p -> p.recibidoEn() != null)
				.filter(p -> {
					YearMonth m = YearMonth.from(p.recibidoEn().atZone(ZONA));
					return !m.isBefore(d) && !m.isAfter(h);
				})
				.toList();
		Embudo embudo = new Embudo(pedidos.size(),
				pedidos.stream().filter(p -> "APROBADA".equals(p.estado())).count(), enPrueba, convertidos);

		// --- Cargos pendientes -------------------------------------------------------------
		var pendientes = datos.cargos().stream()
				.filter(c -> elegidos.contains(c.organizationId()) && "PENDIENTE".equals(c.estado()))
				.toList();
		Instant hace30 = ahora.minus(Duration.ofDays(30));
		Cargos cargos = new Cargos(pendientes.size(), suma(pendientes.stream().map(c -> c.importe()).toList()),
				pendientes.stream().filter(c -> c.creadoEn().isBefore(hace30)).count());

		Indicadores indicadores = new Indicadores(ingresoMensual, activos.size(), enPrueba,
				vencimientos.get(0).centros(), vencimientos.get(0).usd());
		return new Reporte(indicadores, meses, porPlan, porEstado, porServicio, porIa, embudo, vencimientos, cargos);
	}

	/** Precio mensual en dólares de lo contratado; cero si falta algún precio. */
	static BigDecimal mensualUsd(List<Precio> vigentes, String plan, Set<Servicio> servicios, Adicional ia) {
		if (plan == null || servicios.isEmpty()) {
			return BigDecimal.ZERO;
		}
		CombinacionDeServicios combinacion = CombinacionDeServicios.de(servicios);
		BigDecimal base = vigentes.stream()
				.filter(p -> p.concepto() == ConceptoDePrecio.PLAN && plan.equals(p.codigo())
						&& p.servicios() == combinacion)
				.map(Precio::montoMensual).findFirst().orElse(BigDecimal.ZERO);
		BigDecimal adicional = ia == null ? BigDecimal.ZERO : vigentes.stream()
				.filter(p -> p.concepto() == ConceptoDePrecio.ADICIONAL && ia.name().equals(p.codigo()))
				.map(Precio::montoMensual).findFirst().orElse(BigDecimal.ZERO);
		return base.add(adicional);
	}

	private static List<Cantidad> contar(List<Centro> centros, Function<Centro, String> clave, List<String> orden) {
		Map<String, Long> cuenta = centros.stream()
				.collect(Collectors.groupingBy(c -> Objects.requireNonNullElse(clave.apply(c), "OTRO"),
						LinkedHashMap::new, Collectors.counting()));
		List<Cantidad> resultado = new ArrayList<>();
		for (String k : orden) {
			resultado.add(new Cantidad(k, cuenta.getOrDefault(k, 0L)));
		}
		cuenta.forEach((k, v) -> {
			if (!orden.contains(k)) {
				resultado.add(new Cantidad(k, v));
			}
		});
		return resultado;
	}

	private static BigDecimal suma(List<BigDecimal> valores) {
		return valores.stream().map(ReportePlataformaService::cero).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	private static BigDecimal cero(BigDecimal valor) {
		return valor == null ? BigDecimal.ZERO : valor;
	}

	private static final class MesEnCurso {
		BigDecimal cobradoUsd = BigDecimal.ZERO;
		BigDecimal cobradoArs = BigDecimal.ZERO;
		BigDecimal vencidoUsd = BigDecimal.ZERO;
		long vencidos;
		long altas;
		long bajas;
		long subidas;
		long bajadas;
	}
}
