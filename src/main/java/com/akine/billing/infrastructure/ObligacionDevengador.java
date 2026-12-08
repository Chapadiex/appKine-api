package com.akine.billing.infrastructure;

import com.akine.billing.application.AuditoriaDeObligacion;
import com.akine.billing.application.CotizadorDeAtencion;
import com.akine.billing.application.CotizadorDeAtencion.Cubierta;
import com.akine.billing.domain.ConceptoObligacion;
import com.akine.billing.domain.Obligacion;
import com.akine.billing.domain.Responsable;
import com.akine.billing.domain.SnapshotDeConvenio;
import com.akine.billing.domain.port.ObligacionRepositoryPort;
import com.akine.contracting.spi.ArancelCongelado;
import com.akine.contracting.spi.ArancelDirectory;
import com.akine.contracting.spi.Coseguro;
import com.akine.billing.domain.exception.PracticaSinArancelException;
import com.akine.encounter.spi.CierreDeSesionObserver;
import com.akine.encounter.spi.PrecioParticularDelCierre;
import com.akine.encounter.spi.SesionCerrada;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ZonaDeSede;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * Convierte el cierre de una atencion en la deuda que le corresponde (RF-M18-001, RF-M18-002,
 * RN-M18-001, RN-M18-002).
 *
 * <p>La direccion de la dependencia es {@code billing -> encounter}: {@code encounter} declara el
 * contrato y no sabe que existe este bean. Poner la llamada al reves —que la sesion invoque a
 * facturacion— haria que el modulo clinico dependa del economico, que es exactamente el acoplamiento
 * que el UML de 2019 tenia y que el modelo actual deshace.
 *
 * <h2>Que se devenga (AKINE F-4). Diseno: docs/diseno/AKINE-F-4-obligacion-financiador.md</h2>
 *
 * <pre>
 *   1. sin asistencia                         -&gt; nada
 *   2. la sesion ya tiene deuda               -&gt; nada (idempotencia por hecho de origen)
 *   3. atencion de un participante de clase   -&gt; PARTICULAR al precio de la oferta grupal
 *                                                (V83: una clase nunca va a la obra social)
 *   4. la oferta no admite obra social, o la recepcion del turno se resolvio como
 *      Particular (E-7, RF-M08-007)          -&gt; PARTICULAR
 *   5. la practica del turno (V83) con cobertura aplicable (B-2) y arancel congelado
 *                                             -&gt; FINANCIADOR (importe_financiador)
 *                                                + COSEGURO  arancel - B, cada una si es &gt; 0
 *   6. ninguna                                -&gt; PARTICULAR (arancel de la practica; sin
 *                                                arancel, 409 practica-sin-arancel)
 * </pre>
 *
 * <p>Las tecnicas realizadas en la atencion no se cobran nunca: se cobra la practica del turno,
 * que llega en {@link SesionCerrada#practicaId()}.
 *
 * <p><b>Una obligacion por responsable y por sesion, no una por practica.</b> No hay RF que diga si
 * el financiador paga por sesion o por practica; se toma la mas conservadora: facturar de mas a un
 * financiador es un debito en cada lote, facturar de menos es plata que se reclama despues. Es
 * decision a revisar, y cambiarla cambia el unique de V36.
 *
 * <h2>Las reglas de 07.01 que siguen</h2>
 *
 * <ol>
 *   <li><b>Sin asistencia no hay deuda.</b> Una ausencia no es una prestacion, y cobrar un no-show
 *       es una politica de centro que no existe.</li>
 *   <li><b><s>Sin precio no hay deuda particular.</s> Reemplazada por DP-17 (AKINE E-7b): toda
 *       prestacion cerrada genera deuda.</b> Si la deuda del paciente es el precio particular y la
 *       practica no tiene arancel, el cierre se bloquea con 409 {@code practica-sin-arancel} (V83;
 *       antes {@code oferta-sin-precio}). Se valida antes de numerar, cuando {@code encounter}
 *       pregunta por {@link #exigePrecioParticular}; aca queda tambien como red (ver
 *       {@code devengarParticular}).</li>
 *   <li><b>Un observador que falla hace fallar el cierre</b> (contrapartida asumida en 07.01 y que
 *       F-4 mantiene). Por eso, salvo la practica sin arancel, <b>ningun desenlace de negocio
 *       lanza</b>: sin cobertura, sin convenio o sin regla, el devengo cae a particular. Lo demas
 *       que propaga es un fallo tecnico, que tiene que revertir el cierre entero.</li>
 * </ol>
 */
@Component
public class ObligacionDevengador implements CierreDeSesionObserver, PrecioParticularDelCierre {

	private static final Logger log = LoggerFactory.getLogger(ObligacionDevengador.class);

	private final ObligacionRepositoryPort obligaciones;
	private final ArancelDirectory aranceles;
	private final ConsultorioDirectory consultorios;
	private final AuditoriaDeObligacion auditoria;
	private final CotizadorDeAtencion cotizador;

	public ObligacionDevengador(
			ObligacionRepositoryPort obligaciones,
			ArancelDirectory aranceles,
			ConsultorioDirectory consultorios,
			AuditoriaDeObligacion auditoria,
			CotizadorDeAtencion cotizador) {

		this.obligaciones = obligaciones;
		this.aranceles = aranceles;
		this.consultorios = consultorios;
		this.auditoria = auditoria;
		this.cotizador = cotizador;
	}

	@Override
	public void alCerrar(SesionCerrada cierre) {
		if (!cierre.asistio()) {
			log.info("Sesion cerrada sin asistencia: no se devenga deuda. sesionId={}", cierre.sesionId());
			return;
		}
		// Cualquier responsable, no solo el paciente: ver ObligacionRepositoryPort#findDeLaSesion.
		if (!obligaciones.findDeLaSesion(cierre.sesionId()).isEmpty()) {
			return;
		}

		if (cierre.esDeOrigenGrupal()) {
			// V83 (decision del usuario del 07/12): una clase nunca va a la obra social. La atencion
			// clinica de un participante devenga particular, al precio de la oferta grupal.
			devengarParticularDeClase(cierre);
			return;
		}
		Optional<Cubierta> cubierta = cubiertaQueCorresponde(cierre);
		if (cubierta.isPresent()) {
			devengarPorConvenio(cierre, cubierta.get());
		} else {
			devengarParticular(cierre);
		}
	}

	/**
	 * DP-17 (AKINE E-7b): la regla con la que {@code encounter} decide, ANTES de numerar, si el
	 * cierre necesita precio particular. Es la misma que usa {@link #alCerrar} para elegir entre
	 * convenio y particular —{@link #cubiertaQueCorresponde}—, y por eso vive en este bean.
	 *
	 * <p>V83: en una individual el precio particular es el arancel de la practica del turno, no el
	 * de la oferta. Si hace falta y no esta, se lanza aca mismo el 409 {@code practica-sin-arancel}
	 * —antes de numerar— en vez de responder {@code true}, que {@code encounter} traduce al
	 * {@code oferta-sin-precio} de antes. Una practica sin cargo bajo el convenio (total cero) no
	 * exige precio: hay cobertura y la deuda es cero por convenio, no por falta de un dato.
	 *
	 * @throws PracticaSinArancelException si la individual se cobra particular y su practica no
	 *                                     tiene arancel
	 */
	@Override
	public boolean exigePrecioParticular(SesionCerrada cierreSinNumero) {
		// AKINE-08.05: la atencion de un participante de clase sin precio no devenga (ver
		// devengarParticularDeClase): bloquear su cierre clinico por eso seria DP-06 al reves.
		if (!cierreSinNumero.asistio() || cierreSinNumero.esDeOrigenGrupal()
				|| cubiertaQueCorresponde(cierreSinNumero).isPresent()) {
			return false;
		}
		if (arancelParticular(cierreSinNumero).isEmpty()) {
			throw new PracticaSinArancelException(cierreSinNumero.practicaId(),
					diaLocalDeLaSede(cierreSinNumero));
		}
		return false;
	}

	/** V83: el arancel de la practica del turno, que es el precio particular de la individual. */
	private Optional<BigDecimal> arancelParticular(SesionCerrada cierre) {
		if (cierre.practicaId() == null) {
			return Optional.empty();
		}
		return cotizador.arancelParticular(cierre.organizationId(), cierre.consultorioId(),
				cierre.practicaId(), diaLocalDeLaSede(cierre));
	}

	/**
	 * La cobertura por la que se devenga, o vacio si la deuda del paciente es el precio particular.
	 *
	 * <p>AKINE E-7 (RF-M08-007, confirmado por DP-17): la recepcion resuelta como Particular manda
	 * sobre el convenio —ni se busca cobertura—, igual que una oferta que no admite obra social.
	 */
	private Optional<Cubierta> cubiertaQueCorresponde(SesionCerrada cierre) {
		return cierre.ofertaAdmiteObraSocial() && !cierre.particularPorRecepcion()
				&& cierre.practicaId() != null
				? cubierta(cierre)
				: Optional.empty();
	}

	// =================================================================================
	// Particular: 07.01, con la regla 2 reemplazada por DP-17
	// =================================================================================

	private void devengarParticular(SesionCerrada cierre) {
		Optional<CotizadorDeAtencion.PrecioParticular> arancel = cierre.practicaId() == null
				? Optional.empty()
				: cotizador.precioParticular(cierre.organizationId(), cierre.consultorioId(),
						cierre.practicaId(), diaLocalDeLaSede(cierre));
		if (arancel.isEmpty()) {
			// DP-17: en el flujo normal el cierre ya pregunto exigePrecioParticular y respondio
			// 409 antes de numerar. Se llega si la oferta tenia precio (encounter no pregunta) o
			// si una lectura viva cambio en el medio. Se lanza el mismo 409: revierte el cierre
			// entero en vez de dejar una prestacion sin deuda, que es justo lo que DP-17 prohibe.
			throw new PracticaSinArancelException(cierre.practicaId(), diaLocalDeLaSede(cierre));
		}
		// La moneda es la del arancel: una practica de la sede no tiene precio ni moneda propios.
		guardarParticular(cierre, arancel.get().importe(), arancel.get().moneda());
	}

	/**
	 * La atencion clinica de un participante de clase: siempre particular, al precio de la oferta
	 * grupal. Sin precio no se devenga y no se bloquea el cierre: la clase se cobra por su esquema
	 * (pase, abono, clase) sobre la asistencia.
	 */
	private void devengarParticularDeClase(SesionCerrada cierre) {
		BigDecimal precio = cierre.precioDeLaOferta();
		if (precio == null || precio.signum() <= 0) {
			log.info("Sesion de clase sin precio de la oferta: no se devenga particular. "
					+ "sesionId={} claseId={}", cierre.sesionId(), cierre.claseId());
			return;
		}
		guardarParticular(cierre, precio, cierre.moneda());
	}

	private void guardarParticular(SesionCerrada cierre, BigDecimal precio, String moneda) {
		Obligacion obligacion = obligaciones.save(new Obligacion(
				cierre.organizationId(),
				cierre.consultorioId(),
				cierre.sesionId(),
				cierre.personaId(),
				Responsable.PACIENTE,
				precio,
				moneda,
				cierre.ofertaId(),
				nombre(cierre),
				cierre.cerradaEn()));
		auditoria.devengada(obligacion, cierre.cerradaPorCuentaId(), cierre.cerradaEn());

		log.info("Obligacion devengada: obligacionId={} sesionId={} personaId={} concepto=PARTICULAR "
						+ "importe={} {}",
				obligacion.getId(), cierre.sesionId(), cierre.personaId(), precio, moneda);
	}

	// =================================================================================
	// Convenio: la parte del financiador y el coseguro, de un arancel congelado
	// =================================================================================

	private void devengarPorConvenio(SesionCerrada cierre, Cubierta cubierta) {
		ArancelCongelado arancel = cubierta.arancel();
		// V83: A es el arancel de la practica y el coseguro (A - B) ya viene calculado por la misma
		// regla que muestra la pantalla Coberturas. El total del snapshot es B + coseguro, asi las
		// partes siguen sumando.
		BigDecimal financiador = arancel.importeFinanciador();
		BigDecimal coseguro = arancel.porRegla()
				? arancel.coseguro()
				: Coseguro.de(arancel.importeTotal(), financiador);
		SnapshotDeConvenio snapshot = new SnapshotDeConvenio(
				arancel.convenioId(),
				arancel.convenioCodigo(),
				arancel.convenioNombre(),
				arancel.planId(),
				arancel.arancelId(),
				arancel.practicaId(),
				cubierta.cobertura().coberturaId(),
				financiador.add(coseguro),
				financiador,
				coseguro,
				arancel.requeriaOrden(),
				arancel.requeriaAutorizacion(),
				arancel.requeriaCredencial(),
				cubierta.cobertura().credencialVencida(),
				arancel.vigenteEl(),
				arancel.capturadoEl(),
				arancel.reglaId());

		if (snapshot.importeTotal().signum() == 0) {
			// A y B en cero: nadie debe nada, y devengar una particular encima seria cobrarle al
			// paciente lo que el convenio dice que no se cobra.
			log.info("Practica sin cargo bajo el convenio: no se devenga deuda. sesionId={} "
					+ "convenioId={} arancelId={}", cierre.sesionId(), arancel.convenioId(),
					arancel.arancelId());
			return;
		}

		devengarParte(cierre, ConceptoObligacion.FINANCIADOR, arancel.financiadorId(), cubierta,
				snapshot);
		devengarParte(cierre, ConceptoObligacion.COSEGURO, null, cubierta, snapshot);
	}

	/** Una parte en cero no genera fila: V36 no admite deudas de cero. */
	private void devengarParte(
			SesionCerrada cierre, ConceptoObligacion concepto, Long financiadorId,
			Cubierta cubierta, SnapshotDeConvenio snapshot) {

		BigDecimal parte = snapshot.parteDe(concepto);
		if (parte.signum() <= 0) {
			return;
		}
		Obligacion obligacion = obligaciones.save(Obligacion.porConvenio(
				cierre.organizationId(),
				cierre.consultorioId(),
				cierre.sesionId(),
				cierre.personaId(),
				concepto,
				financiadorId,
				cubierta.arancel().moneda(),
				cierre.ofertaId(),
				nombre(cierre),
				cierre.cerradaEn(),
				snapshot,
				// V83: la practica que se cobra es la del turno, que es la de la oferta. La alerta
				// de DP-11 (practica realizada que la oferta no declara) ya no puede darse.
				false));
		auditoria.devengada(obligacion, cierre.cerradaPorCuentaId(), cierre.cerradaEn());

		log.info("Obligacion devengada: obligacionId={} sesionId={} personaId={} concepto={} "
						+ "financiadorId={} convenioId={} importe={} {}",
				obligacion.getId(), cierre.sesionId(), cierre.personaId(), concepto, financiadorId,
				snapshot.convenioId(), parte, cubierta.arancel().moneda());
	}

	// =================================================================================
	// Que practica y que cobertura: la regla vive en CotizadorDeAtencion
	// =================================================================================

	/**
	 * La primera cobertura aplicable de la practica del turno con un arancel que se pueda congelar,
	 * sin el tope del mes alcanzado. La regla —la elegida primero, el tope— es
	 * {@link CotizadorDeAtencion#resolver}, la misma con la que el asistente cotiza; el congelado
	 * es de este bean, que es quien guarda la copia.
	 *
	 * <p>{@code aplicables} es una lectura viva y {@code congelar} otra: si entre las dos alguien
	 * da de baja el arancel, {@code congelar} devuelve vacio y se prueba la siguiente. En el peor
	 * caso se cae a particular. Nunca se lanza: ver la regla 3 de la cabecera.
	 */
	private Optional<Cubierta> cubierta(SesionCerrada cierre) {
		LocalDate dia = diaLocalDeLaSede(cierre);
		CotizadorDeAtencion.Resolucion resolucion = cotizador.resolver(
				cierre.organizationId(), cierre.consultorioId(), cierre.personaId(), cierre.ofertaId(),
				cierre.practicaId(), cierre.coberturaElegidaId(), dia,
				(cobertura, practicaId) -> aranceles.congelar(
						cierre.organizationId(), cierre.consultorioId(),
						cobertura.referencia().financiadorId(), cobertura.referencia().planId(),
						practicaId, cierre.ofertaId(), dia));
		resolucion.topes().stream().filter(CotizadorDeAtencion.TopeEvaluado::alcanzado).forEach(t ->
				log.info("Tope de sesiones del mes alcanzado: la sesion no se cubre por el plan. "
								+ "sesionId={} personaId={} planId={} usadas={} tope={}",
						cierre.sesionId(), cierre.personaId(), t.cobertura().referencia().planId(),
						t.usadas(), t.tope()));
		Optional<Cubierta> cubierta = resolucion.cubierta();
		cubierta.ifPresent(c -> {
			if (cierre.coberturaElegidaId() != null
					&& c.cobertura().coberturaId() != cierre.coberturaElegidaId()) {
				log.warn("La cobertura elegida {} no aplica al cierre de la sesion {}: se devenga por "
								+ "la cobertura {}",
						cierre.coberturaElegidaId(), cierre.sesionId(), c.cobertura().coberturaId());
			}
		});
		return cubierta;
	}

	/**
	 * El dia del calendario en que ocurrio el cierre, en la zona de la sede. Mismo criterio que el
	 * consumo de autorizaciones (C-4): la vigencia de un convenio es un dia, y resolverla en UTC
	 * corre el dia despues de las 21 h. Si la sede no resuelve se cae a UTC y se deja dicho.
	 */
	private LocalDate diaLocalDeLaSede(SesionCerrada cierre) {
		return LocalDate.ofInstant(cierre.cerradaEn(), zonaDeLaSede(cierre));
	}

	private ZoneId zonaDeLaSede(SesionCerrada cierre) {
		return consultorios.find(cierre.organizationId(), cierre.consultorioId())
				.map(ZonaDeSede::de)
				.orElseGet(() -> {
					log.warn("Sede no resoluble al devengar: se usa UTC. sesionId={} "
							+ "consultorioId={}", cierre.sesionId(), cierre.consultorioId());
					return ZoneOffset.UTC;
				});
	}

	private static String nombre(SesionCerrada cierre) {
		return "Sesion " + cierre.numeroSesion();
	}
}
