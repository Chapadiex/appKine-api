package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.PagoItSoporte.PasarelaFalsa;
import com.akine.organization.application.PagoItSoporte.Respuesta;
import com.akine.organization.application.PagoItSoporte.Sesion;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.exception.PagoDevueltoEnMercadoPagoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import static com.akine.organization.application.PagoItSoporte.pago;
import static com.akine.organization.application.PagoItSoporte.pagoIdNuevo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Procesar el pago de Mercado Pago (27/11/2026, spec §5, §6.2 a §6.5): por la notificacion
 * publica, directo contra {@link ProcesadorDePago} y por el retorno del usuario, contra PostgreSQL.
 */
@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"akine.security.rate-limit.enabled=false",
				"akine.pago.mercadopago.enabled=true",
				"akine.pago.mercadopago.access-token=TEST-token-sintetico",
				"akine.pago.mercadopago.notification-url=https://akine.test/api/v1/public/mercadopago/notificaciones",
				"akine.pago.mercadopago.public-web-url=https://akine.test"})
@ActiveProfiles("local")
@Import({TestcontainersConfiguration.class, PagoItSoporte.ConPasarelaFalsa.class})
class ProcesadorDePagoIT {

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired PasarelaFalsa pasarela;
	@Autowired ProcesadorDePago procesador;
	@Autowired PagoService pagos;

	private PagoItSoporte soporte;

	@BeforeEach
	void preparar() {
		pasarela.limpiar();
		soporte = new PagoItSoporte(puerto, jdbc);
	}

	@Test
	void aprobadoRegistraUnCobro() {
		Sesion s = centro("mp-aprobado");
		UUID intento = soporte.intentoCreado(s, 3);
		String pagoId = pagoIdNuevo();
		pasarela.pagos.put(pagoId, pago(pagoId, "approved", total(intento), intento));

		Respuesta respuesta = soporte.notificar(pagoId);

		assertThat(respuesta.status()).as(respuesta.body()).isEqualTo(200);
		Map<String, Object> fila = intento(intento);
		assertThat(fila.get("estado")).isEqualTo("APROBADO");
		assertThat(fila.get("pago_mp_id")).isEqualTo(pagoId);
		assertThat(fila.get("cobro_id")).isNotNull();

		Map<String, Object> cobro = jdbc.queryForMap("""
				SELECT c.id, c.meses, c.origen, c.total, c.total_usd, c.registrado_por, c.periodo_hasta
				  FROM subscription_cobro c WHERE c.intento_id = ?""", fila.get("id"));
		assertThat(cobro.get("id")).isEqualTo(fila.get("cobro_id"));
		assertThat(cobro.get("meses")).isEqualTo(3);
		assertThat(cobro.get("origen")).isEqualTo("MERCADO_PAGO");
		assertThat((BigDecimal) cobro.get("total")).isEqualByComparingTo(total(intento));
		assertThat((BigDecimal) cobro.get("total_usd")).as("el cobro guarda tambien los dolares cotizados")
				.isEqualByComparingTo((BigDecimal) fila.get("total_usd"));
		assertThat(cobro.get("registrado_por")).isEqualTo(fila.get("creado_por"));
		Instant pagadoHasta = pagadoHasta(s);
		assertThat(pagadoHasta).isEqualTo(((Timestamp) cobro.get("periodo_hasta")).toInstant())
				.isAfter(Instant.now().plus(80, ChronoUnit.DAYS));
		assertThat(estadoDeLaSuscripcion(s)).isEqualTo("ACTIVA");
	}

	@Test
	void notificacionRepetidaNoDuplica() {
		Sesion s = centro("mp-repetida");
		UUID intento = soporte.intentoCreado(s, 1);
		String pagoId = pagoIdNuevo();
		pasarela.pagos.put(pagoId, pago(pagoId, "approved", total(intento), intento));

		assertThat(soporte.notificar(pagoId).status()).isEqualTo(200);
		Instant pagadoHasta = pagadoHasta(s);
		assertThat(soporte.notificar(pagoId).status()).isEqualTo(200);

		assertThat(cobrosDe(intento)).isEqualTo(1);
		assertThat(pagadoHasta(s)).isEqualTo(pagadoHasta);
	}

