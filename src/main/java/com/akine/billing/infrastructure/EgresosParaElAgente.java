package com.akine.billing.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.billing.application.*;
import com.akine.billing.domain.CategoriaEgreso;
import com.akine.billing.domain.EstadoEgreso;
import com.akine.organization.spi.*;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Component
class EgresosParaElAgente implements HerramientaDelAgente {
	private final PermissionEvaluator permisos;
	private final EgresoService egresos;
	EgresosParaElAgente(PermissionEvaluator permisos, EgresoService egresos) {
		this.permisos = permisos; this.egresos = egresos;
	}
	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "egresos"; }
	public String descripcion() { return "Egresos de la sede por fecha de registro, estado y categoría, con importes y saldos por moneda."; }
	public String esquemaEntrada() { return """
			{"type":"object","additionalProperties":false,"properties":{
			"desde":{"type":"string","description":"Fecha inicial inclusiva de registro"},
			"hasta":{"type":"string","description":"Fecha final inclusiva de registro"},
			"estado":{"type":"string","enum":["BORRADOR","CONFIRMADO","PAGADO","ANULADO"]},
			"categoria":{"type":"string","enum":["HONORARIOS_PROFESIONALES","SUELDOS","ALQUILER","SERVICIOS","INSUMOS","IMPUESTOS","MANTENIMIENTO","OTRO"]}}} """; }
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null || actor.consultorioId() == null) return ResultadoDeHerramienta.denegado();
		var permiso = permisos.evaluate(new PermissionQuery(actor.accountId(), "caja:operate", actor.organizationId(), actor.consultorioId(), null, Instant.now()));
		if (!permiso.granted() || permiso.limitadaAActividadPropia() || "OWN".equals(permiso.grantedByScope())) return ResultadoDeHerramienta.denegado();
		String estado = EntradaDeHerramienta.texto(entrada, "estado"), categoria = EntradaDeHerramienta.texto(entrada, "categoria");
		if (estado != null) EstadoEgreso.valueOf(estado);
		if (categoria != null) CategoriaEgreso.valueOf(categoria);
		Object hasta = entrada.get("hasta");
		if (entrada.get("desde") != null && (hasta == null || hasta.toString().isBlank())) hasta = ctx.hoy().toString();
		Periodo p = Periodo.resolver(entrada.get("desde"), hasta, ctx, Periodo.delDia(ctx.hoy()));
		var op = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId());
		List<Map<String, Object>> filas = new ArrayList<>();
		Map<String, BigDecimal[]> totales = new LinkedHashMap<>();
		int cantidad = 0;
		for (int offset = 0; ; offset += 200) {
			List<EgresoView> pagina = egresos.buscar(op, actor.consultorioId(), estado, categoria, null, p.desde(), p.hasta(), 200, offset);
			for (EgresoView e : pagina) {
				cantidad++;
				BigDecimal[] suma = totales.computeIfAbsent(e.moneda() + "|" + e.estado(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
				suma[0] = suma[0].add(e.importeTotal()); suma[1] = suma[1].add(e.saldoPendiente());
				if (filas.size() < 30) {
					Map<String, Object> f = new LinkedHashMap<>();
					LocalDate registro = e.registradoEn().atZone(ctx.zona()).toLocalDate();
					f.put("egreso_id", e.id()); f.put("fecha_registro", registro.toString()); f.put("dia", Periodo.dia(registro));
					f.put("categoria", e.categoria()); f.put("estado", e.estado()); f.put("beneficiario", e.beneficiarioNombre());
					f.put("concepto", e.concepto()); f.put("importe", e.importeTotal()); f.put("saldo_pendiente", e.saldoPendiente()); f.put("moneda", e.moneda()); filas.add(f);
				}
			}
			if (pagina.size() < 200) break;
		}
		// Los totales son de toda la consulta: van al resumen, no mezclados con el detalle.
		Map<String, Object> resumen = new LinkedHashMap<>();
		totales.forEach((clave, suma) -> {
			String[] partes = clave.split("\\|");
			String sufijo = "_" + (partes[1] + "_" + partes[0]).toLowerCase(Locale.ROOT);
			resumen.put("importe" + sufijo, suma[0]);
			resumen.put("saldo_pendiente" + sufijo, suma[1]);
		});
		List<String> avisos = new ArrayList<>();
		avisos.add("Período consultado: del " + p.desde() + " al " + p.hasta() + ".");
		avisos.add("Los totales se separan por moneda y estado; no representan pagos de caja.");
		if (cantidad > 30) avisos.add("Hay " + cantidad + " resultados; muestro los primeros 30.");
		return new ResultadoDeHerramienta(filas, avisos, "/egresos", false, resumen);
	}
}
