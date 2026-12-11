package com.akine.scheduling.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.PrecioDeOferta;
import com.akine.organization.spi.CobroPrevioDelCentro;
import com.akine.organization.spi.ModoCobroPrevio;
import com.akine.scheduling.domain.ModalidadRecepcion;
import com.akine.scheduling.domain.Recepcion;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.spi.ImporteDeRecepcionProbe;
import com.akine.scheduling.spi.ImporteDeRecepcionProbe.ImporteDeRecepcion;
import com.akine.scheduling.spi.PrepagoDeTurnoProbe;
import com.akine.scheduling.spi.PrepagoDeTurnoProbe.PrepagoDeTurno;

import org.springframework.stereotype.Component;

/**
 * Calcula el cobro previo de la recepcion de un turno (AKINE E-6; por centro desde RQ-REC-04).
 *
 * <pre>
 *   hay anticipo vigente del turno                 -&gt; REGISTRADO (cualquiera sea el modo),
 *                                                     con la cuenta de abajo (08/12/2026)
 *   la recepcion esta anulada, cerrada o retirada  -&gt; NO_EXIGIDO (PASO_A_ATENCION no: sigue
 *                                                     la cuenta como si estuviera abierta)
 *   el centro tiene el cobro previo APAGADO        -&gt; NO_EXIGIDO, con el importe informativo
 *                                                     si el paciente ya llego (05/12/2026)
 *   validada con COBERTURA y el paciente paga cero -&gt; NO_EXIGIDO
 *   validada con COBERTURA                         -&gt; PENDIENTE, con el coseguro cotizado
 *   en cualquier otro caso                         -&gt; PENDIENTE, con el precio particular
 * </pre>
 *
 * <p><b>El modo es del centro, no de la oferta.</b> {@code oferta.exige_prepago} ya no se consulta.
 *
 * <p><b>Con cobertura se cotiza</b> (RQ-REC-02): el importe sale de la misma regla que el devengo
 * del cierre, por {@link ImporteDeRecepcionProbe}. Es una consulta por turno, y solo para los que
 * estan validados con cobertura.
 *
 * <p><b>Con anticipo la cuenta viaja igual</b> (08/12/2026): {@code importeTotal} e
 * {@code importeCobertura} se calculan como si no hubiera anticipo, para que el cierre de la
 * atencion muestre "arancel − obra social = coseguro" aunque el coseguro ya se haya cobrado.
 *
 * <p><b>Con el cobro previo apagado igual se informa lo que le toca pagar</b> (05/12/2026): la
 * recepcion necesita saber el coseguro aunque el centro no lo exija antes de atender. Viaja como
 * {@code NO_EXIGIDO} con {@code importeSugerido} y {@code concepto}; antes de la llegada no se
 * informa nada, porque todavia no se sabe si se atiende con cobertura.
 *
 * <p>Este componente <b>no bloquea</b>: informa {@code obligatorio}. Quien bloquea es el paso a la
 * sala de espera ({@link CicloDeRecepcionService#pasarAEspera}).
 */
@Component
public class PrepagoDeRecepcion {

	private final OfertaDirectory ofertas;
	private final PrepagoDeTurnoProbe prepagos;
	private final CobroPrevioDelCentro cobroPrevio;
	private final ImporteDeRecepcionProbe importes;

	public PrepagoDeRecepcion(
			OfertaDirectory ofertas,
			PrepagoDeTurnoProbe prepagos,
			CobroPrevioDelCentro cobroPrevio,
			ImporteDeRecepcionProbe importes) {
		this.ofertas = ofertas;
		this.prepagos = prepagos;
		this.cobroPrevio = cobroPrevio;
		this.importes = importes;
	}

