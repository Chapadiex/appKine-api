package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.activity.ActividadItFixture.Desenlace;
import com.akine.activity.CarreraDirigida;
import com.akine.activity.CarreraDirigida.Retencion;
import com.akine.organization.application.DebitoAutomaticoService.DebitoIniciado;
import com.akine.organization.application.PagoItSoporte.PasarelaFalsa;
import com.akine.organization.application.PagoItSoporte.Sesion;
import com.akine.organization.application.PasarelaDePago.CobroAutorizado;
import com.akine.organization.application.PasarelaDePago.SuscripcionInformada;
import com.akine.organization.domain.exception.PagoEnCursoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Future;

import static com.akine.organization.application.PagoItSoporte.pagoIdNuevo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Debito automatico contra PostgreSQL (01/12/2026, docs/diseno/AKINE-debito-automatico.md): activar,
 * autorizar, cada cobro mensual y el caso que rompe el diseno, dos notificaciones del mismo cobro a
 * la vez.
 */
@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"akine.security.rate-limit.enabled=false",
				"akine.pago.mercadopago.enabled=true",
				"akine.pago.debito.enabled=true",
				"akine.pago.mercadopago.access-token=TEST-token-sintetico",
				"akine.pago.mercadopago.notification-url=https://akine.test/api/v1/public/mercadopago/notificaciones",
				"akine.pago.mercadopago.public-web-url=https://akine.test"})
@ActiveProfiles("local")
@Import({TestcontainersConfiguration.class, PagoItSoporte.ConPasarelaFalsa.class})
class DebitoAutomaticoIT {

	private static final String SENTENCIA_DEL_LOCK = "%from debito_automatico%preapproval_id%";

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired DataSource dataSource;
	@Autowired PasarelaFalsa pasarela;
	@Autowired DebitoAutomaticoService debitos;
	@Autowired ProcesadorDeDebito procesador;
	@Autowired RecalculoDeMontos recalculo;
	@Autowired ProcesadorDePago procesadorDePago;

	private PagoItSoporte soporte;

	@BeforeEach
	void limpiar() {
		pasarela.limpiar();
		pasarela.limpiarDebito();
		soporte = new PagoItSoporte(puerto, jdbc);
	}

