package com.akine.billing.domain.port;

import com.akine.billing.domain.Obligacion;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Persistencia de obligaciones. Vive en {@code domain}: {@code application} consume puertos. */
public interface ObligacionRepositoryPort {

	Obligacion save(Obligacion obligacion);

	Optional<Obligacion> findByIdInScope(long organizationId, long consultorioId, long obligacionId);

	/** Varias obligaciones de la organizacion por id, en una consulta. Lo usa la liquidacion legible. */
	List<Obligacion> findAllDeLaOrganizacion(long organizationId, java.util.Collection<Long> ids);

	/**
	 * Las obligaciones vivas ya devengadas por esa prestacion, de cualquier responsable.
	 *
	 * <p>Es la idempotencia de RN-M18-001: una prestacion genera su deuda una sola vez. Hace falta
	 * porque el observador que devenga se ejecuta en el camino del cierre, y sin esta consulta un
	 * re-disparo chocaria contra el unique de V36 en vez de no hacer nada.
	 *
	 * <p><b>Desde AKINE F-4 mira todos los responsables, no solo el paciente.</b> Una prestacion
	 * cubierta devenga dos filas: si el re-disparo preguntara solo por el paciente, una sesion que
	 * devengo financiador y coseguro no veria nada que la frene y agregaria una particular encima.
	 */
	List<Obligacion> findDeLaSesion(long sesionId);

	/**
	 * Cuantas sesiones distintas de la persona ya devengaron parte del financiador bajo ese plan
	 * entre {@code desde} (incluido) y {@code hasta} (excluido). Es el contador del tope mensual
	 * del convenio: cuenta en TODAS las sedes, porque el tope es del plan y no de la sede. Las
	 * anuladas no cuentan.
	 */
	long contarSesionesCubiertas(
			long organizationId, long personaId, long planId, Instant desde, Instant hasta);

	/**
	 * La obligacion viva devengada por la venta de ese pase (AKINE-08.06). Es la idempotencia de
	 * RF-M18-009 del lado de {@code billing}: un reintento de la venta no devenga dos veces.
	 */
	Optional<Obligacion> findDeLaVenta(long organizationId, long paseId);

	/**
	 * La obligacion viva —no anulada, sin baja— devengada por esa asistencia a clase (U-39,
	 * RF-M18-008). Lectura consistente, sin lock: es la idempotencia del re-devengo, y dos registros
	 * de la misma asistencia ya los serializa la {@code @Version} de la asistencia.
	 */
	Optional<Obligacion> findVivaDeLaAsistencia(long organizationId, long asistenciaId);

	/**
	 * {@link #findVivaDeLaAsistencia} con {@code FOR UPDATE}, para anularla: un cobro que imputa a la
	 * vez espera, y la decision "tiene cobros o no" se toma sobre el saldo actual.
	 */
	Optional<Obligacion> lockVivaDeLaAsistencia(long organizationId, long asistenciaId);

	/** Las obligaciones vivas de las asistencias de una clase, con {@code FOR UPDATE} (RF-M28-006). */
	List<Obligacion> lockVivasDeLaClase(long organizationId, long claseId);

	/**
	 * De esos pases, los que tienen la obligacion viva de su venta con cobros imputados: no anulada
	 * y con saldo distinto del importe original.
	 */
	List<Long> ventasConCobros(long organizationId, Collection<Long> paseIds);

	Obligacion saveAndFlush(Obligacion obligacion);

	/**
	 * La cuenta corriente <b>del paciente</b> en la organizacion (RF-M18-003): solo lo que debe el
	 * paciente, de la mas reciente a la mas vieja.
	 *
	 * <p><b>Excluye la parte del financiador, a proposito (AKINE F-4).</b> La persona de esas filas
	 * es el paciente atendido, pero quien debe es la obra social: la pantalla de cuenta corriente
	 * y el resumen del Paciente 360 suman este saldo, y con ellas adentro le dirian a alguien que
	 * debe la cuota de su obra social. La deuda del financiador se lee por M21 (bandeja y cuenta
	 * corriente del financiador).
	 */
	List<Obligacion> findDeLaPersona(long organizationId, long personaId);

	/**
	 * Quienes deben como pacientes en la organizacion, el que mas debe primero: una fila por persona
	 * (y moneda) con la suma de sus deudas abiertas. Mismo criterio que {@link #findDeLaPersona}
	 * —sin la parte del financiador ni las dadas de baja— y, como la cuenta corriente, sin las
	 * anuladas ni las saldadas. Solo lectura; la usa el asistente.
	 */
	List<DeudorDelPaciente> findDeudoresDelPaciente(long organizationId);

	List<DeudorDelPaciente> findDeudoresPorSede(long organizationId, Long consultorioId);

	/**
	 * Las prestaciones que se le pueden reclamar a un financiador en un periodo (RF-M21-001).
	 *
	 * <p>Filtra por {@code responsable = FINANCIADOR}, saldo positivo, estado cobrable y que no
	 * esten vivas en ningun lote —lo que deja afuera las ya presentadas sin tener que consultarlo
	 * despues, fila por fila—.
	 *
	 * <p>Hasta AKINE F-4 devolvia lista vacia en cualquier despliegue real: nada devengaba
	 * obligaciones con responsable {@code FINANCIADOR}. Desde F-4 las devenga
	 * {@code ObligacionDevengador} al cerrar una sesion cubierta por un convenio.
	 *
	 * <p>{@code desde}/{@code hasta} recortan {@code devengada_en} en el rango semiabierto
	 * {@code [desde, hasta)}: son los limites del periodo en el dia de la sede, ya convertidos a
	 * instantes. {@code null} no filtra.
	 */
	List<Obligacion> findElegiblesParaPresentar(
			long organizationId, long consultorioId, long financiadorId,
			Instant desde, Instant hasta, int limite, int desplazamiento);

	/**
	 * Lo que ese financiador debe y todavia no esta en ninguna liquidacion viva, en toda la
	 * organizacion (V59): una fila con la suma de saldos y la cantidad de prestaciones.
	 */
	List<Object[]> resumirSinPresentarDelFinanciador(long organizationId, long financiadorId);

	/**
	 * Lo mismo que {@link #resumirSinPresentarDelFinanciador}, para todos los financiadores a la vez:
	 * una fila por financiador con {@code [financiador_id, suma de saldos, cantidad]}.
	 */
	List<Object[]> resumirSinPresentarPorFinanciador(long organizationId);
}
