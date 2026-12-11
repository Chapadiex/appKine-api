package com.akine.billing.infrastructure;

import com.akine.billing.domain.PermissionCodes;
import com.akine.reporting.spi.AporteDeReporte;
import com.akine.reporting.spi.ConsultaDeReporte;
import com.akine.reporting.spi.IndicadorDeReporte;
import com.akine.reporting.spi.ReporteCode;
import com.akine.reporting.spi.ReporteContributor;
import com.akine.reporting.spi.SerieDiaria;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * Lo que {@code billing} aporta al reporte economico (RF-M23-004).
 *
 * <h2>Son CINCO conceptos y se muestran como cinco</h2>
 *
 * <p>Deuda (M18), cobro (M19), caja (M20), presentacion a financiador (M21) y egreso (M22) son
 * cinco cosas distintas. Esta seccion publica <b>nueve indicadores con nueve fuentes declaradas y
 * ningun total que los sume</b>, y la prohibicion vale tambien para las etapas futuras.
 *
 * <p>El error concreto que esto evita, dicho sin eufemismos: un campo "ingresos totales" que sume
 * {@code cobrado} con {@code caja-ingresos-efectivo} <b>cuenta dos veces cada cobro en
 * efectivo</b>, porque el movimiento de caja de origen {@code COBRO} <i>es</i> ese cobro visto
 * desde el cajon. Y la relacion ni siquiera es uno a uno —un cobro con dos medios produce dos
 * movimientos, uno con tarjeta produce uno que no afecta el arqueo—, asi que tampoco se arregla
 * dividiendo por dos.
 *
 * <h2>Reconciliar es comparar, no sumar</h2>
 *
 * <p>El plan pide que los totales economicos reconcilien. Reconciliar es poner dos numeros que
 * <b>deberian coincidir</b> uno al lado del otro y mostrar la resta:
 *
 * <ul>
 *   <li>{@code conciliacion-cobrado-efectivo} — lo cobrado por medio efectivo, desde M19;</li>
 *   <li>{@code conciliacion-caja-de-cobros} — lo que entro al cajon con origen {@code COBRO},
 *       desde M20;</li>
 *   <li>{@code conciliacion-diferencia} — la resta. <b>Deberia ser cero.</b></li>
 * </ul>
 *
 * <p>Si no da cero, hay plata cobrada en efectivo que no entro a ninguna caja, o al reves. Es la
 * unica parte del reporte donde dos fuentes se combinan, y se combinan restando, declarando que se
 * restan, y esperando cero.
 *
 * <h2>Dos clases de corte, y las dos declaradas</h2>
 *
 * <p>Las obligaciones, los cobros y los egresos cortan por <b>instante</b>, contra la ventana ya
 * proyectada a la zona de la sede. La caja corta por <b>{@code fecha_negocio}</b>, que ya es una
 * fecha local de la sede y se compara directo. Mezclarlas imputaria un movimiento al dia
 * equivocado y el arqueo no cerraria por una razon invisible, que es exactamente lo que 07.03 se
 * cuido de evitar.
 */
@Component
public class EconomiaEnElReporte implements ReporteContributor {

	private static final String SECCION = "economia";
	private static final String MONEDA_POR_DEFECTO = "ARS";

	private static final String FUENTE_DEUDAS = "Deudas de pacientes y financiadores";
	private static final String FUENTE_COBROS = "Cobros registrados";
	private static final String FUENTE_CAJA = "Movimientos de caja";
	private static final String FUENTE_EGRESOS = "Gastos registrados";
	private static final String CRITERIO_DEVENGADO =
			"Por el día en que se generó la deuda, en el horario de la sede. No cuenta las anuladas "
					+ "ni las dadas de baja.";
	private static final String CRITERIO_COBRADO =
			"Por el día del cobro, en el horario de la sede. No cuenta los cobros dados de baja.";
	private static final String CRITERIO_CAJA_INGRESOS =
			"Por el día de la jornada de caja. Solo entradas en efectivo, que cuentan para el arqueo.";
	private static final String CRITERIO_CAJA_EGRESOS =
			"Por el día de la jornada de caja. Solo salidas en efectivo, que cuentan para el arqueo.";
	private static final String CRITERIO_EGRESOS_CONFIRMADOS =
			"Por el día en que se registró el gasto, en el horario de la sede. Gastos confirmados "
					+ "y pagados.";