	@Test
	void activar_y_autorizar_deja_el_debito_autorizado_con_su_primer_monto() {
		Sesion s = centroConPrecios("deb-alta");
		DebitoIniciado iniciado = activar(s);

		assertThat(iniciado.initPoint()).startsWith(PagoItSoporte.INIT_POINT);
		assertThat(pasarela.suscripcionesPedidas).singleElement()
				.satisfies(p -> assertThat(p.montoArs()).isEqualByComparingTo(montoDe(iniciado.referencia())));
		assertThat(estado(iniciado.referencia())).isEqualTo("PENDIENTE");

		autorizar(iniciado);

		assertThat(estado(iniciado.referencia())).isEqualTo("AUTORIZADO");
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM debito_automatico_monto m JOIN debito_automatico d ON d.id = m.debito_id
				 WHERE d.referencia = ?""", Integer.class, iniciado.referencia())).isEqualTo(1);
		assertThat(debitos.autorizado(s.organizationId())).isTrue();
	}

	@Test
	void activar_con_intento_abierto_da_409() {
		Sesion s = centroConPrecios("deb-encurso");
		soporte.intentoCreado(s, 1);

		assertThatThrownBy(() -> activar(s)).isInstanceOf(PagoEnCursoException.class);
		assertThat(pasarela.suscripcionesPedidas).isEmpty();
	}

	@Test
	void cobro_aprobado_registra_un_mes_y_repetido_no_registra_dos_veces() {
		Sesion s = centroConPrecios("deb-cobro");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);
		CobroAutorizado cobro = cobro(iniciado, "approved", montoDe(iniciado.referencia()));

		procesador.procesarCobro(cobro);
		procesador.procesarCobro(cobro);

		assertThat(cobrosDelDebito(s)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT meses FROM subscription_cobro WHERE organization_id = ?",
				Integer.class, s.organizationId())).isEqualTo(1);
	}

	@Test
	void acepta_monto_anterior_del_historial_y_manda_a_revisar_uno_desconocido() {
		Sesion s = centroConPrecios("deb-monto");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);
		BigDecimal anterior = montoDe(iniciado.referencia());
		// El monto cambio (como lo deja el recalculo): el anterior queda en el historial.
		jdbc.update("""
				UPDATE debito_automatico SET monto_ars = monto_ars + 1000 WHERE referencia = ?""", iniciado.referencia());

		procesador.procesarCobro(cobro(iniciado, "approved", anterior));
		procesador.procesarCobro(cobro(iniciado, "approved", new BigDecimal("1.23")));

		assertThat(cobrosDelDebito(s)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM intento_de_pago WHERE organization_id = ? AND estado = 'A_REVISAR'""",
				Integer.class, s.organizationId())).isEqualTo(1);
	}

	@Test
	void cobro_rechazado_no_registra_y_queda_rechazado() {
		Sesion s = centroConPrecios("deb-rechazo");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);

		procesador.procesarCobro(cobro(iniciado, "rejected", montoDe(iniciado.referencia())));

		assertThat(cobrosDelDebito(s)).isZero();
		assertThat(jdbc.queryForObject("""
				SELECT estado FROM intento_de_pago WHERE organization_id = ? AND debito_id IS NOT NULL""",
				String.class, s.organizationId())).isEqualTo("RECHAZADO");
		assertThat(debitos.ver(s.organizationId()).ultimoCobroRechazado()).isTrue();
	}

	@Test
	void registra_cobro_de_debito_cancelado() {
		Sesion s = centroConPrecios("deb-cancelado");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);
		debitos.cancelarPorCentro(s.organizationId(), cuenta(s));

		procesador.procesarCobro(cobro(iniciado, "approved", montoDe(iniciado.referencia())));

		assertThat(estado(iniciado.referencia())).isEqualTo("CANCELADO");
		assertThat(pasarela.canceladas).containsExactly("pre-" + iniciado.referencia());
		assertThat(cobrosDelDebito(s)).isEqualTo(1);
	}

	@Test
	void pago_por_periodo_con_debito_autorizado_da_409() {
		Sesion s = centroConPrecios("deb-manual");
		autorizar(activar(s));

		PagoItSoporte.Respuesta respuesta = soporte.post(PagoItSoporte.rutaSuscripcion(s) + "/pagos", s.token(),
				"{\"meses\":1}", UUID.randomUUID().toString());

		assertThat(respuesta.status()).as(respuesta.body()).isEqualTo(409);
		assertThat(respuesta.texto("type")).endsWith("debito-automatico-activo");
	}

	@Test
	void dos_notificaciones_del_mismo_cobro_registran_un_mes() {
		Sesion s = centroConPrecios("deb-carrera");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);
		long debitoId = jdbc.queryForObject("SELECT id FROM debito_automatico WHERE referencia = ?", Long.class,
				iniciado.referencia());
		Instant pagadoAntes = pagadoHasta(s);
		CobroAutorizado cobro = cobro(iniciado, "approved", montoDe(iniciado.referencia()));

		Desenlace<Void> primero;
		Desenlace<Void> segundo;
		try (CarreraDirigida carrera = new CarreraDirigida(jdbc);
				Retencion retencion = Retencion.de(dataSource, "debito_automatico", debitoId)) {
			Future<Desenlace<Void>> a = carrera.largarHastaBloquearse(() -> {
				procesador.procesarCobro(cobro);
				return null;
			}, SENTENCIA_DEL_LOCK);
			Future<Desenlace<Void>> b = carrera.largarHastaBloquearse(() -> {
				procesador.procesarCobro(cobro);
				return null;
			}, SENTENCIA_DEL_LOCK);
			retencion.soltar();
			primero = CarreraDirigida.resultado(a);
			segundo = CarreraDirigida.resultado(b);
		}

		assertThat(primero.error()).isNull();
		assertThat(segundo.error()).isNull();
		assertThat(cobrosDelDebito(s)).isEqualTo(1);
		Instant pagadoDespues = pagadoHasta(s);
		assertThat(pagadoDespues).isAfter(pagadoAntes == null ? Instant.now().plus(27, ChronoUnit.DAYS) : pagadoAntes);
		assertThat(pagadoDespues).isBefore(Instant.now().plus(32, ChronoUnit.DAYS));
	}

	@Test
	void recalculo_cambia_el_monto_con_el_tipo_de_cambio_nuevo_y_guarda_historial() {
		Sesion s = centroConPrecios("deb-recalculo");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);
		BigDecimal antes = montoDe(iniciado.referencia());
		String preapproval = "pre-" + iniciado.referencia();

		recalculo.recalcular(500, Instant.now());
		assertThat(pasarela.montosCambiados).doesNotContainKey(preapproval);

		// El doble del vigente, no un valor fijo: el tipo de cambio es global y otros tests de la clase lo
		// cargan. Un segundo atras: el recalculo usa el reloj de la JVM, que puede ir detras del de la base.
		jdbc.update("""
				INSERT INTO tipo_de_cambio (ars_por_usd, vigente_desde, cargado_por)
				SELECT ars_por_usd * 2, clock_timestamp() - interval '1 second', 1 FROM tipo_de_cambio
				 WHERE vigente_desde <= clock_timestamp() ORDER BY vigente_desde DESC LIMIT 1""");
		recalculo.recalcular(500, Instant.now());

		BigDecimal despues = montoDe(iniciado.referencia());
		assertThat(despues).isGreaterThan(antes);
		assertThat(pasarela.montosCambiados.get(preapproval)).isEqualByComparingTo(despues);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM debito_automatico_monto m JOIN debito_automatico d ON d.id = m.debito_id
				 WHERE d.referencia = ?""", Integer.class, iniciado.referencia())).isEqualTo(2);
		// El cobro con el monto anterior, que Mercado Pago pudo haber hecho antes del cambio, sigue valido.
		procesador.procesarCobro(cobro(iniciado, "approved", antes));
		assertThat(cobrosDelDebito(s)).isEqualTo(1);
	}

	@Test
	void recalculo_deja_pendiente_si_mercado_pago_falla_y_vence_pendientes_viejos() {
		Sesion s = centroConPrecios("deb-recalculo-falla");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);
		jdbc.update("UPDATE debito_automatico SET monto_ars = 1.00 WHERE referencia = ?", iniciado.referencia());
		Sesion otro = centroConPrecios("deb-vencido");
		DebitoIniciado sinAutorizar = activar(otro);
		jdbc.update("UPDATE debito_automatico SET created_at = created_at - interval '25 hours' WHERE referencia = ?",
				sinAutorizar.referencia());

		pasarela.fallaDebito = new com.akine.organization.domain.exception.PagoNoDisponibleException("caido");
		recalculo.recalcular(500, Instant.now());
		assertThat(montoDe(iniciado.referencia())).isEqualByComparingTo("1.00");
		assertThat(jdbc.queryForObject("SELECT monto_pendiente_ars FROM debito_automatico WHERE referencia = ?",
				BigDecimal.class, iniciado.referencia())).isNotNull();
		assertThat(estado(sinAutorizar.referencia())).isEqualTo("PENDIENTE");

		pasarela.fallaDebito = null;
		recalculo.recalcular(500, Instant.now());
		assertThat(montoDe(iniciado.referencia())).isGreaterThan(new BigDecimal("1.00"));
		assertThat(jdbc.queryForObject("SELECT monto_pendiente_ars FROM debito_automatico WHERE referencia = ?",
				BigDecimal.class, iniciado.referencia())).isNull();
		assertThat(estado(sinAutorizar.referencia())).isEqualTo("CANCELADO");
	}

	@Test
	void la_devolucion_avisada_por_payment_con_la_referencia_del_debito_llega_al_intento() {
		Sesion s = centroConPrecios("deb-devuelto");
		DebitoIniciado iniciado = activar(s);
		autorizar(iniciado);
		BigDecimal monto = montoDe(iniciado.referencia());
		CobroAutorizado cobro = cobro(iniciado, "approved", monto);
		procesador.procesarCobro(cobro);

		procesadorDePago.procesar(new PasarelaDePago.PagoInformado(cobro.pagoId(), "refunded", "refunded", monto, "ARS",
				iniciado.referencia()));

		assertThat(jdbc.queryForObject("SELECT estado FROM intento_de_pago WHERE pago_mp_id = ?", String.class,
				cobro.pagoId())).isEqualTo("DEVUELTO");
	}

	@Test
	void vencer_un_pendiente_que_mercado_pago_ya_autorizo_lo_autoriza_y_no_lo_cancela() {
		Sesion s = centroConPrecios("deb-vence-autorizado");
		DebitoIniciado iniciado = activar(s);
		String id = "pre-" + iniciado.referencia();
		pasarela.suscripciones.put(id, new SuscripcionInformada(id, "authorized", iniciado.referencia(),
				montoDe(iniciado.referencia()), null));
		jdbc.update("UPDATE debito_automatico SET created_at = created_at - interval '25 hours' WHERE referencia = ?",
				iniciado.referencia());

		recalculo.recalcular(500, Instant.now());

		assertThat(estado(iniciado.referencia())).isEqualTo("AUTORIZADO");
		assertThat(pasarela.canceladas).doesNotContain(id);
	}

	@Test
	void reintentar_activar_con_la_misma_clave_despues_de_un_502_no_devuelve_un_201_sin_url() {
		Sesion s = centroConPrecios("deb-reintento");
		String clave = UUID.randomUUID().toString();
		pasarela.fallaDebito = new com.akine.organization.domain.exception.PagoNoDisponibleException("caido");
		assertThatThrownBy(() -> debitos.activar(s.organizationId(), s.email(), cuenta(s), clave))
				.isInstanceOf(com.akine.organization.domain.exception.PagoNoDisponibleException.class);
		pasarela.fallaDebito = null;

		assertThatThrownBy(() -> debitos.activar(s.organizationId(), s.email(), cuenta(s), clave))
				.isInstanceOf(com.akine.organization.domain.exception.PagoNoDisponibleException.class);
		assertThat(debitos.activar(s.organizationId(), s.email(), cuenta(s), UUID.randomUUID().toString())
				.initPoint()).startsWith(PagoItSoporte.INIT_POINT);
	}

	@Test
	void ver_un_pendiente_que_mercado_pago_cancelo_da_404_y_cancelar_tolera_una_ya_cancelada() {
		Sesion s = centroConPrecios("deb-cancelado-mp");
		DebitoIniciado iniciado = activar(s);
		String id = "pre-" + iniciado.referencia();
		pasarela.suscripciones.put(id, new SuscripcionInformada(id, "cancelled", iniciado.referencia(),
				montoDe(iniciado.referencia()), null));
		assertThatThrownBy(() -> debitos.ver(s.organizationId()))
				.isInstanceOf(com.akine.organization.domain.exception.DebitoAutomaticoNotFoundException.class);

		Sesion otro = centroConPrecios("deb-cancelar-tolera");
		DebitoIniciado vivo = activar(otro);
		autorizar(vivo);
		String idVivo = "pre-" + vivo.referencia();
		pasarela.suscripciones.put(idVivo, new SuscripcionInformada(idVivo, "cancelled", vivo.referencia(),
				montoDe(vivo.referencia()), null));
		pasarela.fallaCancelar = new com.akine.organization.domain.exception.PagoNoDisponibleException("400");
		debitos.cancelarPorCentro(otro.organizationId(), cuenta(otro));
		assertThat(estado(vivo.referencia())).isEqualTo("CANCELADO");
	}

	private Sesion centroConPrecios(String etiqueta) {
		Sesion s = soporte.altaCompleta(etiqueta);
		soporte.cargarPrecios(s.organizationId());
		// Sin periodo pagado vigente: el primer cobro es ahora y extiende un mes desde hoy.
		jdbc.update("UPDATE subscription SET status = 'ACTIVA', prueba_hasta = NULL, pagado_hasta = NULL WHERE organization_id = ?",
				s.organizationId());
		return s;
	}

	private DebitoIniciado activar(Sesion s) {
		return debitos.activar(s.organizationId(), s.email(), cuenta(s), UUID.randomUUID().toString());
	}

	private void autorizar(DebitoIniciado iniciado) {
		String id = "pre-" + iniciado.referencia();
		SuscripcionInformada autorizada = new SuscripcionInformada(id, "authorized", iniciado.referencia(),
				montoDe(iniciado.referencia()), null);
		pasarela.suscripciones.put(id, autorizada);
		procesador.procesarSuscripcion(autorizada);
	}

	private static CobroAutorizado cobro(DebitoIniciado iniciado, String estado, BigDecimal monto) {
		return new CobroAutorizado(pagoIdNuevo(), "pre-" + iniciado.referencia(), monto, "ARS", pagoIdNuevo(), estado);
	}

	private long cuenta(Sesion s) {
		return jdbc.queryForObject("SELECT id FROM cuenta WHERE email_normalizado = ?", Long.class,
				s.email().toLowerCase(Locale.ROOT));
	}

	private BigDecimal montoDe(UUID referencia) {
		return jdbc.queryForObject("SELECT monto_ars FROM debito_automatico WHERE referencia = ?", BigDecimal.class,
				referencia);
	}

	private String estado(UUID referencia) {
		return jdbc.queryForObject("SELECT estado FROM debito_automatico WHERE referencia = ?", String.class, referencia);
	}

	private int cobrosDelDebito(Sesion s) {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM subscription_cobro WHERE organization_id = ? AND origen = 'DEBITO_AUTOMATICO'""",
				Integer.class, s.organizationId());
	}

	private Instant pagadoHasta(Sesion s) {
		Timestamp t = jdbc.queryForObject("SELECT pagado_hasta FROM subscription WHERE organization_id = ?",
				Timestamp.class, s.organizationId());
		return t == null ? null : t.toInstant();
	}
}