	@Test
	void montoDistintoQuedaARevisar() {
		Sesion s = centro("mp-monto");
		UUID intento = soporte.intentoCreado(s, 1);
		String pagoId = pagoIdNuevo();

		EstadoDeIntento estado = procesador.procesar(
				pago(pagoId, "approved", total(intento).add(BigDecimal.ONE), intento));

		assertThat(estado).isEqualTo(EstadoDeIntento.A_REVISAR);
		Map<String, Object> fila = intento(intento);
		assertThat(fila.get("estado")).isEqualTo("A_REVISAR");
		assertThat(fila.get("pago_mp_id")).isEqualTo(pagoId);
		assertThat((String) fila.get("motivo_revision")).isNotBlank();
		assertThat(cobrosDe(intento)).isZero();
	}

	@Test
	void suspendidaEntreMediasQuedaARevisar() {
		Sesion s = centro("mp-suspendida");
		UUID intento = soporte.intentoCreado(s, 1);
		// La plataforma suspende a mano mientras el administrador esta en Mercado Pago (spec §13.8).
		jdbc.update("UPDATE subscription SET status = 'SUSPENDIDA', prueba_hasta = NULL WHERE organization_id = ?",
				s.organizationId());

		EstadoDeIntento estado = procesador.procesar(pago(pagoIdNuevo(), "approved", total(intento), intento));

		assertThat(estado).isEqualTo(EstadoDeIntento.A_REVISAR);
		assertThat((String) intento(intento).get("motivo_revision")).contains("SUSPENDIDA");
		assertThat(cobrosDe(intento)).isZero();
		assertThat(estadoDeLaSuscripcion(s)).isEqualTo("SUSPENDIDA");
	}

	@Test
	void pendienteLuegoAprobado() {
		Sesion s = centro("mp-pendiente");
		UUID intento = soporte.intentoCreado(s, 1);
		String pagoId = pagoIdNuevo();

		assertThat(procesador.procesar(pago(pagoId, "pending", total(intento), intento)))
				.isEqualTo(EstadoDeIntento.PENDIENTE);
		assertThat(cobrosDe(intento)).isZero();
		assertThat(procesador.procesar(pago(pagoId, "approved", total(intento), intento)))
				.isEqualTo(EstadoDeIntento.APROBADO);

		assertThat(cobrosDe(intento)).isEqualTo(1);
	}

	@Test
	void devolucionMarcaDevueltoSinTocarPagadoHasta() {
		Sesion s = centro("mp-devuelto");
		UUID intento = soporte.intentoCreado(s, 1);
		String pagoId = pagoIdNuevo();
		procesador.procesar(pago(pagoId, "approved", total(intento), intento));
		Instant pagadoHasta = pagadoHasta(s);

		EstadoDeIntento estado = procesador.procesar(pago(pagoId, "refunded", total(intento), intento));

		assertThat(estado).isEqualTo(EstadoDeIntento.DEVUELTO);
		assertThat(intento(intento).get("estado_mp")).isEqualTo("refunded");
		assertThat(pagadoHasta(s)).isEqualTo(pagadoHasta);
		assertThat(cobrosDe(intento)).isEqualTo(1);
	}