	private final ObligacionRepository obligaciones;
	private final CobroRepository cobros;
	private final MovimientoCajaRepository movimientos;
	private final JornadaCajaRepository jornadas;
	private final EgresoRepository egresos;

	public EconomiaEnElReporte(
			ObligacionRepository obligaciones,
			CobroRepository cobros,
			MovimientoCajaRepository movimientos,
			JornadaCajaRepository jornadas,
			EgresoRepository egresos) {

		this.obligaciones = obligaciones;
		this.cobros = cobros;
		this.movimientos = movimientos;
		this.jornadas = jornadas;
		this.egresos = egresos;
	}

	@Override
	public Set<ReporteCode> reportes() {
		return Set.of(ReporteCode.ECONOMICO, ReporteCode.OPERATIVO);
	}

	@Override
	public String seccion() {
		return SECCION;
	}

	@Override
	public String titulo() {
		return "Economía";
	}

	/**
	 * {@code cobro:register}, el mismo con el que {@code EconomiaEnElResumenDePersona} ya deja leer
	 * la cuenta corriente. No se inventa un {@code economia:read} que la matriz no tiene: una etapa
	 * no amplia la matriz de permisos.
	 */
	@Override
	public String permisoRequerido() {
		return PermissionCodes.COBRO_REGISTER;
	}

