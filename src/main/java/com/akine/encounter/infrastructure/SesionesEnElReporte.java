package com.akine.encounter.infrastructure;

import com.akine.reporting.spi.AporteDeReporte;
import com.akine.reporting.spi.ConsultaDeReporte;
import com.akine.reporting.spi.FilaDeReporte;
import com.akine.reporting.spi.IndicadorDeReporte;
import com.akine.reporting.spi.ReporteCode;
import com.akine.reporting.spi.ReporteContributor;
import com.akine.reporting.spi.SerieDiaria;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Lo que {@code encounter} aporta a los reportes: atenciones realizadas (RF-M23-003).
 *
 * <h2>Sesion es atencion, no reserva</h2>
 *
 * <p>Esta seccion cuenta lo que <b>ocurrio</b>. Los turnos los cuenta {@code scheduling} en la
 * suya, y las dos no se funden porque DP-05 lo prohibe. La diferencia entre los dos numeros no es
 * un error del reporte: <b>es informacion</b> —turnos que no derivaron en atencion—, y fusionarlos
 * la borraria.
 *
 * <h2>RN-M23-004, hecho numero</h2>
 *
 * <p><i>"Las sesiones de diferentes casos no se mezclan en numeracion ni en conteos
 * contextuales."</i> Se cumple de dos formas: las sesiones con caso y sin caso se cuentan en
 * indicadores <b>separados</b> —en vez de caer las dos en el mismo balde— y el detalle agrupa por
 * {@code caso_id}, nunca por paciente.
 *
 * <h2>Minimizacion clinica</h2>
 *
 * <p>Conteos y, a lo sumo, un {@code caso_id}. <b>Ni una evolucion, ni un diagnostico, ni una nota
 * de cierre, ni un nombre.</b> Es la misma linea que trazo el Paciente 360 en 03.02, y aca tiene un
 * motivo extra: un {@code ADMINISTRATIVO} que tenga el permiso de esta seccion no puede terminar
 * deduciendo que le paso a quien.
 *
 * <p>{@link #esClinica()} devuelve {@code true}: consultar un reporte que incluya esta seccion
 * <b>queda auditado</b>, aunque el aporte sea agregado. AKINE-04.01 dejo fijado que toda lectura
 * clinica se audita, y lo que la regla protege es el acceso, no el volumen.
 */
@Component
public class SesionesEnElReporte implements ReporteContributor {

	private static final String SECCION = "sesiones";
	private static final String FUENTE = "Sesiones de atención";
	private static final String CRITERIO_CIERRE =
			"Por el día en que se cerró la sesión, en el horario de la sede. No cuenta las dadas "
					+ "de baja.";

	private final SesionRepository sesiones;

	public SesionesEnElReporte(SesionRepository sesiones) {
		this.sesiones = sesiones;
	}

	@Override
	public Set<ReporteCode> reportes() {
		return Set.of(ReporteCode.CLINICO, ReporteCode.OPERATIVO);
	}

	@Override
	public String seccion() {
		return SECCION;
	}

	@Override
	public String titulo() {
		return "Sesiones";
	}

	/** {@code sesion:register}: el mismo con el que se registra y se lee una sesion. */
	@Override
	public String permisoRequerido() {
		return "sesion:register";
	}

	@Override
	public boolean esClinica() {
		return true;
	}

	/**
	 * Sabe contar solo las sesiones que atendio el profesional que pide el reporte (G-1, DP-15):
	 * las que llevan su membership en {@code profesional_membership_id}, que es quien atiende y
	 * quien firma. Los co-tratantes de un tratamiento no la cuentan como suya: la sesion es de quien
	 * la atendio, igual que para escribir en ella.
	 */
	@Override
	public boolean filtraPorActividadPropia() {
		return true;
	}

	@Override
	public AporteDeReporte aportar(ConsultaDeReporte consulta) {
		long cerradas = sesiones.contarCerradasEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte());
		long conCaso = sesiones.contarCerradasConCasoEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte());
		long presentes = sesiones.contarCerradasPorAsistenciaEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(), "PRESENTE",
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte());
		long ausentes = sesiones.contarCerradasPorAsistenciaEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(), "AUSENTE",
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte());
		long enBorrador = sesiones.contarEnBorradorEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte());

		List<IndicadorDeReporte> indicadores = List.of(
				IndicadorDeReporte.contando(
						"sesiones-cerradas", "Sesiones cerradas", cerradas, FUENTE, CRITERIO_CIERRE),
				IndicadorDeReporte.contando("sesiones-con-caso", "Con caso clínico", conCaso,
						FUENTE, CRITERIO_CIERRE),
				IndicadorDeReporte.contando("sesiones-sin-caso", "Sin caso clínico",
						cerradas - conCaso, FUENTE, CRITERIO_CIERRE),
				IndicadorDeReporte.contando(
						"asistencia-presente", "Presentes", presentes, FUENTE, CRITERIO_CIERRE),
				IndicadorDeReporte.contando(
						"asistencia-ausente", "Ausentes", ausentes, FUENTE, CRITERIO_CIERRE),
				// Las abiertas se cuentan por `iniciada_en`: una sesion en borrador todavia no
				// tiene cierre, y contarla por una columna nula la dejaria siempre en cero.
				IndicadorDeReporte.contando("sesiones-en-borrador", "Abiertas sin cerrar",
						enBorrador, FUENTE,
						"Por el día en que se abrió la sesión, en el horario de la sede. Solo las que "
								+ "siguen en borrador."));

		List<FilaDeReporte> filas = new ArrayList<>();
		for (Object[] fila : sesiones.contarCerradasPorCasoEnElReporte(
				consulta.organizationId(), consulta.consultorioId(),
				consulta.desdeInstante(), consulta.hastaInstante(), consulta.limiteFilas(),
				consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte())) {

			filas.add(FilaDeReporte.de(
					fila[0] == null ? "Sin caso" : "N.º " + fila[0],
					String.valueOf(((Number) fila[1]).longValue())));
		}

		return new AporteDeReporte(
				SECCION, titulo(), indicadores,
				List.of("Código del caso", "Sesiones cerradas"), filas, List.of());
	}

	/**
	 * La serie por dia de {@code sesiones-cerradas} (DP-45): el mismo recorte que el indicador
	 * —{@code cerrada_en} en el dia de la sede, sin bajas, con el recorte por actividad propia—,
	 * pedido por tramo horario. Las demas no tienen serie: son cortes del mismo conjunto o, las
	 * abiertas, un estado de hoy.
	 *
	 * <p>Es una lectura clinica agregada y {@code reporting} la audita igual que el reporte.
	 */
	@Override
	public List<SerieDiaria> seriesDiarias(ConsultaDeReporte consulta) {
		SerieDiaria.Acumulador cerradas = new SerieDiaria.Acumulador();
		for (ConsultaDeReporte.TramoHorario tramo : consulta.tramosHorarios()) {
			cerradas.sumar(sesiones.contarCerradasPorDiaEnElReporte(
					consulta.organizationId(), consulta.consultorioId(),
					tramo.desde(), tramo.hasta(), tramo.desfase(),
					consulta.recortadaAActividadPropia(), consulta.membershipsDelRecorte()));
		}
		return List.of(new SerieDiaria("sesiones-cerradas", "Sesiones cerradas",
				IndicadorDeReporte.Tipo.CONTEO, null, FUENTE, CRITERIO_CIERRE, cerradas.porDia()));
	}
}