	@Test
	void segundoPagoAprobadoQuedaAuditado() {
		Sesion s = centro("mp-segundo");
		UUID intento = soporte.intentoCreado(s, 1);
		String primero = pagoIdNuevo();
		String segundo = pagoIdNuevo();
		procesador.procesar(pago(primero, "approved", total(intento), intento));

		EstadoDeIntento estado = procesador.procesar(pago(segundo, "approved", total(intento), intento));

		assertThat(estado).isEqualTo(EstadoDeIntento.APROBADO);
		Map<String, Object> fila = intento(intento);
		assertThat(fila.get("pago_mp_id")).as("no se pisa el primer pago").isEqualTo(primero);
		assertThat(cobrosDe(intento)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event
				 WHERE event_type = 'PAGO_A_REVISAR' AND entity_type = 'IntentoDePago' AND entity_id = ?
				   AND details ->> 'motivo' = ? AND details ->> 'pagoMpId' = ?""",
				Integer.class, fila.get("id"), "segundo pago aprobado " + segundo + " para un intento ya APROBADO",
				segundo)).isEqualTo(1);
	}

	@Test
	void retornoSinNotificacionAprueba() {
		Sesion s = centro("mp-retorno");
		UUID intento = soporte.intentoCreado(s, 1);
		pasarela.porReferencia.put(intento, pago(pagoIdNuevo(), "approved", total(intento), intento));

		Respuesta visto = soporte.get(PagoItSoporte.rutaSuscripcion(s) + "/pagos/" + intento, s.token());

		assertThat(visto.status()).as(visto.body()).isEqualTo(200);
		assertThat(visto.texto("estado")).isEqualTo("APROBADO");
		assertThat(visto.json().get("cobroId").isNull()).isFalse();
		assertThat(cobrosDe(intento)).isEqualTo(1);
	}

	/** Lo que no es de un intento, o un status sin efecto, no cambia nada. */
	@Test
	void pagosQueNoAplican() {
		Sesion s = centro("mp-no-aplica");
		UUID intento = soporte.intentoCreado(s, 1);

		assertThat(procesador.procesar(pago(pagoIdNuevo(), "approved", total(intento), null))).isNull();
		assertThat(procesador.procesar(pago(pagoIdNuevo(), "approved", total(intento), UUID.randomUUID()))).isNull();
		assertThat(procesador.procesar(pago(pagoIdNuevo(), "authorized", total(intento), intento)))
				.isEqualTo(EstadoDeIntento.CREADO);
		assertThat(procesador.procesar(pago(pagoIdNuevo(), "refunded", total(intento), intento)))
				.as("devolucion de un pago que no es el del intento").isEqualTo(EstadoDeIntento.CREADO);
		assertThat(cobrosDe(intento)).isZero();
	}

	/** Tarjeta rechazada y otro medio aprobado en la misma preferencia: el retorno lo acredita. */
	@Test
	void retornoTrasRechazoYAprobacionAcredita() {
		Sesion s = centro("mp-rechazo-retorno");
		UUID intento = soporte.intentoCreado(s, 1);
		assertThat(procesador.procesar(pago(pagoIdNuevo(), "rejected", total(intento), intento)))
				.isEqualTo(EstadoDeIntento.RECHAZADO);
		pasarela.porReferencia.put(intento, pago(pagoIdNuevo(), "approved", total(intento), intento));

		Respuesta visto = soporte.get(PagoItSoporte.rutaSuscripcion(s) + "/pagos/" + intento, s.token());

		assertThat(visto.status()).as(visto.body()).isEqualTo(200);
		assertThat(visto.texto("estado")).isEqualTo("APROBADO");
		assertThat(cobrosDe(intento)).isEqualTo(1);
	}

	/** Devolucion de un pago a revisar: sin cobro que revertir, queda a la vista y bloquea registrarlo. */
	@Test
	void devolucionDeUnPagoARevisarBloqueaElCobro() {
		Sesion s = centro("mp-revisar-devuelto");
		UUID intento = soporte.intentoCreado(s, 1);
		String pagoId = pagoIdNuevo();
		procesador.procesar(pago(pagoId, "approved", total(intento).add(BigDecimal.ONE), intento));

		EstadoDeIntento estado = procesador.procesar(pago(pagoId, "refunded", total(intento), intento));

		assertThat(estado).isEqualTo(EstadoDeIntento.A_REVISAR);
		assertThat(intento(intento).get("estado_mp")).isEqualTo("refunded");
		assertThatThrownBy(() -> pagos.registrarCobroDeIntento(intento, 1L))
				.isInstanceOf(PagoDevueltoEnMercadoPagoException.class)
				.hasMessageContaining("refunded");
		assertThat(cobrosDe(intento)).isZero();
	}

	// ------------------------------------------------------------------ apoyo

	private Sesion centro(String etiqueta) {
		Sesion s = soporte.altaCompleta(etiqueta);
		soporte.cargarPrecios(s.organizationId());
		return s;
	}

	private Map<String, Object> intento(UUID referencia) {
		return jdbc.queryForMap("SELECT * FROM intento_de_pago WHERE referencia = ?", referencia);
	}

	private BigDecimal total(UUID referencia) {
		return jdbc.queryForObject("SELECT total FROM intento_de_pago WHERE referencia = ?", BigDecimal.class,
				referencia);
	}

	private int cobrosDe(UUID referencia) {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM subscription_cobro c JOIN intento_de_pago i ON i.id = c.intento_id
				 WHERE i.referencia = ?""", Integer.class, referencia);
	}

	private Instant pagadoHasta(Sesion s) {
		Timestamp valor = jdbc.queryForObject("SELECT pagado_hasta FROM subscription WHERE organization_id = ?",
				Timestamp.class, s.organizationId());
		return valor == null ? null : valor.toInstant();
	}

	private String estadoDeLaSuscripcion(Sesion s) {
		return jdbc.queryForObject("SELECT status FROM subscription WHERE organization_id = ?", String.class,
				s.organizationId());
	}
}
