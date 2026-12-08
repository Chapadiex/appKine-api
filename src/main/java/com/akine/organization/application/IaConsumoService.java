package com.akine.organization.application;

import com.akine.organization.domain.exception.IaNoIncluidaException;
import com.akine.organization.domain.port.ContratacionRepositoryPort;
import com.akine.organization.domain.port.IaConsumoRepositoryPort;
import com.akine.organization.domain.port.IaConsumoRepositoryPort.FilaMensual;
import com.akine.organization.domain.port.IaConsumoRepositoryPort.Total;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.domain.port.IaCupoRepositoryPort;
import com.akine.organization.domain.port.IaCupoRepositoryPort.Tramo;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.IaCupoAgotadoException;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cupo mensual y consumo de la IA de cada centro (docs/diseno/AKINE-ia-consumo-y-cupo.md).
 *
 * <p>El cupo (USD por mes) existe solo con IA integrada: lo fija el administrador de plataforma por centro (sin
 * valor propio rige {@code akine.ia.cupo-mensual-usd-por-defecto}) y su historia no se borra. Al llegar el consumo
 * estimado del mes al cupo, {@link #exigirDisponible} corta toda llamada a Claude del centro hasta el mes
 * siguiente. Con IA propia no hay cupo: el centro paga directo a Anthropic y solo se le muestra su estimado.
 * Meses y dias son UTC, igual que los buckets de Anthropic.
 */
@Service
public class IaConsumoService {

	/** El consumo de un mes. Con IA propia, {@code cupoUsd} y todo lo que depende de el son {@code null}. */
	public record ConsumoDelMes(YearMonth mes, long consultas, BigDecimal costoEstimadoUsd, boolean modelosSinPrecio,
			BigDecimal costoOficialUsd, BigDecimal cupoUsd, Instant cupoVigenteDesde, BigDecimal porcentajeDelCupo,
			boolean superoAviso, boolean agotado, Long consultasRestantesEstimadas, LocalDate fechaEstimadaDeAgotamiento) {
	}

	public record ModeloDelMes(String modelo, long consultas, BigDecimal costoEstimadoUsd) {
	}

	/** Un mes del historial de un centro. */
	public record MesDelHistorial(YearMonth mes, long consultas, BigDecimal costoEstimadoUsd,
			BigDecimal costoOficialUsd, BigDecimal cupoUsd, BigDecimal porcentajeDelCupo, List<ModeloDelMes> modelos) {
	}

	public record PaginaDeHistorial(List<MesDelHistorial> meses, int page, int size, long total) {
	}

	public enum EstadoDeCliente { ACTIVO, CERCA_DEL_CUPO, CUPO_AGOTADO, FALTA_LA_CLAVE }

	public record ClienteDelMes(long organizationId, String nombre, EstadoDeCliente estado, long consultas,
			BigDecimal costoEstimadoUsd, BigDecimal costoOficialUsd, BigDecimal cupoUsd, BigDecimal porcentajeDelCupo) {
	}

	public record PantallaDeConsumo(YearMonth mes, List<ClienteDelMes> clientes, long consultas,
			BigDecimal costoEstimadoUsd, BigDecimal costoOficialUsd, BigDecimal cupoUsd) {
	}

	private static final BigDecimal CIEN = BigDecimal.valueOf(100);

	private final IaConsumoRepositoryPort consumo;
	private final IaCupoRepositoryPort cupos;
	private final ContratacionRepositoryPort contratacion;
	private final IaCredencialRepositoryPort credenciales;
	private final OrganizationRepositoryPort organizaciones;
	private final AuditTrail auditTrail;
	private final IaProperties propiedades;
	private final Clock clock;

	@Autowired
	public IaConsumoService(IaConsumoRepositoryPort consumo, IaCupoRepositoryPort cupos,
			ContratacionRepositoryPort contratacion, IaCredencialRepositoryPort credenciales,
			OrganizationRepositoryPort organizaciones, AuditTrail auditTrail, IaProperties propiedades) {
		this(consumo, cupos, contratacion, credenciales, organizaciones, auditTrail, propiedades, Clock.systemUTC());
	}

	IaConsumoService(IaConsumoRepositoryPort consumo, IaCupoRepositoryPort cupos,
			ContratacionRepositoryPort contratacion, IaCredencialRepositoryPort credenciales,
			OrganizationRepositoryPort organizaciones, AuditTrail auditTrail, IaProperties propiedades, Clock clock) {
		this.consumo = consumo;
		this.cupos = cupos;
		this.contratacion = contratacion;
		this.credenciales = credenciales;
		this.organizaciones = organizaciones;
		this.auditTrail = auditTrail;
		this.propiedades = propiedades;
		this.clock = clock;
	}

	// ---------------------------------------------------------------------------------------------
	// Control
	// ---------------------------------------------------------------------------------------------

	/**
	 * Corta la llamada si el consumo estimado del mes llego al cupo del centro. Solo se llama con IA integrada.
	 *
	 * @throws IaCupoAgotadoException si el consumo del mes es mayor o igual al cupo
	 */
	@Transactional(readOnly = true)
	public void exigirDisponible(long organizationId) {
		Instant ahora = Instant.now(clock);
		YearMonth mes = YearMonth.from(ahora.atZone(ZoneOffset.UTC));
		BigDecimal gastado = totalDe(organizationId, mes).costoEstimadoUsd();
		if (gastado.compareTo(cupoVigente(organizationId, ahora).cupoUsd()) >= 0) {
			throw new IaCupoAgotadoException(organizationId);
		}
	}

	// ---------------------------------------------------------------------------------------------
	// Cupo
	// ---------------------------------------------------------------------------------------------

	/** El cupo que rige en {@code en}; sin tramo propio, el del despliegue (con {@code vigenteDesde} null). */
	Tramo cupoVigente(long organizationId, Instant en) {
		return cupos.vigenteEn(organizationId, en).orElseGet(() -> new Tramo(propiedades.cupoMensualUsdPorDefecto(), null));
	}

	/**
	 * Fija el cupo mensual desde ahora (agrega un tramo; la historia no se toca). Solo IA integrada; auditado.
	 *
	 * @throws IaNoIncluidaException si el centro no tiene IA integrada
	 */
	@Transactional
	public ConsumoDelMes fijarCupo(long organizationId, long accountId, BigDecimal cupoUsd) {
		if (cupoUsd == null || cupoUsd.signum() <= 0) {
			throw new IllegalArgumentException("El cupo tiene que ser mayor a cero");
		}
		var organizacion = organizaciones.findById(organizationId)
				.orElseThrow(() -> new com.akine.organization.domain.exception.OrganizationNotFoundException(organizationId));
		exigirIncluida(organizacion.getId());
		Instant ahora = Instant.now(clock);
		BigDecimal anterior = cupoVigente(organizationId, ahora).cupoUsd();
		BigDecimal nuevo = cupoUsd.setScale(2, RoundingMode.HALF_UP);
		cupos.fijar(organizationId, nuevo, ahora, accountId, ahora);
		auditTrail.record(new AuditEntry(organizationId, null, accountId, AuditEvents.IA_PLATAFORMA_CUPO_FIJADO,
				AuditEvents.ENTITY_ORGANIZATION, organizationId, null, null,
				Map.of("cupoAnteriorUsd", anterior.toPlainString(), "cupoUsd", nuevo.toPlainString()), null,
				AuditEvents.correlationId(), ahora));
		return mesEnCurso(organizationId, NivelIa.INTEGRADA);
	}

	// ---------------------------------------------------------------------------------------------
	// Lecturas
	// ---------------------------------------------------------------------------------------------

	/** El mes en curso del centro. Con INTEGRADA trae el cupo; con PROPIA solo el consumo estimado. */
	@Transactional(readOnly = true)
	public ConsumoDelMes mesEnCurso(long organizationId, NivelIa nivelIa) {
		Instant ahora = Instant.now(clock);
		YearMonth mes = YearMonth.from(ahora.atZone(ZoneOffset.UTC));
		Total total = totalDe(organizationId, mes);
		BigDecimal oficial = consumo.oficialDelPeriodo(List.of(organizationId), mes.atDay(1), mes.plusMonths(1).atDay(1))
				.get(organizationId);
		if (nivelIa != NivelIa.INTEGRADA) {
			return new ConsumoDelMes(mes, total.consultas(), total.costoEstimadoUsd(), total.modelosSinPrecio(), null,
					null, null, null, false, false, null, null);
		}
		Tramo cupo = cupoVigente(organizationId, ahora);
		return incluida(mes, total, oficial, cupo, ahora);
	}

	private ConsumoDelMes incluida(YearMonth mes, Total total, BigDecimal oficial, Tramo cupo, Instant ahora) {
		BigDecimal gastado = total.costoEstimadoUsd();
		BigDecimal porcentaje = gastado.multiply(CIEN).divide(cupo.cupoUsd(), 1, RoundingMode.HALF_UP);
		boolean agotado = gastado.compareTo(cupo.cupoUsd()) >= 0;
		boolean aviso = porcentaje.compareTo(BigDecimal.valueOf(propiedades.avisoPorcentaje())) >= 0;
		Long restantes = null;
		LocalDate fecha = null;
		if (total.consultas() > 0 && gastado.signum() > 0) {
			BigDecimal promedio = gastado.divide(BigDecimal.valueOf(total.consultas()), 8, RoundingMode.HALF_UP);
			restantes = agotado ? 0L : cupo.cupoUsd().subtract(gastado).divide(promedio, 0, RoundingMode.DOWN).longValue();
			if (!agotado) {
				// Al ritmo del mes hasta ahora (minimo un dia, para que un primer dia no proyecte de mas).
				double dias = Math.max(1.0, (ahora.getEpochSecond() - mes.atDay(1).atStartOfDay(ZoneOffset.UTC)
						.toEpochSecond()) / 86400.0);
				double diasHastaAgotar = cupo.cupoUsd().doubleValue() / (gastado.doubleValue() / dias);
				LocalDate estimada = mes.atDay(1).plusDays((long) Math.floor(diasHastaAgotar));
				fecha = estimada.isAfter(mes.atEndOfMonth()) ? null : estimada;
			}
		}
		return new ConsumoDelMes(mes, total.consultas(), gastado, total.modelosSinPrecio(), oficial, cupo.cupoUsd(),
				cupo.vigenteDesde(), porcentaje, aviso, agotado, restantes, fecha);
	}

	/**
	 * El historial mensual completo del centro con IA integrada, del mes mas reciente al mas viejo. El cupo de cada
	 * mes es el que regia al terminar ese mes.
	 *
	 * @throws IaNoIncluidaException si el centro no tiene IA integrada
	 */
	@Transactional(readOnly = true)
	public PaginaDeHistorial historial(long organizationId, int page, int size) {
		exigirIncluida(organizationId);
		List<FilaMensual> filas = consumo.historial(organizationId);
		Map<YearMonth, BigDecimal> oficial = consumo.oficialPorMes(organizationId);
		List<Tramo> historiaDeCupo = cupos.historia(organizationId);
		Map<YearMonth, List<FilaMensual>> porMes = new LinkedHashMap<>();
		filas.forEach(f -> porMes.computeIfAbsent(f.mes(), m -> new ArrayList<>()).add(f));
		oficial.keySet().forEach(m -> porMes.computeIfAbsent(m, k -> new ArrayList<>()));
		List<MesDelHistorial> meses = porMes.entrySet().stream()
				.sorted(Map.Entry.<YearMonth, List<FilaMensual>>comparingByKey(Comparator.reverseOrder()))
				.map(e -> {
					YearMonth mes = e.getKey();
					BigDecimal cupo = historiaDeCupo.stream()
							.filter(t -> t.vigenteDesde().isBefore(mes.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()))
							.findFirst().map(Tramo::cupoUsd).orElse(propiedades.cupoMensualUsdPorDefecto());
					long consultas = e.getValue().stream().mapToLong(FilaMensual::consultas).sum();
					BigDecimal costo = e.getValue().stream().map(FilaMensual::costoEstimadoUsd)
							.reduce(BigDecimal.ZERO, BigDecimal::add);
					return new MesDelHistorial(mes, consultas, costo, oficial.get(mes), cupo,
							costo.multiply(CIEN).divide(cupo, 1, RoundingMode.HALF_UP),
							e.getValue().stream().map(f -> new ModeloDelMes(f.modelo(), f.consultas(),
									f.costoEstimadoUsd())).toList());
				}).toList();
		int tamano = Math.max(1, Math.min(size, 100));
		int desde = (int) Math.min((long) Math.max(0, page) * tamano, meses.size());
		return new PaginaDeHistorial(meses.subList(desde, Math.min(desde + tamano, meses.size())), Math.max(0, page),
				tamano, meses.size());
	}

	/** Una fila por centro con IA integrada en el mes dado, con totales. Los de cuenta propia no aparecen. */
	@Transactional(readOnly = true)
	public PantallaDeConsumo pantalla(YearMonth mes) {
		Instant ahora = Instant.now(clock);
		List<Long> ids = contratacion.centrosCon(null, null, null, NivelIa.INTEGRADA).stream().sorted().toList();
		LocalDate desde = mes.atDay(1);
		LocalDate hasta = mes.plusMonths(1).atDay(1);
		Map<Long, Total> totales = consumo.totales(ids, desde, hasta);
		Map<Long, BigDecimal> oficial = consumo.oficialDelPeriodo(ids, desde, hasta);
		Set<Long> conClave = credenciales.conCredencialDePlataforma(ids);
		Map<Long, String> nombres = new java.util.HashMap<>();
		organizaciones.findAllById(ids).forEach(o -> nombres.put(o.getId(), o.getName()));
		Instant alFinDelMes = hasta.atStartOfDay(ZoneOffset.UTC).toInstant();
		Instant referencia = alFinDelMes.isAfter(ahora) ? ahora : alFinDelMes.minusSeconds(1);
		List<ClienteDelMes> clientes = new ArrayList<>();
		for (long id : ids) {
			Total t = totales.getOrDefault(id, Total.VACIO);
			BigDecimal cupo = cupoVigente(id, referencia).cupoUsd();
			BigDecimal porcentaje = t.costoEstimadoUsd().multiply(CIEN).divide(cupo, 1, RoundingMode.HALF_UP);
			EstadoDeCliente estado = !conClave.contains(id) ? EstadoDeCliente.FALTA_LA_CLAVE
					: t.costoEstimadoUsd().compareTo(cupo) >= 0 ? EstadoDeCliente.CUPO_AGOTADO
					: porcentaje.compareTo(BigDecimal.valueOf(propiedades.avisoPorcentaje())) >= 0
							? EstadoDeCliente.CERCA_DEL_CUPO : EstadoDeCliente.ACTIVO;
			clientes.add(new ClienteDelMes(id, nombres.getOrDefault(id, "#" + id), estado, t.consultas(),
					t.costoEstimadoUsd(), oficial.get(id), cupo, porcentaje));
		}
		clientes.sort(Comparator.comparing(ClienteDelMes::porcentajeDelCupo).reversed()
				.thenComparing(ClienteDelMes::nombre, String.CASE_INSENSITIVE_ORDER));
		return new PantallaDeConsumo(mes, clientes, clientes.stream().mapToLong(ClienteDelMes::consultas).sum(),
				clientes.stream().map(ClienteDelMes::costoEstimadoUsd).reduce(BigDecimal.ZERO, BigDecimal::add),
				clientes.stream().map(ClienteDelMes::costoOficialUsd).filter(java.util.Objects::nonNull)
						.reduce(BigDecimal.ZERO, BigDecimal::add),
				clientes.stream().map(ClienteDelMes::cupoUsd).reduce(BigDecimal.ZERO, BigDecimal::add));
	}

	private Total totalDe(long organizationId, YearMonth mes) {
		return consumo.totales(List.of(organizationId), mes.atDay(1), mes.plusMonths(1).atDay(1))
				.getOrDefault(organizationId, Total.VACIO);
	}

	private void exigirIncluida(long organizationId) {
		NivelIa nivelIa = Adicional.nivelIa(contratacion.adicionalesDe(organizationId));
		if (nivelIa != NivelIa.INTEGRADA) {
			throw new IaNoIncluidaException(nivelIa);
		}
	}
}
