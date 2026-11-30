package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.activity.ActividadItFixture.Desenlace;
import com.akine.activity.CarreraDirigida;
import com.akine.activity.CarreraDirigida.Retencion;
import com.akine.identity.application.LanzadorDeAltaPorCompra;
import com.akine.organization.application.PagoItSoporte.PasarelaFalsa;
import com.akine.organization.application.PagoItSoporte.Respuesta;
import com.akine.organization.application.PasarelaDePago.SolicitudDePreferencia;
import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.spi.AltaPorCompra;
import com.akine.organization.spi.CompraNoReintentableException;
import com.akine.organization.spi.ReintentoDeAltaPorCompra;
import com.akine.platform.spi.identity.CuentaDelSistema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Future;

import static com.akine.organization.application.PagoItSoporte.pago;
import static com.akine.organization.application.PagoItSoporte.pagoIdNuevo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Compra directa desde la landing contra el motor real (28/11/2026, tramo B): el pago aprobado
 * termina en exactamente un centro activo, con un cobro firmado por la cuenta del sistema y la
 * invitacion al comprador; o en A_REVISAR, sin centro. El alta corre en el hilo del aviso (lanzador
 * sincronico) salvo que el test la retenga para intercalar una devolucion.
 */
@SpringBootTest(
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = {
				"akine.security.rate-limit.enabled=false",
				"akine.identity.terminos.version-vigente=" + CompraDirectaIT.TERMINOS,
				"akine.pago.mercadopago.enabled=true",
				"akine.pago.mercadopago.access-token=TEST-token-sintetico",
				"akine.pago.mercadopago.notification-url=https://akine.test/api/v1/public/mercadopago/notificaciones",
				"akine.pago.mercadopago.public-web-url=https://akine.test"})
@ActiveProfiles("local")
@Import({TestcontainersConfiguration.class, PagoItSoporte.ConPasarelaFalsa.class, CompraDirectaIT.ConLanzadorDePrueba.class})
class CompraDirectaIT {

	static final String TERMINOS = "2026-11-28-compra";
	private static final String RUTA = "/api/v1/public/compras";
	private static final String SENTENCIA_DEL_LOCK = "%from intento_de_pago%referencia%";

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired DataSource dataSource;
	@Autowired PasarelaFalsa pasarela;
	@Autowired ProcesadorDePago procesador;
	@Autowired PagoService pagos;
	@Autowired AltaPorCompra altaPorCompra;
	@Autowired ReintentoDeAltaPorCompra reintento;
	@Autowired CuentaDelSistema cuentaDelSistema;
	@Autowired LanzadorDePrueba lanzador;

	private PagoItSoporte soporte;

	@TestConfiguration
	static class ConLanzadorDePrueba {

		@Bean
		@Primary
		LanzadorDePrueba lanzadorDePrueba() {
			return new LanzadorDePrueba();
		}
	}

	/** Corre el alta en el acto, o la guarda hasta que el test la suelte. */
	static class LanzadorDePrueba implements LanzadorDeAltaPorCompra {

		volatile boolean retener;
		final List<Runnable> retenidas = new ArrayList<>();

		@Override
		public synchronized void lanzar(Runnable alta) {
			if (retener) {
				retenidas.add(alta);
			} else {
				alta.run();
			}
		}

		synchronized void soltar() {
			retener = false;
			retenidas.forEach(Runnable::run);
			retenidas.clear();
		}
	}

	@BeforeEach
	void preparar() {
		pasarela.limpiar();
		lanzador.retener = false;
		lanzador.retenidas.clear();
		soporte = new PagoItSoporte(puerto, jdbc);
		cargarPrecios();
	}

