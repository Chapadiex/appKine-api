package com.akine.scheduling.infrastructure;

import com.akine.reporting.spi.AporteDeReporte;
import com.akine.reporting.spi.ConsultaDeReporte;
import com.akine.reporting.spi.FilaDeReporte;
import com.akine.reporting.spi.IndicadorDeReporte;
import com.akine.reporting.spi.ReporteCode;
import com.akine.reporting.spi.ReporteContributor;
import com.akine.reporting.spi.SerieDiaria;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lo que {@code scheduling} aporta a los reportes: volumen, estados, ausentismo y
 * reprogramaciones (RF-M23-002).
 *
 * <h2>Turno es reserva, no atencion</h2>
 *
 * <p>Esta seccion cuenta <b>reservas</b>. La cantidad de atenciones que realmente ocurrieron la
 * aporta {@code encounter} en su propia seccion, y las dos conviven sin fundirse porque DP-05 lo
 * exige: <b>ninguna transicion administrativa prueba por si sola que una prestacion ocurrio</b>.
 * Un turno confirmado del que nadie abrio la sesion no es una atencion, y sumarlo como tal seria
 * inflar la produccion del centro con una promesa.
 *
 * <h2>Por que las reprogramaciones no salen de {@code turno_evento}</h2>
 *
 * <p>Salen de {@code turno.reprogramado_en}, que es una columna del propio turno y cae dentro del
 * rango que {@code ix_turno_sede_dia} ya cubre. Contarlas desde el append-only obligaria a un
 * indice nuevo sobre una tabla que crece sin techo, <b>para responder exactamente lo mismo</b>.
 *
 * <h2>El corte</h2>
 *
 * <p>Por {@code inicio}, que es cuando el turno <i>iba a ocurrir</i>, y no por {@code reservado_en},
 * que es cuando se pidio. Un reporte de septiembre tiene que traer los turnos de septiembre, no los
 * que se reservaron en septiembre para diciembre. La ventana viene ya proyectada a la zona de la
 * sede: hacer la conversion aca seria la cuarta oportunidad de usar la del servidor.
 */
@Component
public class TurnosEnElReporte implements ReporteContributor {

	private static final String SECCION = "turnos";
	private static final String FUENTE = "Turnos de la agenda";
	private static final String CRITERIO = "Por el día y la hora del turno, en el horario de la "
			+ "sede. No cuenta los dados de baja.";

	private final TurnoRepository turnos;

	public TurnosEnElReporte(TurnoRepository turnos) {
		this.turnos = turnos;
	}

	@Override
	public Set<ReporteCode> reportes() {
		// Alimenta los dos: calcular el mismo numero dos veces con dos formulas seria exactamente
		// la divergencia que esta etapa se propuso no crear.
		return Set.of(ReporteCode.TURNOS, ReporteCode.OPERATIVO);
	}

	@Override
	public String seccion() {
		return SECCION;
	}

	@Override
	public String titulo() {
		return "Turnos";
	}

	/** {@code turno:read}: el mismo con el que se lee la agenda. Una etapa no amplia la matriz. */
	@Override
	public String permisoRequerido() {
		return "turno:read";
	}

	/**
	 * Sabe contar solo los turnos del profesional que pide el reporte (G-1, DP-15): son los que
	 * tienen su membership en {@code profesional_membership_id}.
	 */
	@Override
	public boolean filtraPorActividadPropia() {
		return true;
	}

	@Override
	public AporteDeReporte aportar(ConsultaDeReporte consulta) {
		Map<EstadoTurnoClave, Long> porEstado = new EnumMap<>(EstadoTurnoClave.class);
		for (EstadoTurnoClave clave : EstadoTurnoClave.values()) {
			porEstado.put(clave, 0L);
		}

		long total = 0;
		List<FilaDeReporte> filas = new ArrayList<>();

		// Los indicadores salen del total sin tope; el detalle, de las filas con tope (RNF-M23-004).
		// Si los totales se sumaran desde el detalle, un periodo con mas grupos dia por estado que
		// el tope contaria de menos (D3).
		for (Object[] fila : turnos.contarPorEstadoEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte())) {

			long cantidad = ((Number) fila[1]).longValue();
			total += cantidad;
			EstadoTurnoClave clave = EstadoTurnoClave.desde(String.valueOf(fila[0]));
			if (clave != null) {
				porEstado.merge(clave, cantidad, Long::sum);
			}
		}

		for (Object[] fila : turnos.contarPorDiaYEstadoEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(),
				consulta.zona().getId(), consulta.limiteFilas(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte())) {

			filas.add(FilaDeReporte.de(String.valueOf(fila[0]), String.valueOf(fila[1]),
					String.valueOf(((Number) fila[2]).longValue())));
		}

