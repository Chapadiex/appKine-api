package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.PagoItSoporte.PasarelaFalsa;
import com.akine.organization.application.PagoItSoporte.Sesion;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.exception.CobroNoAdmitidoException;
import com.akine.organization.domain.exception.IntentoNoARevisarException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static com.akine.organization.application.PagoItSoporte.pago;
import static com.akine.organization.application.PagoItSoporte.pagoIdNuevo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Bandeja de pagos de la plataforma y aviso (27/11/2026, spec §6.3, §6.5, §8, §10), contra
 * PostgreSQL: lo que queda A_REVISAR avisa por el outbox, se cobra o se cierra a mano, y la
 * notificacion repetida de un segundo pago no duplica la fila ni el correo.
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
class BandejaDePagosIT {

	/** El PLATFORM_ADMIN sembrado por las migraciones. */
	private static final long PLATAFORMA = 1L;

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
	void aRevisarAvisaAPlataforma() {
		UUID intento = intentoARevisar("bandeja-aviso");

		assertThat(avisos(intento)).as("una fila por administrador de plataforma, y hay al menos el sembrado")
				.isPositive();
		Map<String, Object> aviso = jdbc.queryForMap("""
				SELECT destinatario, payload_sanitizado FROM notification_outbox
				 WHERE tipo = 'PAGO_A_REVISAR' AND clave_idempotente LIKE ? LIMIT 1""",
				"pago-a-revisar-" + intento + "-%");
		assertThat(String.valueOf(aviso.get("payload_sanitizado"))).contains("Centro bandeja-aviso", "A_REVISAR");
		assertThat(pagos.cantidadARevisar()).isPositive();
		assertThat(pagos.listarParaPlataforma(EstadoDeIntento.A_REVISAR, "bandeja-aviso",
				org.springframework.data.domain.PageRequest.of(0, 10)).getContent())
				.extracting(IntentoDePagoDePlataformaView::referencia).containsExactly(intento);
	}

	@Test
	void registrarCobroDeIntentoConSuspendida409() {
		Sesion s = centro("bandeja-cobro");
		UUID intento = soporte.intentoCreado(s, 2);
		jdbc.update("UPDATE subscription SET status = 'SUSPENDIDA', prueba_hasta = NULL WHERE organization_id = ?",
				s.organizationId());
		procesador.procesar(pago(pagoIdNuevo(), "approved", total(intento), intento));
		assertThat(estado(intento)).isEqualTo("A_REVISAR");

		assertThatThrownBy(() -> pagos.registrarCobroDeIntento(intento, PLATAFORMA))
				.isInstanceOf(CobroNoAdmitidoException.class);
		assertThat(estado(intento)).as("el 409 no cambia nada").isEqualTo("A_REVISAR");
		assertThat(cobrosDe(intento)).isZero();

		// La plataforma reactiva primero y despues cobra, con los meses y el total congelados.
		jdbc.update("UPDATE subscription SET status = 'ACTIVA' WHERE organization_id = ?", s.organizationId());
		IntentoDePagoDePlataformaView cobrado = pagos.registrarCobroDeIntento(intento, PLATAFORMA);

		assertThat(cobrado.estado()).isEqualTo(EstadoDeIntento.APROBADO);
		assertThat(cobrado.cobroId()).isNotNull();
		assertThat(cobrosDe(intento)).isEqualTo(1);
		Map<String, Object> cobro = jdbc.queryForMap("""
				SELECT c.meses, c.origen, c.registrado_por FROM subscription_cobro c WHERE c.id = ?""",
				cobrado.cobroId());
		assertThat(cobro.get("meses")).isEqualTo(2);
		assertThat(cobro.get("origen")).isEqualTo("MERCADO_PAGO");
		assertThat(((Number) cobro.get("registrado_por")).longValue()).isEqualTo(PLATAFORMA);
		assertThatThrownBy(() -> pagos.registrarCobroDeIntento(intento, PLATAFORMA))
				.isInstanceOf(IntentoNoARevisarException.class);
	}

