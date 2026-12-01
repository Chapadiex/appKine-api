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
import com.akine.encounter.spi.CierreDeSesionObserver;
import com.akine.encounter.spi.OfertaSinPrecioException;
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
 *   3. la oferta no admite obra social, o la recepcion del turno se resolvio como
 *      Particular (E-7, RF-M08-007)          -&gt; PARTICULAR
 *   4. practicas candidatas (DP-11)
 *   5. primera practica con cobertura aplicable (B-2) y arancel congelado
 *                                             -&gt; FINANCIADOR (importe_financiador)
 *                                                + COSEGURO  max(precio de la oferta - B, 0),
 *                                                cada una si es &gt; 0 (V39)
 *   6. ninguna                                -&gt; PARTICULAR (precio de la oferta, como 07.01)
 * </pre>
 *
 * <p><b>B-3:</b> el arancel se resuelve CON la oferta de la sesion: si el convenio pacto un arancel
 * especifico para esa oferta (RF-M16-008), manda sobre el general de la practica, y el snapshot
 * congela ese. El precio particular es el vigente el dia del cierre (RF-M16-009), y lo trae
 * {@code encounter} en {@link SesionCerrada#precioDeLaOferta()}.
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
 *       oferta no lo tiene ese dia, el cierre se bloquea con 409 {@code oferta-sin-precio}. Lo
 *       valida {@code encounter} antes de numerar, preguntandole a este mismo bean por
 *       {@link #exigePrecioParticular}; aca queda solo como red (ver {@code devengarParticular}).
 *       La parte del convenio no necesita el precio de la oferta: sale del arancel.</li>
 *   <li><b>Un observador que falla hace fallar el cierre</b> (contrapartida asumida en 07.01 y que
 *       F-4 mantiene). Por eso <b>ningun desenlace de negocio lanza</b>: sin cobertura, sin
 *       convenio, sin arancel o sin practica, el devengo cae a particular. Lo unico que propaga es
 *       un fallo tecnico, que tiene que revertir el cierre entero.</li>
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

		Optional<Cubierta> cubierta = cubiertaQueCorresponde(cierre);
		if (cubierta.isPresent()) {
			// AKINE-08.05 + RF-M21-009: tambien la atencion de un participante de clase, que asi
			// entra sola a la bandeja de presentaciones con su renglon por paciente (CA-M21-009-06).
			devengarPorConvenio(cierre, cubierta.get());
		} else if (cierre.esDeOrigenGrupal()) {
			// AKINE-08.05 (U-42): sin cobertura, la atencion grupal NO devenga particular. La clase
			// se cobra por su esquema —pase, abono, clase— sobre la ASISTENCIA (08.06 a 08.08), y
			// devengar tambien aca cobraria dos veces la misma clase.
			log.info("Sesion de origen grupal sin cobertura: no se devenga particular (U-42). "
					+ "sesionId={} claseId={}", cierre.sesionId(), cierre.claseId());
		} else {
			devengarParticular(cierre);
		}
	}

	/**
	 * DP-17 (AKINE E-7b): la regla con la que {@code encounter} decide, ANTES de numerar, si el
	 * cierre necesita precio particular. Es la misma que usa {@link #alCerrar} para elegir entre
	 * convenio y particular —{@link #cubiertaQueCorresponde}—, y por eso vive en este bean: con dos
	 * reglas, una oferta sin precio podria pasar la validacion y caer igual a particular.
	 *
	 * <p>Una practica sin cargo bajo el convenio (total cero) no exige precio: hay cobertura y la
	 * deuda es cero por convenio, no por falta de un dato.
	 */
	@Override
	public boolean exigePrecioParticular(SesionCerrada cierreSinNumero) {
		// AKINE-08.05: sin deuda no hay precio que exigir. Bloquear el cierre clinico de una atencion
		// grupal por el precio de una deuda que no se va a devengar seria DP-06 al reves.
		// V66: si la practica tiene arancel propio, ese es el precio particular y la oferta no
		// necesita uno.
		return cierreSinNumero.asistio() && !cierreSinNumero.esDeOrigenGrupal()
				&& cubiertaQueCorresponde(cierreSinNumero).isEmpty()
				&& arancelParticular(cierreSinNumero).isEmpty();
	}

	/** V66: el arancel de la practica que se cobraria como particular, si la practica lo tiene. */
	private Optional<BigDecimal> arancelParticular(SesionCerrada cierre) {
		return cotizador.arancelParticular(cierre.organizationId(), cierre.consultorioId(),
				cierre.ofertaId(), cierre.practicasRealizadas(), diaLocalDeLaSede(cierre));
	}

	/**
	 * La cobertura por la que se devenga, o vacio si la deuda del paciente es el precio particular.
	 *
	 * <p>AKINE E-7 (RF-M08-007, confirmado por DP-17): la recepcion resuelta como Particular manda
	 * sobre el convenio —ni se busca cobertura—, igual que una oferta que no admite obra social.
	 */
	private Optional<Cubierta> cubiertaQueCorresponde(SesionCerrada cierre) {
		return cierre.ofertaAdmiteObraSocial() && !cierre.particularPorRecepcion()
				? cubierta(cierre)
				: Optional.empty();
	}

	// =================================================================================
	// Particular: 07.01, con la regla 2 reemplazada por DP-17
	// =================================================================================

	private void devengarParticular(SesionCerrada cierre) {
		BigDecimal precio = arancelParticular(cierre).orElse(cierre.precioDeLaOferta());
		if (precio == null || precio.signum() <= 0) {
			// DP-17: inalcanzable en el flujo normal —el cierre ya pregunto exigePrecioParticular
			// y, sin precio, respondio 409 antes de numerar—. Si se llega es porque una lectura
			// viva cambio entre la validacion y el devengo (un arancel dado de baja en el medio).
			// Se lanza el mismo 409: revierte el cierre entero en vez de dejar una prestacion sin
			// deuda, que es justo lo que DP-17 prohibe.
			throw new OfertaSinPrecioException(cierre.ofertaId(), diaLocalDeLaSede(cierre),
					OfertaSinPrecioException.Motivo.de(cierre));
		}

		Obligacion obligacion = obligaciones.save(new Obligacion(
				cierre.organizationId(),
				cierre.consultorioId(),
				cierre.sesionId(),
				cierre.personaId(),
				Responsable.PACIENTE,
				precio,
				cierre.moneda(),
				cierre.ofertaId(),
				nombre(cierre),
				cierre.cerradaEn()));
		auditoria.devengada(obligacion, cierre.cerradaPorCuentaId(), cierre.cerradaEn());

		log.info("Obligacion devengada: obligacionId={} sesionId={} personaId={} concepto=PARTICULAR "
						+ "importe={} {}",
				obligacion.getId(), cierre.sesionId(), cierre.personaId(), precio, cierre.moneda());
	}

	// =================================================================================
	// Convenio: la parte del financiador y el coseguro, de un arancel congelado
	// =================================================================================

	private void devengarPorConvenio(SesionCerrada cierre, Cubierta cubierta) {
		ArancelCongelado arancel = cubierta.arancel();
		// Obras sociales simples, paso 2: el coseguro es A - B, con A el precio de la oferta del
		// dia del cierre. El total del snapshot es B + coseguro, asi las partes siguen sumando.
		BigDecimal financiador = arancel.importeFinanciador();
		// V66: con una regla de cobertura, A es el arancel de la practica y el coseguro ya viene
		// calculado por la misma regla que muestra la pantalla Coberturas.
		BigDecimal coseguro = arancel.porRegla()
				? arancel.coseguro()
				: Coseguro.de(cierre.precioDeLaOferta(), financiador);
		if (!arancel.porRegla() && cierre.precioDeLaOferta() == null) {
			log.warn("La oferta no tiene precio el dia del cierre: coseguro en cero. sesionId={} "
					+ "ofertaId={}", cierre.sesionId(), cierre.ofertaId());
		}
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

		if (cubierta.alertaPracticaNoHabilitada()) {
			// DP-11: alerta, nunca rechazo. Queda ademas en la fila, que es donde se ve.
			log.warn("Practica facturada que la oferta no declara: sesionId={} ofertaId={} "
					+ "practicaId={}", cierre.sesionId(), cierre.ofertaId(), arancel.practicaId());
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
				cubierta.alertaPracticaNoHabilitada()));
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
	 * La primera practica candidata con una cobertura aplicable y un arancel que se pueda congelar,
	 * sin el tope del mes alcanzado. La regla —candidatas de DP-11, la elegida primero, el tope— es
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
				cierre.practicasRealizadas(), cierre.coberturaElegidaId(), dia,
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