		long reprogramados = turnos.contarReprogramadosEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte());

		// Desde E-4 la espera vive en la Recepcion (DP-16): se cuenta ahi, no por turno.estado.
		long enEspera = turnos.contarEnEsperaEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte());

		long cancelados = porEstado.get(EstadoTurnoClave.CANCELADO);
		long ausentes = porEstado.get(EstadoTurnoClave.AUSENTE);

		List<IndicadorDeReporte> indicadores = List.of(
				IndicadorDeReporte.contando("turnos-totales", "Turnos", total, FUENTE, CRITERIO),
				IndicadorDeReporte.contando("turnos-reservados", "Reservados",
						porEstado.get(EstadoTurnoClave.RESERVADO), FUENTE, CRITERIO
								+ " Un turno sigue Reservado aunque el paciente haya venido: la "
								+ "atención se cuenta en Sesiones, no acá."),
				IndicadorDeReporte.contando("turnos-confirmados", "Confirmados",
						porEstado.get(EstadoTurnoClave.CONFIRMADO), FUENTE, CRITERIO),
				IndicadorDeReporte.contando("turnos-en-espera", "En espera",
						enEspera, FUENTE, "Turnos del período que hoy están en la sala de espera."),
				IndicadorDeReporte.contando(
						"turnos-cancelados", "Cancelados", cancelados, FUENTE, CRITERIO),
				IndicadorDeReporte.contando(
						"turnos-ausentes", "Ausentes", ausentes, FUENTE, CRITERIO),
				IndicadorDeReporte.contando("turnos-reprogramados", "Reprogramados", reprogramados,
						FUENTE, "Turnos del período que se cambiaron de día u hora al menos una vez."),
				IndicadorDeReporte.porcentaje("tasa-ausentismo", "Ausentismo",
						tasaDeAusentismo(total, cancelados, ausentes),
						FUENTE, "Ausentes sobre los turnos del período que no se cancelaron."));

		return new AporteDeReporte(
				SECCION, titulo(), indicadores,
				List.of("Día", "Estado", "Turnos"), filas, List.of());
	}

	/**
	 * Tope de filas por tramo en la serie (DP-45). La serie se pide por a lo sumo 366 dias, y cada
	 * dia trae una fila por estado: el tope existe para que la consulta no quede sin limite, no para
	 * recortar.
	 */
	private static final int LIMITE_FILAS_SERIE = 10_000;

	/**
	 * Las series por dia de los turnos (DP-45): {@code turnos-totales}, {@code turnos-cancelados} y
	 * {@code turnos-ausentes}. Salen de <b>la misma consulta</b> que el indicador y el detalle
	 * —{@code inicio} en el dia de la sede, con el mismo recorte por actividad propia—, pedida por
	 * tramo horario con el desfase numerico en lugar del nombre de la zona, que es lo que hace exacta
	 * la asignacion al dia aun sin las tablas de zonas de MySQL.
	 *
	 * <p>No tienen serie los reservados ni los confirmados —son el estado de hoy de turnos que
	 * todavia pueden cambiar—, ni el ausentismo, que es un porcentaje, ni la espera.
	 */
	@Override
	public List<SerieDiaria> seriesDiarias(ConsultaDeReporte consulta) {
		SerieDiaria.Acumulador totales = new SerieDiaria.Acumulador();
		SerieDiaria.Acumulador cancelados = new SerieDiaria.Acumulador();
		SerieDiaria.Acumulador ausentes = new SerieDiaria.Acumulador();

		for (ConsultaDeReporte.TramoHorario tramo : consulta.tramosHorarios()) {
			for (Object[] fila : turnos.contarPorDiaYEstadoEnElReporte(
					consulta.organizationId(), consulta.consultorioId(),
					// La zona IANA y no el desfase del tramo: la consulta usa AT TIME ZONE, que con un
					// texto como '-03:00' aplica el signo POSIX (al reves). Dentro del tramo el desfase de
					// la zona es constante, asi que el dia que sale es el mismo.
					tramo.desde(), tramo.hasta(), consulta.zona().getId(), LIMITE_FILAS_SERIE,
					consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte())) {

				String estado = String.valueOf(fila[1]);
				totales.sumar(fila[0], fila[2]);
				if (EstadoTurnoClave.CANCELADO.name().equals(estado)) {
					cancelados.sumar(fila[0], fila[2]);
				} else if (EstadoTurnoClave.AUSENTE.name().equals(estado)) {
					ausentes.sumar(fila[0], fila[2]);
				}
			}
		}

		return List.of(
				conteo("turnos-totales", "Turnos", totales),
				conteo("turnos-cancelados", "Cancelados", cancelados),
				conteo("turnos-ausentes", "Ausentes", ausentes));
	}

	private static SerieDiaria conteo(String clave, String etiqueta, SerieDiaria.Acumulador acumulado) {
		return new SerieDiaria(clave, etiqueta, IndicadorDeReporte.Tipo.CONTEO, null, FUENTE, CRITERIO,
				acumulado.porDia());
	}

	/**
	 * Ausentes sobre los turnos que el paciente podria haber cumplido.
	 *
	 * <p>El denominador <b>descuenta los cancelados</b>: una cancelacion avisada no es un
	 * ausentismo, y meterla abajo diluye el indicador justo en el centro que mas cancela. Y cuando
	 * el denominador es cero devuelve <b>cero explicito</b>, no una division que explota ni un
	 * {@code null} que la pantalla interpretaria como "sin dato".
	 */
	private static BigDecimal tasaDeAusentismo(long total, long cancelados, long ausentes) {
		long base = total - cancelados;
		if (base <= 0) {
			return BigDecimal.ZERO;
		}
		return BigDecimal.valueOf(ausentes)
				.multiply(BigDecimal.valueOf(100))
				.divide(BigDecimal.valueOf(base), 2, RoundingMode.HALF_UP);
	}

	/**
	 * Los estados que esta seccion reporta.
	 *
	 * <p>Se declara aparte de {@code EstadoTurno} a proposito: el reporte tiene que <b>seguir
	 * contando</b> un estado que todavia no conoce en vez de romperse, asi que la consulta agrupa
	 * por el texto de la columna y esto solo mapea los que tienen indicador propio.
	 */
	private enum EstadoTurnoClave {
		RESERVADO, CONFIRMADO, CANCELADO, AUSENTE, EN_ESPERA;

		static EstadoTurnoClave desde(String nombre) {
			for (EstadoTurnoClave clave : values()) {
				if (clave.name().equals(nombre)) {
					return clave;
				}
			}
			return null;
		}
	}
}