	@Test
	void compraAprobadaCreaUnSoloCentroActivoConCobroEInvitacion() {
		String centro = "Compra Ok " + UUID.randomUUID();
		String email = "dueno-" + UUID.randomUUID() + "@ejemplo.test";
		String clave = UUID.randomUUID().toString();
		Respuesta creada = soporte.post(RUTA, null, cuerpo(centro, email, 3, null), clave);
		assertThat(creada.status()).as(creada.body()).isEqualTo(201);
		UUID referencia = UUID.fromString(creada.texto("referencia"));
		assertThat(creada.texto("initPoint")).startsWith(PagoItSoporte.INIT_POINT);
		SolicitudDePreferencia pedida = pasarela.pedidas.getLast();
		assertThat(pedida.rutaDeRetorno()).isEqualTo("/compra/resultado?ref=" + referencia);
		assertThat(pedida.emailDelPagador()).isEqualTo(email);

		// La misma clave con el mismo pedido es la misma compra; con otro pedido, 409.
		assertThat(soporte.post(RUTA, null, cuerpo(centro, email, 3, null), clave).texto("referencia"))
				.isEqualTo(referencia.toString());
		assertThat(soporte.post(RUTA, null, cuerpo(centro, email, 2, null), clave).status()).isEqualTo(409);

		assertThat(estadoPublico(referencia)).isEqualTo("ESPERANDO_PAGO");
		String pagoId = aprobarPorNotificacion(referencia);
		// Mercado Pago repite el aviso: no crea otro centro.
		assertThat(soporte.notificar(pagoId).status()).isEqualTo(200);

		Map<String, Object> compra = compra(referencia);
		assertThat(compra.get("estado")).isEqualTo("LISTA");
		long organizationId = ((Number) compra.get("organization_id")).longValue();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT status FROM subscription WHERE organization_id = ?", String.class,
				organizationId)).isEqualTo("ACTIVA");
		Instant pagadoHasta = jdbc.queryForObject("SELECT pagado_hasta FROM subscription WHERE organization_id = ?",
				Timestamp.class, organizationId).toInstant();
		Instant esperado = Instant.now().atZone(ZoneId.of("America/Argentina/Cordoba")).plusMonths(3).toInstant();
		assertThat(Duration.between(pagadoHasta, esperado).abs()).isLessThan(Duration.ofMinutes(5));

		long sistema = cuentaDelSistema.accountId();
		Map<String, Object> cobro = jdbc.queryForMap(
				"SELECT origen, registrado_por, intento_id FROM subscription_cobro WHERE organization_id = ?",
				organizationId);
		assertThat(cobro.get("origen")).isEqualTo("MERCADO_PAGO");
		assertThat(((Number) cobro.get("registrado_por")).longValue()).isEqualTo(sistema);
		Map<String, Object> intento = intento(referencia);
		assertThat(intento.get("estado")).isEqualTo("APROBADO");
		assertThat(((Number) intento.get("organization_id")).longValue()).isEqualTo(organizationId);
		assertThat(intento.get("cobro_id")).isNotNull();

		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM colaborador_invitacion
				 WHERE organization_id = ? AND email_normalizado = ? AND role_code = 'ORG_ADMIN'
				   AND invitada_por_account_id = ?""", Integer.class, organizationId, email, sistema)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM notification_outbox WHERE destinatario = ? AND tipo = 'INVITACION_COLABORADOR'""",
				Integer.class, email)).isEqualTo(1);

		// La consulta publica: solo estado y correo enmascarado.
		Respuesta publica = soporte.get(RUTA + "/" + referencia, null);
		assertThat(publica.status()).isEqualTo(200);
		assertThat(publica.texto("estado")).isEqualTo("LISTA");
		assertThat(publica.texto("emailEnmascarado")).isEqualTo("d•••@ejemplo.test");
		List<String> campos = new ArrayList<>();
		publica.json().propertyNames().forEach(campos::add);
		assertThat(campos).containsExactlyInAnyOrder("referencia", "estado", "emailEnmascarado");
		assertThat(publica.body()).doesNotContain(centro).doesNotContain(email);
	}

	@Test
	void dosAvisosDelMismoPagoALaVezCreanUnSoloCentro() {
		String centro = "Compra Carrera " + UUID.randomUUID();
		UUID referencia = crearCompra(centro);
		long intentoId = ((Number) intento(referencia).get("id")).longValue();
		var aprobado = pago(pagoIdNuevo(), "approved", total(referencia), referencia);

		Desenlace<EstadoDeIntento> primero;
		Desenlace<EstadoDeIntento> segundo;
		try (CarreraDirigida carrera = new CarreraDirigida(jdbc);
				Retencion retencion = Retencion.de(dataSource, "intento_de_pago", intentoId)) {
			Future<Desenlace<EstadoDeIntento>> a =
					carrera.largarHastaBloquearse(() -> procesador.procesar(aprobado), SENTENCIA_DEL_LOCK);
			Future<Desenlace<EstadoDeIntento>> b =
					carrera.largarHastaBloquearse(() -> procesador.procesar(aprobado), SENTENCIA_DEL_LOCK);
			retencion.soltar();
			primero = CarreraDirigida.resultado(a);
			segundo = CarreraDirigida.resultado(b);
		}

		assertThat(primero.error()).isNull();
		assertThat(segundo.error()).isNull();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM subscription_cobro WHERE intento_id = ?", Integer.class,
				intentoId)).isEqualTo(1);
		assertThat(compra(referencia).get("estado")).isEqualTo("LISTA");
	}

	@Test
	void devolucionAntesDelAltaNoCreaCentroYLaCompraSeCierraDevuelta() {
		String centro = "Compra Devuelta " + UUID.randomUUID();
		UUID referencia = crearCompra(centro);
		String pagoId = pagoIdNuevo();
		lanzador.retener = true;
		assertThat(procesador.procesar(pago(pagoId, "approved", total(referencia), referencia)))
				.isEqualTo(EstadoDeIntento.APROBADO);
		assertThat(compra(referencia).get("estado")).isEqualTo("PROVISIONANDO");
		assertThat(procesador.procesar(pago(pagoId, "refunded", total(referencia), referencia)))
				.isEqualTo(EstadoDeIntento.DEVUELTO);
		lanzador.soltar();

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isZero();
		// Se cierra sola: no queda colgada A_REVISAR fuera de la bandeja, el comprador ve DEVUELTA y
		// la plataforma tiene su fila de auditoria (y su correo).
		assertThat(compra(referencia).get("estado")).isEqualTo("CERRADA");
		assertThat(compra(referencia).get("causa_revision")).isEqualTo("DEVUELTO");
		assertThat(intento(referencia).get("estado")).isEqualTo("DEVUELTO");
		assertThat(intento(referencia).get("cobro_id")).isNull();
		assertThat(estadoPublico(referencia)).isEqualTo("DEVUELTA");
		assertThat(auditorias(referencia, AuditEvents.PAGO_DEVUELTO)).isEqualTo(1);
	}

	@Test
	void otroMontoNoAdmiteReintentarYLaBandejaMuestraLaCausa() {
		String centro = "Compra Otro Monto " + UUID.randomUUID();
		UUID referencia = crearCompra(centro);
		procesador.procesar(pago(pagoIdNuevo(), "approved", total(referencia).add(BigDecimal.ONE), referencia));

		assertThat(compra(referencia).get("estado")).isEqualTo("A_REVISAR");
		IntentoDePagoDePlataformaView enBandeja = pagos.verParaPlataforma(referencia);
		assertThat(enBandeja.causaRevision()).isEqualTo(CausaDeRevision.MONTO_DISTINTO);
		assertThatThrownBy(() -> altaPorCompra.exigirReintentable(referencia))
				.isInstanceOf(CompraNoReintentableException.class)
				.hasMessageContaining("no se puede reintentar");
		// Aunque alguien saltee el control del endpoint, el alta no crea el centro ni registra el total cotizado.
		reintento.reintentar(referencia);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isZero();
		assertThat(compra(referencia).get("causa_revision")).isEqualTo("MONTO_DISTINTO");
		assertThat(intento(referencia).get("cobro_id")).isNull();
	}

	@Test
	void segundoPagoAprobadoSobreUnaCompraCerradaQuedaARevisarYAvisaSinCrearCentro() {
		String centro = "Compra Cerrada " + UUID.randomUUID();
		UUID referencia = crearCompra(centro);
		procesador.procesar(pago(pagoIdNuevo(), "approved", total(referencia).add(BigDecimal.ONE), referencia));
		pagos.resolverSinCobro(referencia, "Devuelto en Mercado Pago", cuentaDelSistema.accountId());
		assertThat(compra(referencia).get("estado")).isEqualTo("CERRADA");
		assertThat(intento(referencia).get("estado")).isEqualTo("RECHAZADO");

		// El comprador vuelve atras en el checkout y paga otra vez, ahora con el monto correcto.
		String segundo = pagoIdNuevo();
		assertThat(procesador.procesar(pago(segundo, "approved", total(referencia), referencia)))
				.isEqualTo(EstadoDeIntento.A_REVISAR);

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isZero();
		assertThat(intento(referencia).get("pago_mp_id")).isEqualTo(segundo);
		assertThat(intento(referencia).get("cobro_id")).isNull();
		assertThat(compra(referencia).get("estado")).isEqualTo("CERRADA");
		assertThat(compra(referencia).get("causa_revision")).isEqualTo("SEGUNDO_PAGO");
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event WHERE event_type = ? AND entity_type = 'IntentoDePago'
				   AND entity_id = ? AND details ->> 'pagoMpId' = ?""", Integer.class, AuditEvents.PAGO_A_REVISAR,
				((Number) intento(referencia).get("id")).longValue(), segundo)).isEqualTo(1);
		assertThat(pagos.listarParaPlataforma(EstadoDeIntento.A_REVISAR, centro,
				org.springframework.data.domain.PageRequest.of(0, 10)).getContent()).hasSize(1);
		assertThatThrownBy(() -> altaPorCompra.exigirReintentable(referencia))
				.isInstanceOf(CompraNoReintentableException.class);
	}

	@Test
	void dosReintentosDeLaPlataformaALaVezCreanUnSoloCentroYUnSoloCobro() {
		String centro = "Compra Doble Reintento " + UUID.randomUUID();
		UUID referencia = crearCompra(centro);
		jdbc.update("UPDATE plan SET ofrecido = false WHERE code = 'BASE'");
		try {
			aprobarPorNotificacion(referencia);
		} finally {
			jdbc.update("UPDATE plan SET ofrecido = true WHERE code = 'BASE'");
		}
		assertThat(compra(referencia).get("causa_revision")).isEqualTo("ALTA_FALLIDA");
		long intentoId = ((Number) intento(referencia).get("id")).longValue();

		Desenlace<Object> primero;
		Desenlace<Object> segundo;
		try (CarreraDirigida carrera = new CarreraDirigida(jdbc);
				Retencion retencion = Retencion.de(dataSource, "intento_de_pago", intentoId)) {
			Future<Desenlace<Object>> a = carrera.largarHastaBloquearse(() -> {
				altaPorCompra.exigirReintentable(referencia);
				reintento.reintentar(referencia);
				return null;
			}, SENTENCIA_DEL_LOCK);
			Future<Desenlace<Object>> b = carrera.largarHastaBloquearse(() -> {
				altaPorCompra.exigirReintentable(referencia);
				reintento.reintentar(referencia);
				return null;
			}, SENTENCIA_DEL_LOCK);
			retencion.soltar();
			primero = CarreraDirigida.resultado(a);
			segundo = CarreraDirigida.resultado(b);
		}

		assertThat(primero.error()).isNull();
		assertThat(segundo.error()).isNull();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM subscription_cobro WHERE intento_id = ?", Integer.class,
				intentoId)).isEqualTo(1);
		assertThat(compra(referencia).get("estado")).isEqualTo("LISTA");
	}

	@Test
	void altaQueFallaQuedaARevisarYElReintentoLaTermina() {
		String centro = "Compra Falla " + UUID.randomUUID();
		UUID referencia = crearCompra(centro);
		long aRevisarAntes = pagos.cantidadARevisar();
		jdbc.update("UPDATE plan SET ofrecido = false WHERE code = 'BASE'");
		try {
			aprobarPorNotificacion(referencia);
		} finally {
			jdbc.update("UPDATE plan SET ofrecido = true WHERE code = 'BASE'");
		}
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isZero();
		assertThat(compra(referencia).get("estado")).isEqualTo("A_REVISAR");
		assertThat(intento(referencia).get("estado")).isEqualTo("A_REVISAR");
		assertThat(pagos.cantidadARevisar()).isEqualTo(aRevisarAntes + 1);
		IntentoDePagoDePlataformaView enBandeja = pagos.listarParaPlataforma(EstadoDeIntento.A_REVISAR, centro,
				org.springframework.data.domain.PageRequest.of(0, 10)).getContent().getFirst();
		assertThat(enBandeja.nombreCentro()).isEqualTo(centro);
		assertThat(enBandeja.organizationId()).isNull();
		assertThat(enBandeja.estadoCompra()).isEqualTo(EstadoDeCompra.A_REVISAR);

		// Lo que hace el endpoint de la bandeja (PlatformPagoController.reintentarAlta).
		altaPorCompra.exigirReintentable(referencia);
		reintento.reintentar(referencia);

		IntentoDePagoDePlataformaView reintentado = pagos.verParaPlataforma(referencia);
		assertThat(reintentado.estadoCompra()).isEqualTo(EstadoDeCompra.LISTA);
		assertThat(reintentado.estado()).isEqualTo(EstadoDeIntento.APROBADO);
		assertThat(reintentado.organizationId()).isNotNull();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM organization WHERE name = ?", Integer.class, centro))
				.isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT status FROM subscription WHERE organization_id = ?", String.class,
				reintentado.organizationId())).isEqualTo("ACTIVA");
		assertThat(pagos.cantidadARevisar()).isEqualTo(aRevisarAntes);
	}

	@Test
	void campoTrampaRespondeIgualYNoGuardaNada() {
		int intentosAntes = jdbc.queryForObject("SELECT COUNT(*) FROM intento_de_pago", Integer.class);
		int comprasAntes = jdbc.queryForObject("SELECT COUNT(*) FROM compra_directa", Integer.class);
		Respuesta trampa = soporte.post(RUTA, null, cuerpo("Bot " + UUID.randomUUID(), "bot@ejemplo.test", 1,
				"https://spam.test"), UUID.randomUUID().toString());

		assertThat(trampa.status()).as(trampa.body()).isEqualTo(201);
		String referencia = trampa.texto("referencia");
		// La pasarela falsa no antepone la URL publica; la real si (MercadoPagoPasarela.urlPublica).
		assertThat(trampa.texto("initPoint")).isEqualTo("/compra/resultado?ref=" + referencia);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM intento_de_pago", Integer.class)).isEqualTo(intentosAntes);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM compra_directa", Integer.class)).isEqualTo(comprasAntes);
		assertThat(pasarela.pedidas).isEmpty();
		assertThat(estadoPublico(UUID.fromString(referencia))).isEqualTo("VENCIDA");
	}

	// --- apoyo ----------------------------------------------------------------------------------

	private UUID crearCompra(String centro) {
		Respuesta creada = soporte.post(RUTA, null, cuerpo(centro, "dueno-" + UUID.randomUUID() + "@ejemplo.test", 1,
				null), UUID.randomUUID().toString());
		assertThat(creada.status()).as(creada.body()).isEqualTo(201);
		return UUID.fromString(creada.texto("referencia"));
	}

	private String aprobarPorNotificacion(UUID referencia) {
		String pagoId = pagoIdNuevo();
		pasarela.pagos.put(pagoId, pago(pagoId, "approved", total(referencia), referencia));
		Respuesta aviso = soporte.notificar(pagoId);
		assertThat(aviso.status()).as(aviso.body()).isEqualTo(200);
		return pagoId;
	}

	private String estadoPublico(UUID referencia) {
		Respuesta r = soporte.get(RUTA + "/" + referencia, null);
		assertThat(r.status()).as(r.body()).isEqualTo(200);
		return r.texto("estado");
	}

	private BigDecimal total(UUID referencia) {
		return jdbc.queryForObject("SELECT total FROM intento_de_pago WHERE referencia = ?", BigDecimal.class,
				referencia);
	}

	private int auditorias(UUID referencia, String evento) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE event_type = ? AND entity_type = 'IntentoDePago'"
				+ " AND entity_id = (SELECT id FROM intento_de_pago WHERE referencia = ?)", Integer.class, evento, referencia);
	}

	private Map<String, Object> intento(UUID referencia) {
		return jdbc.queryForMap("SELECT * FROM intento_de_pago WHERE referencia = ?", referencia);
	}

	private Map<String, Object> compra(UUID referencia) {
		return jdbc.queryForMap("""
				SELECT c.* FROM compra_directa c JOIN intento_de_pago i ON i.id = c.intento_id
				 WHERE i.referencia = ?""", referencia);
	}

	private static String cuerpo(String centro, String email, int meses, String trampa) {
		return """
				{"planCode":"BASE","servicios":["KINESIOLOGIA"],"adicionales":["IA"],"meses":%d,\
				"nombre":"Sintetica","apellido":"DePrueba","email":"%s","nombreCentro":"%s","ciudad":"Cordoba",\
				"aceptaTerminos":true,"versionTerminos":"%s"%s}""".formatted(meses, email, centro, TERMINOS,
				trampa == null ? "" : ",\"sitioWeb\":\"" + trampa + "\"");
	}

	/** Precios del plan BASE en dolares y un tipo de cambio, como {@link PagoItSoporte#cargarPrecios}. */
	private void cargarPrecios() {
		jdbc.update("""
				INSERT INTO precio (concepto, codigo, servicios, monto_mensual, vigente_desde, cargado_por) VALUES
				  ('PLAN', 'BASE', 'ACTIVIDADES', 10.00, clock_timestamp() - interval '1 day', 1),
				  ('PLAN', 'BASE', 'KINESIOLOGIA', 15.00, clock_timestamp() - interval '1 day', 1),
				  ('PLAN', 'BASE', 'AMBOS', 20.00, clock_timestamp() - interval '1 day', 1),
				  ('ADICIONAL', 'IA', NULL, 15.00, clock_timestamp() - interval '1 day', 1)""");
		jdbc.update("""
				INSERT INTO tipo_de_cambio (ars_por_usd, vigente_desde, cargado_por)
				VALUES (?, clock_timestamp() - interval '1 day', 1)""", PagoItSoporte.ARS_POR_USD);
	}
}