	@Override
	public AporteDeReporte aportar(ConsultaDeReporte consulta) {
		long org = consulta.organizationId();
		long sede = consulta.consultorioId();

		// --- M18: la deuda ------------------------------------------------------------
		BigDecimal devengado = cero(obligaciones.sumarDevengadoEnElReporte(
				org, sede, consulta.desdeInstante(), consulta.hastaInstante()));
		BigDecimal devengadoAnulado = cero(obligaciones.sumarAnuladoEnElReporte(
				org, sede, consulta.desdeInstante(), consulta.hastaInstante()));
		BigDecimal deudaVigente = cero(obligaciones.sumarSaldoVigenteEnElReporte(org, sede));

		// --- M19: el cobro ------------------------------------------------------------
		BigDecimal cobrado = cero(cobros.sumarCobradoEnElReporte(
				org, sede, consulta.desdeInstante(), consulta.hastaInstante()));
		BigDecimal cobradoEfectivo = cero(cobros.sumarCobradoPorMedioEnElReporte(
				org, sede, consulta.desdeInstante(), consulta.hastaInstante(), "EFECTIVO"));

		// --- M20: la caja -------------------------------------------------------------
		BigDecimal cajaIngresos = cero(movimientos.sumarEfectivoPorTipoEnElReporte(
				org, sede, consulta.desde(), consulta.hasta(), "INGRESO"));
		BigDecimal cajaEgresos = cero(movimientos.sumarEfectivoPorTipoEnElReporte(
				org, sede, consulta.desde(), consulta.hasta(), "EGRESO"));
		BigDecimal cajaDeCobros = cero(movimientos.sumarEfectivoDeCobrosEnElReporte(
				org, sede, consulta.desde(), consulta.hasta()));
		BigDecimal diferenciasDeArqueo = cero(jornadas.sumarDiferenciasEnElReporte(
				org, sede, consulta.desde(), consulta.hasta()));

		// --- M22: el egreso -----------------------------------------------------------
		BigDecimal egresosConfirmados = cero(egresos.sumarConfirmadosEnElReporte(
				org, sede, consulta.desdeInstante(), consulta.hastaInstante()));
		BigDecimal egresosPendientes = cero(egresos.sumarSaldoPendienteEnElReporte(org, sede));

		String moneda = MONEDA_POR_DEFECTO;

		List<IndicadorDeReporte> indicadores = List.of(
				IndicadorDeReporte.dinero("devengado", "Producido (devengado)", devengado, moneda,
						FUENTE_DEUDAS, CRITERIO_DEVENGADO),
				IndicadorDeReporte.dinero("devengado-anulado", "Devengado anulado",
						devengadoAnulado, moneda, FUENTE_DEUDAS,
						"Por el día en que se generó la deuda, en el horario de la sede. Solo las "
								+ "anuladas."),
				// El saldo es un derivado materializado que refleja HOY, no el dia de corte.
				// Reconstruirlo a una fecha exigiria restar las imputaciones posteriores, que es
				// una segunda formula de la misma cosa. Se declara en vez de fingirse exacto.
				IndicadorDeReporte.dinero("deuda-vigente", "Deuda vigente", deudaVigente, moneda,
						FUENTE_DEUDAS,
						"Lo que se debe hoy, no a la fecha de cierre del período. Deudas pendientes "
								+ "y pagadas en parte."),
				IndicadorDeReporte.dinero("cobrado", "Cobrado", cobrado, moneda, FUENTE_COBROS,
						CRITERIO_COBRADO),
				IndicadorDeReporte.dinero("caja-ingresos-efectivo", "Ingresos de caja (efectivo)",
						cajaIngresos, moneda, FUENTE_CAJA, CRITERIO_CAJA_INGRESOS),
				IndicadorDeReporte.dinero("caja-egresos-efectivo", "Egresos de caja (efectivo)",
						cajaEgresos, moneda, FUENTE_CAJA, CRITERIO_CAJA_EGRESOS),
				IndicadorDeReporte.dinero("caja-diferencias-de-arqueo", "Diferencias de arqueo",
						diferenciasDeArqueo, moneda, "Cierres de caja",
						"Por el día de la jornada de caja. Solo jornadas cerradas."),
				IndicadorDeReporte.dinero("egresos-confirmados", "Egresos confirmados",
						egresosConfirmados, moneda, FUENTE_EGRESOS, CRITERIO_EGRESOS_CONFIRMADOS),
				IndicadorDeReporte.dinero("egresos-saldo-pendiente", "Egresos por pagar",
						egresosPendientes, moneda, FUENTE_EGRESOS,
						"Lo que queda por pagar hoy, no a la fecha de cierre del período. Solo "
								+ "gastos confirmados."),

				// --- La reconciliacion: dos numeros y su resta, nunca una suma ------------
				IndicadorDeReporte.dinero("conciliacion-cobrado-efectivo",
						"Cobrado en efectivo", cobradoEfectivo, moneda, FUENTE_COBROS,
						"Por el día del cobro, en el horario de la sede. Solo la parte pagada en "
								+ "efectivo, sin los cobros anulados."),
				IndicadorDeReporte.dinero("conciliacion-caja-de-cobros",
						"Entrado a la caja por cobros", cajaDeCobros, moneda, FUENTE_CAJA,
						"Por el día de la jornada de caja. Solo lo que entró por cobros en "
								+ "efectivo, sin lo que se devolvió al anular un cobro."),
				IndicadorDeReporte.dinero("conciliacion-diferencia",
						"Diferencia entre cobros y caja (debería ser cero)",
						cobradoEfectivo.subtract(cajaDeCobros), moneda,
						"Cobrado en efectivo menos lo entrado a la caja por cobros",
						"Si no da cero, hay plata cobrada en efectivo que no entró a ninguna caja, "
								+ "o al revés."));

		return AporteDeReporte.de(SECCION, titulo(), indicadores);
	}