	/** El cobro previo de la recepcion de un turno. */
	public PrepagoView de(long organizationId, long consultorioId, Turno turno, Recepcion recepcion) {
		PrepagoDeTurno registrado =
				prepagos.prepagosDe(organizationId, List.of(turno.getId())).get(turno.getId());
		ModoCobroPrevio modo = cobroPrevio.modo(organizationId);
		PrepagoView cuenta = conRecepcion(organizationId, consultorioId, modo, turno, recepcion,
				ofertas.precioDe(organizationId, consultorioId, turno.getOfertaId()));
		return registrado != null ? registrado(registrado, cuenta) : cuenta;
	}

	/**
	 * El cobro previo de CADA turno de un lote, por id de turno, haya llegado el paciente o no. Una
	 * consulta a billing para los anticipos de todo el lote y una para los precios de todas sus
	 * ofertas (docs/carga.md §6.4); la cotizacion con cobertura se pide solo para los turnos
	 * validados con cobertura.
	 *
	 * <p>Para un turno con recepcion vigente el resultado es exactamente el de
	 * {@link #de(long, long, Turno, Recepcion)}: la agenda del dia y {@code Recepcion.prepago} nunca
	 * dicen cosas distintas del mismo turno.
	 */
	public Map<Long, PrepagoView> de(
			long organizationId, long consultorioId, List<Turno> turnos,
			Map<Long, Recepcion> recepcionDe) {

		if (turnos.isEmpty()) {
			return Map.of();
		}
		Map<Long, PrepagoDeTurno> registrados = prepagos.prepagosDe(
				organizationId, turnos.stream().map(Turno::getId).toList());
		ModoCobroPrevio modo = cobroPrevio.modo(organizationId);
		Map<Long, PrecioDeOferta> precios = ofertas.preciosDe(organizationId, consultorioId,
				turnos.stream().map(Turno::getOfertaId).distinct().toList());
		Map<Long, PrepagoView> resultado = new HashMap<>();
		for (Turno turno : turnos) {
			PrepagoDeTurno registrado = registrados.get(turno.getId());
			Recepcion recepcion = recepcionDe.get(turno.getId());
			if (registrado == null && modo == ModoCobroPrevio.APAGADO && recepcion == null) {
				resultado.put(turno.getId(), PrepagoView.noExigido());
				continue;
			}
			Optional<PrecioDeOferta> precio = Optional.ofNullable(precios.get(turno.getOfertaId()));
			PrepagoView cuenta = recepcion != null
					? conRecepcion(organizationId, consultorioId, modo, turno, recepcion, precio)
					: turno.getEstado().esTerminal()
							? PrepagoView.noExigido()
							: particularDe(organizationId, consultorioId, modo, turno, precio);
			resultado.put(turno.getId(), registrado != null ? registrado(registrado, cuenta) : cuenta);
		}
		return resultado;
	}

	private PrepagoView conRecepcion(
			long organizationId, long consultorioId, ModoCobroPrevio modo, Turno turno,
			Recepcion recepcion, Optional<PrecioDeOferta> precio) {

		// PASO_A_ATENCION cierra la recepcion pero no la cuenta: la persona se esta atendiendo y lo
		// que no se cobro sigue pendiente (contrato 0.240.0, aviso al profesional).
		if (!recepcion.getEstado().sigueEnCurso()) {
			return PrepagoView.noExigido();
		}
		if (recepcion.getModalidad() != ModalidadRecepcion.COBERTURA) {
			return particularDe(organizationId, consultorioId, modo, turno, precio);
		}
		Optional<ImporteDeRecepcion> cotizado = importes.conCobertura(
				organizationId, consultorioId, turno.getPersonaId(), turno.getOfertaId(),
				recepcion.getCoberturaId(), turno.getInicio());
		return conCobertura(modo, cotizado);
	}

