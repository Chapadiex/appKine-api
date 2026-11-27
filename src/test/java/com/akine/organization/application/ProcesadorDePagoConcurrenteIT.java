package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.activity.ActividadItFixture.Desenlace;
import com.akine.activity.CarreraDirigida;
import com.akine.activity.CarreraDirigida.Retencion;
import com.akine.organization.application.PagoItSoporte.PasarelaFalsa;
import com.akine.organization.application.PagoItSoporte.Sesion;
import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.domain.EstadoDeIntento;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.Future;

import static com.akine.organization.application.PagoItSoporte.pago;
import static com.akine.organization.application.PagoItSoporte.pagoIdNuevo;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * El caso que rompe el diseño (spec §13.8): el mismo pago aprobado llega dos veces a la vez —dos
 * notificaciones repetidas, o una notificacion y el retorno del usuario—. Con el intento retenido
 * {@code FOR UPDATE} desde otra conexion, las dos se largan y se esperan bloqueadas en esa fila;
 * al soltarla, una registra el cobro y la otra relee {@code APROBADO} y no hace nada.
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
class ProcesadorDePagoConcurrenteIT {

	private static final String SENTENCIA_DEL_LOCK = "%from intento_de_pago%referencia%";

	@LocalServerPort int puerto;
	@Autowired JdbcTemplate jdbc;
	@Autowired DataSource dataSource;
	@Autowired PasarelaFalsa pasarela;
	@Autowired ProcesadorDePago procesador;

	@Test
	void dosProcesarDelMismoPagoRegistranUnSoloCobro() {
		PagoItSoporte soporte = new PagoItSoporte(puerto, jdbc);
		Sesion s = soporte.altaCompleta("mp-carrera");
		soporte.cargarPrecios(s.organizationId());
		UUID referencia = soporte.intentoCreado(s, 1);
		long intentoId = jdbc.queryForObject("SELECT id FROM intento_de_pago WHERE referencia = ?", Long.class,
				referencia);
		BigDecimal total = jdbc.queryForObject("SELECT total FROM intento_de_pago WHERE id = ?", BigDecimal.class,
				intentoId);
		PagoInformado aprobado = pago(pagoIdNuevo(), "approved", total, referencia);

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
		assertThat(primero.valor()).isEqualTo(EstadoDeIntento.APROBADO);
		assertThat(segundo.valor()).isEqualTo(EstadoDeIntento.APROBADO);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM subscription_cobro WHERE intento_id = ?",
				Integer.class, intentoId)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM subscription_cobro WHERE organization_id = ?",
				Integer.class, s.organizationId())).isEqualTo(1);
	}
}
