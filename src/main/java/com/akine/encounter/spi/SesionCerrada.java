package com.akine.encounter.spi;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

/**
 * El hecho de que una atencion se cerro, para quien tenga que reaccionar.
 *
 * <p>Lleva lo minimo que un consumidor necesita sin obligarlo a leer la sesion: quien, donde, que
 * se presto y si el paciente vino. <b>No lleva nada clinico</b> —ni el motivo, ni la evaluacion, ni
 * la nota— porque quien reacciona a un cierre hoy es el modulo economico, y la deuda no necesita
 * saber que le duele al paciente. Agregarlo "por si acaso" filtraria datos clinicos a un modulo que
 * no tiene permiso para verlos.
 *
 * <p><b>Se agranda cuando a un consumidor le falta un dato; no se le abre {@code domain}.</b> Es
 * lo que hizo AKINE-04.05 con {@link #cerradaPorCuentaId}: el consumo de autorizaciones tiene que
 * dejar asentado quien produjo el hecho, y la alternativa —que {@code person} leyera la sesion—
 * habria significado importar {@code encounter.domain} desde otro modulo. El criterio de arriba
 * sigue valiendo: se agrega lo que el consumidor NECESITA, nunca "por si acaso", y nada clinico.
 *
 * @param asistio            {@code false} si el paciente no vino. Decide si hubo prestacion
 * @param cerradaPorCuentaId cuenta que cerro la atencion. Es dato de AUTORIA del hecho, no
 *                           clinico: dice quien apreto el boton, no que escribio
 * @param practicasRealizadas ids de las practicas de M06 efectivamente aplicadas en la atencion
 *                           (AKINE-06.04). <b>Vacio significa "no se sabe", NO "ninguna"</b>: ver
 *                           abajo
 * @param casoId             caso clinico de la sesion, o {@code null} si la sesion no tiene caso
 *                           (AKINE C-4). Lo necesita el consumo de autorizaciones para no gastar
 *                           una autorizacion atada a otro caso (RF-M17-007). Es un id, no dato
 *                           clinico
 * @param ofertaAdmiteObraSocial si la oferta se le puede facturar a un financiador (M27,
 *                           AKINE F-4). Se lee en el mismo punto que el precio y por la misma
 *                           razon: dos observadores no pueden ver dos ofertas distintas.
 *                           {@code false} en las formas anteriores a F-4, que no buscan cobertura
 * @param turnoId            turno del que salio la atencion, o {@code null} si se atendio sin
 *                           turno (AKINE E-6). Lo necesita billing para imputar el prepago que la
 *                           recepcion de ese turno tomo como anticipo. Es un id administrativo, no
 *                           dato clinico
 * @param particularPorRecepcion {@code true} si la recepcion de ese turno se resolvio como
 *                           Particular (RF-M13-005, RF-M08-007; AKINE E-7). Manda sobre la
 *                           cobertura: el devengo no busca convenio y el consumo no gasta
 *                           autorizacion. {@code false} sin turno, sin recepcion o con cobertura,
 *                           y en las formas anteriores a E-7: ahi nada cambia
 * @param claseId            clase programada de la que salio la atencion, o {@code null} si no es
 *                           de origen grupal (AKINE-08.05). Es un id administrativo, no dato
 *                           clinico. Lo necesita {@code billing}: la economia de una clase la
 *                           resuelve su esquema de cobro (pase, abono, clase), y devengar el particular en el
 *                           cierre de cada Sesion cobraria dos veces la misma clase. Ver
 *                           {@link #esDeOrigenGrupal()}
 * @param coberturaElegidaId cobertura con la que se eligio atender (recepcion o reserva), o
 *                           {@code null} si no se eligio. El devengo la prueba primero, para que la
 *                           deuda del financiador no salga a nombre de otra obra social
 */