	/** Sin cotizacion posible se avisa igual, sin importe: es mejor que callar un cobro debido. */
	static PrepagoView conCobertura(ModoCobroPrevio modo, Optional<ImporteDeRecepcion> cotizado) {
		if (cotizado.isEmpty()) {
			return pendiente(modo, null, null, PrepagoView.COSEGURO);
		}
		ImporteDeRecepcion importe = cotizado.get();
		if (importe.importe() != null && importe.importe().signum() <= 0) {
			// La cobertura paga todo: nada que cobrar, pero la cuenta viaja igual para mostrarla.
			return new PrepagoView(PrepagoView.NO_EXIGIDO, null, importe.moneda(), null, null, null,
					PrepagoView.COSEGURO, false, importe.importeTotal(), importe.importeCobertura());
		}
		PrepagoView pendiente = pendiente(modo, importe.importe(), importe.moneda(),
				importe.particular() ? PrepagoView.PARTICULAR : PrepagoView.COSEGURO);
		return conCuenta(pendiente, importe.importeTotal(), importe.importeCobertura());
	}

	/**
	 * El cobro previo de un turno SIN recepcion vigente (AKINE E-8): lo que la agenda del dia
	 * muestra antes del check-in. Todavia no se sabe si se atiende con cobertura —eso lo decide la
	 * validacion—, asi que {@code PENDIENTE} se lee "si se atiende como particular". Un turno
	 * cancelado o ausente ya no espera a nadie.
	 */
	static PrepagoView antesDeLaLlegada(
			ModoCobroPrevio modo, Optional<PrecioDeOferta> precio, Turno turno) {

		return turno.getEstado().esTerminal() ? PrepagoView.noExigido() : particular(modo, precio);
	}

	/**
	 * Como particular: un turno de practica (V83) cobra el arancel de la practica del turno; la
	 * oferta individual ya no tiene precio propio. Una clase grupal sigue con el precio de la oferta.
	 */
	private PrepagoView particularDe(
			long organizationId, long consultorioId, ModoCobroPrevio modo, Turno turno,
			Optional<PrecioDeOferta> precio) {

		if (turno.getPracticaId() == null) {
			return particular(modo, precio);
		}
		return importes.particular(organizationId, consultorioId, turno.getPracticaId(), turno.getInicio())
				.map(i -> conCuenta(pendiente(modo, i.importe(), i.moneda(), PrepagoView.PARTICULAR),
						i.importe(), null))
				.orElseGet(() -> particular(modo, Optional.empty()));
	}

	static PrepagoView particular(ModoCobroPrevio modo, Optional<PrecioDeOferta> precio) {
		boolean tarifada = precio.map(PrecioDeOferta::estaTarifada).orElse(false);
		java.math.BigDecimal importe = tarifada ? precio.get().precioBase() : null;
		return conCuenta(
				pendiente(modo, importe, precio.map(PrecioDeOferta::moneda).orElse(null),
						PrepagoView.PARTICULAR),
				importe, null);
	}

	/** La misma vista con el desglose de la cuenta: total y lo que paga la cobertura. */
	private static PrepagoView conCuenta(
			PrepagoView vista, java.math.BigDecimal total, java.math.BigDecimal cobertura) {
		return new PrepagoView(vista.estado(), vista.importeSugerido(), vista.moneda(),
				vista.cobroId(), vista.importe(), vista.saldoAFavor(), vista.concepto(),
				vista.obligatorio(), total, cobertura);
	}

	/** Con el cobro previo apagado, lo mismo pero informativo: NO_EXIGIDO con el importe. */
	private static PrepagoView pendiente(
			ModoCobroPrevio modo, java.math.BigDecimal importe, String moneda, String concepto) {
		String estado = modo == ModoCobroPrevio.APAGADO ? PrepagoView.NO_EXIGIDO : PrepagoView.PENDIENTE;
		return new PrepagoView(estado, importe, moneda, null, null, null, concepto,
				modo == ModoCobroPrevio.OBLIGATORIO);
	}

	/** Con anticipo vigente, REGISTRADO, con el total y la cobertura de la cuenta calculada. */
	private static PrepagoView registrado(PrepagoDeTurno registrado, PrepagoView cuenta) {
		return new PrepagoView(PrepagoView.REGISTRADO, null, registrado.moneda(),
				registrado.cobroId(), registrado.importe(), registrado.saldoAFavor(), null, false,
				cuenta.importeTotal(), cuenta.importeCobertura());
	}
}