	/**
	 * Las series por dia del grafico (DP-45). Una por concepto, <b>nunca una que sume dos</b>.
	 *
	 * <p>Tienen serie los cinco indicadores que ocurren en una fecha: {@code devengado} (M18),
	 * {@code cobrado} (M19), {@code caja-ingresos-efectivo} y {@code caja-egresos-efectivo} (M20) y
	 * {@code egresos-confirmados} (M22). Cada una repite el recorte de su indicador con la misma
	 * columna de fecha. No la tienen los saldos actuales ({@code deuda-vigente},
	 * {@code egresos-saldo-pendiente}), que no se reconstruyen a una fecha, ni la conciliacion, que
	 * es una comparacion y no un hecho; tampoco el devengado anulado ni las diferencias de arqueo,
	 * que la pantalla no grafica.
	 */
	@Override
	public List<SerieDiaria> seriesDiarias(ConsultaDeReporte consulta) {
		long org = consulta.organizationId();
		long sede = consulta.consultorioId();

		SerieDiaria.Acumulador devengado = new SerieDiaria.Acumulador();
		SerieDiaria.Acumulador cobrado = new SerieDiaria.Acumulador();
		SerieDiaria.Acumulador egresosConfirmados = new SerieDiaria.Acumulador();
		for (ConsultaDeReporte.TramoHorario tramo : consulta.tramosHorarios()) {
			devengado.sumar(obligaciones.sumarDevengadoPorDiaEnElReporte(
					org, sede, tramo.desde(), tramo.hasta(), tramo.desfase()));
			cobrado.sumar(cobros.sumarCobradoPorDiaEnElReporte(
					org, sede, tramo.desde(), tramo.hasta(), tramo.desfase()));
			egresosConfirmados.sumar(egresos.sumarConfirmadosPorDiaEnElReporte(
					org, sede, tramo.desde(), tramo.hasta(), tramo.desfase()));
		}
		SerieDiaria.Acumulador cajaIngresos = new SerieDiaria.Acumulador().sumar(
				movimientos.sumarEfectivoPorTipoYDiaEnElReporte(
						org, sede, consulta.desde(), consulta.hasta(), "INGRESO"));
		SerieDiaria.Acumulador cajaEgresos = new SerieDiaria.Acumulador().sumar(
				movimientos.sumarEfectivoPorTipoYDiaEnElReporte(
						org, sede, consulta.desde(), consulta.hasta(), "EGRESO"));

		String moneda = MONEDA_POR_DEFECTO;
		return List.of(
				dinero("devengado", "Producido (devengado)", moneda, FUENTE_DEUDAS,
						CRITERIO_DEVENGADO, devengado),
				dinero("cobrado", "Cobrado", moneda, FUENTE_COBROS, CRITERIO_COBRADO, cobrado),
				dinero("caja-ingresos-efectivo", "Ingresos de caja (efectivo)", moneda, FUENTE_CAJA,
						CRITERIO_CAJA_INGRESOS, cajaIngresos),
				dinero("caja-egresos-efectivo", "Egresos de caja (efectivo)", moneda, FUENTE_CAJA,
						CRITERIO_CAJA_EGRESOS, cajaEgresos),
				dinero("egresos-confirmados", "Egresos confirmados", moneda, FUENTE_EGRESOS,
						CRITERIO_EGRESOS_CONFIRMADOS, egresosConfirmados));
	}

	private static SerieDiaria dinero(
			String clave, String etiqueta, String moneda, String fuente, String criterio,
			SerieDiaria.Acumulador acumulado) {

		return new SerieDiaria(clave, etiqueta, IndicadorDeReporte.Tipo.DINERO, moneda, fuente,
				criterio, acumulado.porDia());
	}

	/**
	 * Un {@code SUM} sin filas devuelve {@code null}, no cero.
	 *
	 * <p>Y un {@code null} que llega a la pantalla se lee como "sin dato" cuando en realidad dice
	 * "no hubo movimiento". Son dos cosas distintas y solo una es cierta.
	 */
	private static BigDecimal cero(BigDecimal valor) {
		return valor == null ? BigDecimal.ZERO : valor;
	}
}