public record SesionCerrada(
		long sesionId,
		long organizationId,
		long consultorioId,
		long personaId,
		long ofertaId,
		int numeroSesion,
		boolean asistio,
		Instant cerradaEn,
		Long cerradaPorCuentaId,
		BigDecimal precioDeLaOferta,
		String moneda,
		Set<Long> practicasRealizadas,
		Long casoId,
		boolean ofertaAdmiteObraSocial,
		Long turnoId,
		boolean particularPorRecepcion,
		Long claseId,
		Long coberturaElegidaId,
		Long practicaId) {

	/**
	 * <b>AKINE-06.04 agrega {@code practicasRealizadas}, y es lo que cierra el defecto que 04.05
	 * dejo declarado.</b>
	 *
	 * <p>Hasta 06.04 el consumo de autorizaciones elegia "la que vence antes" sin mirar la
	 * practica, porque no habia forma de saber que se aplico: <b>podia gastar la autorizacion
	 * equivocada</b> —una unidad de fonoaudiologia por una sesion de kinesiologia—, comiendole al
	 * paciente unidades que iba a necesitar y presentandole al financiador algo que no ocurrio.
	 *
	 * <p><b>No es dato clinico</b> y por eso puede viajar por aca: un id de practica dice que
	 * prestacion se facturo, no que le duele al paciente. Es el mismo criterio con el que
	 * {@link #ofertaId} ya viajaba.
	 *
	 * <p><b>Vacio significa "no se sabe", no "ninguna", y la diferencia es la etapa entera.</b>
	 * Son vacias <b>todas</b> las sesiones anteriores a 06.04 y tambien las de ofertas que no
	 * registran practicas —una consulta, una evaluacion inicial—. Un consumidor que tratara el
	 * vacio como "ninguna practica" dejaria de consumir autorizaciones en todo el sistema, que es
	 * peor que el defecto que esta etapa corrige. Ante el vacio se conserva el comportamiento
	 * anterior.
	 */
	public SesionCerrada {
		practicasRealizadas = practicasRealizadas == null ? Set.of() : Set.copyOf(practicasRealizadas);
	}

	/** Sin practica que se cobra: la Tarea 5 la completa desde el turno (V83). */
	public SesionCerrada(long sesionId, long organizationId, long consultorioId, long personaId, long ofertaId,
			int numeroSesion, boolean asistio, Instant cerradaEn, Long cerradaPorCuentaId,
			BigDecimal precioDeLaOferta, String moneda, Set<Long> practicasRealizadas, Long casoId,
			boolean ofertaAdmiteObraSocial, Long turnoId, boolean particularPorRecepcion, Long claseId,
			Long coberturaElegidaId) {
		this(sesionId, organizationId, consultorioId, personaId, ofertaId, numeroSesion, asistio, cerradaEn,
				cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas, casoId, ofertaAdmiteObraSocial,
				turnoId, particularPorRecepcion, claseId, coberturaElegidaId, null);
	}

	/**
	 * El mismo hecho con el numero de sesion puesto. AKINE E-7b: el cierre arma el hecho ANTES de
	 * pedir el numero —para validar el precio con lo mismo que despues ven los observadores— y lo
	 * completa recien despues de numerar.
	 */
	public SesionCerrada conNumeroSesion(int numero) {
		return new SesionCerrada(sesionId, organizationId, consultorioId, personaId, ofertaId, numero,
				asistio, cerradaEn, cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas,
				casoId, ofertaAdmiteObraSocial, turnoId, particularPorRecepcion, claseId,
				coberturaElegidaId, practicaId);
	}

	/**
	 * {@code true} si la atencion salio de una clase grupal (AKINE-08.05). Hoy decide que el
	 * cierre sin cobertura NO devengue particular (con cobertura devenga por convenio): ver
	 * {@link #claseId} y U-42 en {@code docs/fases/decisiones-pendientes.md}.
	 */
	public boolean esDeOrigenGrupal() {
		return claseId != null;
	}

	/** Sin la cobertura elegida: la forma anterior a la simplificacion de obras sociales. */
	@SuppressWarnings("java:S107")
	public SesionCerrada(
			long sesionId,
			long organizationId,
			long consultorioId,
			long personaId,
			long ofertaId,
			int numeroSesion,
			boolean asistio,
			Instant cerradaEn,
			Long cerradaPorCuentaId,
			BigDecimal precioDeLaOferta,
			String moneda,
			Set<Long> practicasRealizadas,
			Long casoId,
			boolean ofertaAdmiteObraSocial,
			Long turnoId,
			boolean particularPorRecepcion,
			Long claseId) {
		this(sesionId, organizationId, consultorioId, personaId, ofertaId, numeroSesion, asistio,
				cerradaEn, cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas, casoId,
				ofertaAdmiteObraSocial, turnoId, particularPorRecepcion, claseId, null);
	}

	/** Sin el origen grupal: la forma anterior a AKINE-08.05. */
	@SuppressWarnings("java:S107")
	public SesionCerrada(
			long sesionId,
			long organizationId,
			long consultorioId,
			long personaId,
			long ofertaId,
			int numeroSesion,
			boolean asistio,
			Instant cerradaEn,
			Long cerradaPorCuentaId,
			BigDecimal precioDeLaOferta,
			String moneda,
			Set<Long> practicasRealizadas,
			Long casoId,
			boolean ofertaAdmiteObraSocial,
			Long turnoId,
			boolean particularPorRecepcion) {
		this(sesionId, organizationId, consultorioId, personaId, ofertaId, numeroSesion, asistio,
				cerradaEn, cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas, casoId,
				ofertaAdmiteObraSocial, turnoId, particularPorRecepcion, null);
	}

	/** Sin la modalidad de la recepcion: la forma anterior a AKINE E-7. */
	@SuppressWarnings("java:S107")
	public SesionCerrada(
			long sesionId,
			long organizationId,
			long consultorioId,
			long personaId,
			long ofertaId,
			int numeroSesion,
			boolean asistio,
			Instant cerradaEn,
			Long cerradaPorCuentaId,
			BigDecimal precioDeLaOferta,
			String moneda,
			Set<Long> practicasRealizadas,
			Long casoId,
			boolean ofertaAdmiteObraSocial,
			Long turnoId) {
		this(sesionId, organizationId, consultorioId, personaId, ofertaId, numeroSesion, asistio,
				cerradaEn, cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas, casoId,
				ofertaAdmiteObraSocial, turnoId, false);
	}

	/** Sin turno: la forma anterior a AKINE E-6. */
	@SuppressWarnings("java:S107")
	public SesionCerrada(
			long sesionId,
			long organizationId,
			long consultorioId,
			long personaId,
			long ofertaId,
			int numeroSesion,
			boolean asistio,
			Instant cerradaEn,
			Long cerradaPorCuentaId,
			BigDecimal precioDeLaOferta,
			String moneda,
			Set<Long> practicasRealizadas,
			Long casoId,
			boolean ofertaAdmiteObraSocial) {
		this(sesionId, organizationId, consultorioId, personaId, ofertaId, numeroSesion, asistio,
				cerradaEn, cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas, casoId,
				ofertaAdmiteObraSocial, null);
	}

	/** Sin caso: la forma anterior a AKINE C-4. */
	@SuppressWarnings("java:S107")
	public SesionCerrada(
			long sesionId,
			long organizationId,
			long consultorioId,
			long personaId,
			long ofertaId,
			int numeroSesion,
			boolean asistio,
			Instant cerradaEn,
			Long cerradaPorCuentaId,
			BigDecimal precioDeLaOferta,
			String moneda,
			Set<Long> practicasRealizadas) {
		this(sesionId, organizationId, consultorioId, personaId, ofertaId, numeroSesion, asistio,
				cerradaEn, cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas, null);
	}

	/** Con caso y sin el dato de obra social: la forma anterior a AKINE F-4. */
	@SuppressWarnings("java:S107")
	public SesionCerrada(
			long sesionId,
			long organizationId,
			long consultorioId,
			long personaId,
			long ofertaId,
			int numeroSesion,
			boolean asistio,
			Instant cerradaEn,
			Long cerradaPorCuentaId,
			BigDecimal precioDeLaOferta,
			String moneda,
			Set<Long> practicasRealizadas,
			Long casoId) {
		this(sesionId, organizationId, consultorioId, personaId, ofertaId, numeroSesion, asistio,
				cerradaEn, cerradaPorCuentaId, precioDeLaOferta, moneda, practicasRealizadas, casoId,
				false);
	}
}
