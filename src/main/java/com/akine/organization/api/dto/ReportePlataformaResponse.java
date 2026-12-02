package com.akine.organization.api.dto;

import com.akine.organization.application.ReportePlataformaService.Reporte;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Reporte de la plataforma en un solo tablero (01/12/2026)")
public record ReportePlataformaResponse(
		@Schema(description = "Indicadores del momento") ReporteIndicadoresResponse indicadores,
		@Schema(description = "Serie por mes del rango pedido, del más viejo al más nuevo") List<ReporteMesResponse> meses,
		@Schema(description = "Centros por plan (foto de hoy)") List<ReporteCantidadResponse> porPlan,
		@Schema(description = "Centros por estado de la suscripción (foto de hoy)") List<ReporteCantidadResponse> porEstado,
		@Schema(description = "Centros por servicios contratados: KINESIOLOGIA, ACTIVIDADES o AMBOS") List<ReporteCantidadResponse> porServicio,
		@Schema(description = "Centros con y sin IA: CON_IA, SIN_IA") List<ReporteCantidadResponse> porIa,
		@Schema(description = "Embudo de las pruebas gratis en el rango") ReporteEmbudoResponse embudo,
		@Schema(description = "Centros activos que vencen en 30, 60 y 90 días") List<ReporteTramoResponse> vencimientos,
		@Schema(description = "Cargos de ajuste pendientes") ReporteCargosResponse cargosPendientes) {

	@Schema(description = "Indicadores del momento del reporte de plataforma")
	public record ReporteIndicadoresResponse(
			@Schema(description = "Ingreso mensual recurrente a precio vigente, en dólares", example = "1250.00") BigDecimal ingresoMensualUsd,
			@Schema(description = "Centros activos con el período pagado al día", example = "42") long centrosActivos,
			@Schema(description = "Centros en prueba gratis", example = "5") long centrosEnPrueba,
			@Schema(description = "Centros activos que vencen en 30 días", example = "3") long centrosPorVencer30,
			@Schema(description = "Ingreso mensual de esos centros, en dólares", example = "180.00") BigDecimal porVencer30Usd) {
	}

	@Schema(description = "Un mes de la serie del reporte de plataforma")
	public record ReporteMesResponse(
			@Schema(description = "Mes, AAAA-MM", example = "2026-11") String mes,
			@Schema(description = "Cobrado en dólares (cobros con importe en dólares)", example = "500.00") BigDecimal cobradoUsd,
			@Schema(description = "Cobrado en pesos por Mercado Pago", example = "350000.00") BigDecimal cobradoArs,
			@Schema(description = "Períodos que vencieron sin renovar, a precio mensual vigente, en dólares", example = "120.00") BigDecimal vencidoUsd,
			@Schema(description = "Cantidad de períodos vencidos sin renovar", example = "2") long vencidos,
			@Schema(description = "Centros dados de alta", example = "4") long altas,
			@Schema(description = "Centros suspendidos o cancelados", example = "1") long bajas,
			@Schema(description = "Cambios de plan aprobados que suben", example = "1") long subidas,
			@Schema(description = "Cambios de plan aprobados que bajan", example = "0") long bajadas) {
	}

	@Schema(description = "Una cantidad por clave del reporte de plataforma")
	public record ReporteCantidadResponse(
			@Schema(description = "Clave: código de plan, estado, combinación de servicios o CON_IA/SIN_IA", example = "BASE") String clave,
			@Schema(description = "Cantidad de centros", example = "12") long cantidad) {
	}

	@Schema(description = "Embudo de las pruebas gratis del reporte de plataforma")
	public record ReporteEmbudoResponse(
			@Schema(description = "Pedidos de prueba recibidos en el rango", example = "20") long pedidos,
			@Schema(description = "De esos, aprobados", example = "12") long aprobados,
			@Schema(description = "Centros en prueba hoy", example = "5") long enPrueba,
			@Schema(description = "Centros que pasaron de prueba a pago en el rango", example = "6") long convertidos) {
	}

	@Schema(description = "Un tramo de vencimientos del reporte de plataforma")
	public record ReporteTramoResponse(
			@Schema(description = "Días desde hoy", example = "30") int dias,
			@Schema(description = "Centros que vencen en el tramo", example = "3") long centros,
			@Schema(description = "Ingreso mensual de esos centros, en dólares", example = "180.00") BigDecimal usd) {
	}

	@Schema(description = "Cargos de ajuste pendientes del reporte de plataforma")
	public record ReporteCargosResponse(
			@Schema(description = "Cantidad", example = "2") long cantidad,
			@Schema(description = "Total en dólares", example = "106.67") BigDecimal usd,
			@Schema(description = "Con más de 30 días", example = "1") long masDe30Dias) {
	}

	public static ReportePlataformaResponse from(Reporte r) {
		var i = r.indicadores();
		return new ReportePlataformaResponse(
				new ReporteIndicadoresResponse(i.ingresoMensualUsd(), i.centrosActivos(), i.centrosEnPrueba(),
						i.centrosPorVencer30(), i.porVencer30Usd()),
				r.meses().stream().map(m -> new ReporteMesResponse(m.mes(), m.cobradoUsd(), m.cobradoArs(),
						m.vencidoUsd(), m.vencidos(), m.altas(), m.bajas(), m.subidas(), m.bajadas())).toList(),
				cantidades(r.porPlan()), cantidades(r.porEstado()), cantidades(r.porServicio()),
				cantidades(r.porIa()),
				new ReporteEmbudoResponse(r.embudo().pedidos(), r.embudo().aprobados(), r.embudo().enPrueba(),
						r.embudo().convertidos()),
				r.vencimientos().stream().map(t -> new ReporteTramoResponse(t.dias(), t.centros(), t.usd())).toList(),
				new ReporteCargosResponse(r.cargosPendientes().cantidad(), r.cargosPendientes().usd(),
						r.cargosPendientes().masDe30Dias()));
	}

	private static List<ReporteCantidadResponse> cantidades(
			List<com.akine.organization.application.ReportePlataformaService.Cantidad> lista) {
		return lista.stream().map(c -> new ReporteCantidadResponse(c.clave(), c.cantidad())).toList();
	}
}