	@Test
	void resolverSinCobroPideNota() {
		UUID intento = intentoARevisar("bandeja-resolver");

		assertThatThrownBy(() -> pagos.resolverSinCobro(intento, "   ", PLATAFORMA))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(estado(intento)).isEqualTo("A_REVISAR");

		IntentoDePagoDePlataformaView resuelto = pagos.resolverSinCobro(intento, " Devuelto por fuera ", PLATAFORMA);

		assertThat(resuelto.estado()).isEqualTo(EstadoDeIntento.RECHAZADO);
		Map<String, Object> fila = jdbc.queryForMap("SELECT * FROM intento_de_pago WHERE referencia = ?", intento);
		assertThat(fila.get("estado")).isEqualTo("RECHAZADO");
		assertThat(fila.get("motivo_revision")).isEqualTo("Devuelto por fuera");
		assertThat(fila.get("resuelto_en")).isNotNull();
		assertThat(cobrosDe(intento)).isZero();
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event
				 WHERE event_type = 'PAGO_RESUELTO_SIN_COBRO' AND entity_type = 'IntentoDePago' AND entity_id = ?
				   AND actor_account_id = ?""", Integer.class, fila.get("id"), PLATAFORMA)).isEqualTo(1);
		assertThatThrownBy(() -> pagos.resolverSinCobro(intento, "otra vez", PLATAFORMA))
				.isInstanceOf(IntentoNoARevisarException.class);

		// Mercado Pago repite la misma aprobacion: no reabre lo que la plataforma cerro.
		EstadoDeIntento despues = procesador.procesar(
				pago((String) fila.get("pago_mp_id"), "approved", total(intento).add(BigDecimal.ONE), intento));
		assertThat(despues).isEqualTo(EstadoDeIntento.RECHAZADO);
		// Un pago nuevo pendiente no pisa el pago cerrado ni la nota de la plataforma.
		assertThat(procesador.procesar(pago(pagoIdNuevo(), "pending", total(intento), intento)))
				.isEqualTo(EstadoDeIntento.RECHAZADO);
		Map<String, Object> trasPendiente = jdbc.queryForMap(
				"SELECT pago_mp_id, motivo_revision FROM intento_de_pago WHERE referencia = ?", intento);
		assertThat(trasPendiente.get("pago_mp_id")).isEqualTo(fila.get("pago_mp_id"));
		assertThat(trasPendiente.get("motivo_revision")).isEqualTo("Devuelto por fuera");
		// Un pago distinto si se procesa: no se descarta plata nueva.
		assertThat(procesador.procesar(pago(pagoIdNuevo(), "approved", total(intento).add(BigDecimal.ONE), intento)))
				.isEqualTo(EstadoDeIntento.A_REVISAR);
		assertThat(jdbc.queryForObject("SELECT motivo_revision FROM intento_de_pago WHERE referencia = ?", String.class,
				intento)).doesNotContain("Devuelto por fuera");
	}

	@Test
	void segundoPagoRepetidoNoDuplicaAviso() {
		Sesion s = centro("bandeja-segundo");
		UUID intento = soporte.intentoCreado(s, 1);
		procesador.procesar(pago(pagoIdNuevo(), "approved", total(intento), intento));
		assertThat(avisos(intento)).as("el cobro normal no avisa").isZero();
		String segundo = pagoIdNuevo();

		procesador.procesar(pago(segundo, "approved", total(intento), intento));
		int avisosDelPrimero = avisos(intento);
		procesador.procesar(pago(segundo, "approved", total(intento), intento));

		assertThat(avisosDelPrimero).isPositive();
		assertThat(avisos(intento)).as("la repeticion no encola otro correo").isEqualTo(avisosDelPrimero);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event e JOIN intento_de_pago i ON i.id = e.entity_id
				 WHERE e.event_type = 'PAGO_A_REVISAR' AND e.entity_type = 'IntentoDePago'
				   AND i.referencia = ? AND e.details ->> 'pagoMpId' = ?""", Integer.class, intento, segundo))
				.as("una sola fila de auditoria").isEqualTo(1);
	}

	@Test
	void centroConNombreSecretariaNoRompeElPago() {
		Sesion s = centro("bandeja-secretaria");
		jdbc.update("UPDATE organization SET name = 'Secretaría de Salud' WHERE id = ?", s.organizationId());
		UUID intento = soporte.intentoCreado(s, 1);

		EstadoDeIntento estado = procesador.procesar(
				pago(pagoIdNuevo(), "approved", total(intento).add(BigDecimal.ONE), intento));

		assertThat(estado).isEqualTo(EstadoDeIntento.A_REVISAR);
		assertThat(estado(intento)).as("la transicion quedo confirmada aunque el nombre no pase el filtro")
				.isEqualTo("A_REVISAR");
		assertThat(avisos(intento)).as("el aviso sale igual, sin el nombre del centro").isPositive();
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM notification_outbox
				 WHERE tipo = 'PAGO_A_REVISAR' AND clave_idempotente LIKE ? AND payload_sanitizado::text LIKE '%Secretar%'""",
				Integer.class, "pago-a-revisar-" + intento + "-%")).isZero();
	}

	// ------------------------------------------------------------------ apoyo

	private UUID intentoARevisar(String etiqueta) {
		Sesion s = centro(etiqueta);
		UUID intento = soporte.intentoCreado(s, 1);
		EstadoDeIntento estado = procesador.procesar(
				pago(pagoIdNuevo(), "approved", total(intento).add(BigDecimal.ONE), intento));
		assertThat(estado).isEqualTo(EstadoDeIntento.A_REVISAR);
		return intento;
	}

	private Sesion centro(String etiqueta) {
		Sesion s = soporte.altaCompleta(etiqueta);
		soporte.cargarPrecios(s.organizationId());
		return s;
	}

	private String estado(UUID referencia) {
		return jdbc.queryForObject("SELECT estado FROM intento_de_pago WHERE referencia = ?", String.class,
				referencia);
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

	private int avisos(UUID referencia) {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM notification_outbox WHERE tipo = 'PAGO_A_REVISAR' AND clave_idempotente LIKE ?",
				Integer.class, "pago-a-revisar-" + referencia + "-%");
	}
}
