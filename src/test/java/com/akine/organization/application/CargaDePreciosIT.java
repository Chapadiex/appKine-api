package com.akine.organization.application;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.PrecioService.CargaDePrecios;
import com.akine.organization.application.PrecioService.CargaDePrecios.EscalonNuevo;
import com.akine.organization.application.PrecioService.CargaDePrecios.PrecioNuevo;
import com.akine.organization.application.PrecioService.PreciosVigentes;
import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.TipoDeCambio;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cargar una tanda de precios y un tipo de cambio contra PostgreSQL (spec §4 y §16): el advisory lock, la
 * vigencia unica por tanda y los INSERT reales. Mismas propiedades que {@link PagoIT} para
 * compartir el contexto.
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
class CargaDePreciosIT {

	private static final long PLATAFORMA = 1L;

	@Autowired PrecioService precios;
	@Autowired TipoDeCambioService tiposDeCambio;
	@Autowired JdbcTemplate jdbc;

	@Test
	void tandaCompletaSeInsertaYUnaVigenciaRepetidaEs400() {
		// Vigencia futura y propia: no cambia lo vigente para los demas IT que comparten la base.
		Instant desde = Instant.parse("2099-01-01T00:00:00Z")
				.plusSeconds(ThreadLocalRandom.current().nextLong(1, 30_000_000L)).truncatedTo(ChronoUnit.SECONDS);
		CargaDePrecios carga = new CargaDePrecios(preciosDeUnaTandaCompleta(),
				List.of(new EscalonNuevo(3, new BigDecimal("5")), new EscalonNuevo(12, new BigDecimal("15.5"))), desde);

		PreciosVigentes cargados = precios.cargar(carga, PLATAFORMA);

		int esperados = carga.precios().size();
		assertThat(cargados.precios()).hasSize(esperados);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM precio WHERE vigente_desde = ?", Integer.class,
				Timestamp.from(desde))).isEqualTo(esperados);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM descuento_por_meses WHERE vigente_desde = ?",
				Integer.class, Timestamp.from(desde))).isEqualTo(2);
		PreciosVigentes enEseMomento = precios.vigentes(desde);
		assertThat(enEseMomento.precios()).extracting(Precio::vigenteDesde).containsOnly(desde);
		assertThat(enEseMomento.escalones()).extracting(DescuentoPorMeses::porcentaje)
				.usingElementComparator(BigDecimal::compareTo)
				.containsExactly(new BigDecimal("5"), new BigDecimal("15.5"));
		assertThat(precios.historial()).anySatisfy(t ->
				assertThat(t.precios()).extracting(Precio::vigenteDesde).containsOnly(desde));
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event WHERE event_type = 'PRECIOS_CAMBIADOS' AND details ->> 'vigenteDesde' = ?""",
				Integer.class, desde.toString())).isEqualTo(1);

		assertThatThrownBy(() -> precios.cargar(carga, PLATAFORMA))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("vigencia");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM precio WHERE vigente_desde = ?", Integer.class,
				Timestamp.from(desde))).as("la segunda carga no inserta nada").isEqualTo(esperados);
	}

	/** Un tipo de cambio se carga con su lock; repetir la vigencia es 400 y no inserta otro. */
	@Test
	void tipoDeCambioSeCargaYUnaVigenciaRepetidaEs400() {
		Instant desde = Instant.parse("2099-01-01T00:00:00Z")
				.plusSeconds(ThreadLocalRandom.current().nextLong(1, 30_000_000L)).truncatedTo(ChronoUnit.SECONDS);

		TipoDeCambio cargado = tiposDeCambio.cargar(new BigDecimal("1234.56"), desde, PLATAFORMA);

		assertThat(cargado.vigenteDesde()).isEqualTo(desde);
		assertThat(jdbc.queryForObject("SELECT ars_por_usd FROM tipo_de_cambio WHERE vigente_desde = ?",
				BigDecimal.class, Timestamp.from(desde))).isEqualByComparingTo("1234.56");
		assertThat(tiposDeCambio.vigente(desde)).hasValueSatisfying(t ->
				assertThat(t.arsPorUsd()).isEqualByComparingTo("1234.56"));
		assertThat(tiposDeCambio.historial()).anySatisfy(t -> assertThat(t.vigenteDesde()).isEqualTo(desde));
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event WHERE event_type = 'TIPO_DE_CAMBIO_CAMBIADO'
				   AND details ->> 'vigenteDesde' = ?""", Integer.class, desde.toString())).isEqualTo(1);

		assertThatThrownBy(() -> tiposDeCambio.cargar(new BigDecimal("1300"), desde, PLATAFORMA))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("vigencia");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM tipo_de_cambio WHERE vigente_desde = ?", Integer.class,
				Timestamp.from(desde))).isEqualTo(1);
	}

	/** Un precio por cada plan ofrecido de la base y cada combinacion de servicios, y la IA. */
	private List<PrecioNuevo> preciosDeUnaTandaCompleta() {
		List<PrecioNuevo> lista = new ArrayList<>();
		for (String plan : jdbc.queryForList("SELECT code FROM plan WHERE active AND ofrecido", String.class)) {
			for (CombinacionDeServicios servicios : CombinacionDeServicios.values()) {
				lista.add(new PrecioNuevo(ConceptoDePrecio.PLAN, plan, servicios, new BigDecimal("30.00")));
			}
		}
		lista.add(new PrecioNuevo(ConceptoDePrecio.ADICIONAL, "IA", null, new BigDecimal("15")));
		return lista;
	}
}
