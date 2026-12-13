package com.akine.scheduling;

import com.akine.TestcontainersConfiguration;
import com.akine.billing.application.CajaService;
import com.akine.billing.application.MovimientoCajaService;
import com.akine.billing.application.MovimientoManualCommand;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.TipoMovimiento;
import com.akine.live.application.CambiosEnVivo;
import com.akine.live.application.CambiosEnVivo.Cambio;
import com.akine.person.spi.CoberturasAplicablesDirectory;
import com.akine.person.spi.ElegibilidadAdministrativaDirectory;
import com.akine.scheduling.AgendaFixtures.Fixture;
import com.akine.scheduling.application.CicloDeRecepcionService;
import com.akine.scheduling.application.ReservaCommand;
import com.akine.scheduling.application.TurnoService;
import com.akine.scheduling.application.TurnoView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los triggers de V102 contra Postgres real: lo grabado llega a {@link CambiosEnVivo} por
 * LISTEN/NOTIFY, recien al hacer commit, y lo deshecho no llega nunca.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class CambiosEnVivoDeTurnosIT {

	private static final LocalDate LUNES = LocalDate.of(2027, 3, 8);
	private static final ZoneId ZONA = ZoneId.of(AgendaFixtures.ZONA);

	@Autowired private TurnoService turnoService;
	@Autowired private CicloDeRecepcionService recepcion;
	@Autowired private CambiosEnVivo cambios;
	@Autowired private CajaService caja;
	@Autowired private MovimientoCajaService movimientos;
	@Autowired private JdbcTemplate jdbc;
	@Autowired private TransactionTemplate transacciones;

	@MockitoBean private CoberturasAplicablesDirectory coberturas;
	@MockitoBean private ElegibilidadAdministrativaDirectory elegibilidad;

	private final LinkedBlockingQueue<Cambio> llegados = new LinkedBlockingQueue<>();
	private Fixture fixture;
	private CambiosEnVivo.Suscripcion suscripcion;

	@BeforeEach
	void suscribir() {
		fixture = new AgendaFixtures(jdbc).crear(1);
		suscripcion = cambios.suscribir(fixture.organizationId(), fixture.consultorioId(),
				Set.of(CambiosEnVivo.TURNOS, CambiosEnVivo.CAJA, CambiosEnVivo.COBROS), llegados::add);
	}

	@AfterEach
	void soltar() {
		suscripcion.close();
	}

	@Test
	@DisplayName("una reserva avisa un alta de turnos con su id y la cuenta que la hizo")
	void la_reserva_avisa_un_alta() throws InterruptedException {
		TurnoView turno = reservar(9);

		Cambio alta = esperar(c -> c.tipo().equals("alta"));
		assertThat(alta.tema()).isEqualTo(CambiosEnVivo.TURNOS);
		assertThat(alta.ids()).containsExactly(turno.id());
		assertThat(alta.cuentaId()).isEqualTo(fixture.actor().accountId());
		assertThat(alta.organizationId()).isEqualTo(fixture.organizationId());
		assertThat(alta.personaIds()).as("el paciente del turno").containsExactly(fixture.personaA());
	}

	@Test
	@DisplayName("la llegada del paciente avisa un cambio de ese turno")
	void la_llegada_avisa_un_cambio() throws InterruptedException {
		TurnoView turno = reservar(10);
		esperar(c -> c.tipo().equals("alta"));
		llegados.clear();

		recepcion.registrarLlegada(fixture.actor(), fixture.consultorioId(), turno.id());

		Cambio cambio = esperar(c -> c.tipo().equals("cambio"));
		assertThat(cambio.tema()).isEqualTo(CambiosEnVivo.TURNOS);
		assertThat(cambio.ids()).contains(turno.id());
		assertThat(cambio.personaIds()).containsExactly(fixture.personaA());
	}

	@Test
	@DisplayName("lo deshecho con rollback no avisa nada; lo mismo con commit, si")
	void el_rollback_no_avisa() throws InterruptedException {
		TurnoView turno = reservar(11);
		esperar(c -> c.tipo().equals("alta"));
		llegados.clear();

		transacciones.executeWithoutResult(estado -> {
			jdbc.update("UPDATE turno SET observaciones = 'deshecho' WHERE id = ?", turno.id());
			estado.setRollbackOnly();
		});
		assertThat(llegados.poll(1500, TimeUnit.MILLISECONDS)).as("rollback: nada").isNull();

		jdbc.update("UPDATE turno SET observaciones = 'grabado' WHERE id = ?", turno.id());
		assertThat(esperar(c -> c.tipo().equals("cambio")).ids()).containsExactly(turno.id());
	}

	@Test
	@DisplayName("otra sede no recibe los cambios de esta")
	void otra_sede_no_se_entera() throws InterruptedException {
		LinkedBlockingQueue<Cambio> ajenos = new LinkedBlockingQueue<>();
		try (CambiosEnVivo.Suscripcion otra = cambios.suscribir(fixture.organizationId(),
				fixture.consultorioId() + 100_000, Set.of(CambiosEnVivo.TURNOS), ajenos::add)) {
			reservar(12);
			esperar(c -> c.tipo().equals("alta"));
			assertThat(ajenos.poll(500, TimeUnit.MILLISECONDS)).isNull();
		}
	}

	@Test
	@DisplayName("abrir la caja avisa un cambio de caja y un movimiento avisa un alta con quien lo registro")
	void la_caja_avisa() throws InterruptedException {
		var actor = new com.akine.billing.application.OperatingActor(fixture.actor().accountId(), false,
				fixture.organizationId(), fixture.consultorioId());
		caja.abrir(actor, fixture.consultorioId(), new BigDecimal("1000"), "ARS");
		Cambio apertura = esperar(c -> c.tema().equals(CambiosEnVivo.CAJA));
		assertThat(apertura.tipo()).isEqualTo("cambio");

		var movimiento = movimientos.registrarManual(actor, fixture.consultorioId(), new MovimientoManualCommand(
				TipoMovimiento.EGRESO, MedioDePago.EFECTIVO, new BigDecimal("300"), "Insumos", "vivo-1"));
		Cambio alta = esperar(c -> c.tema().equals(CambiosEnVivo.CAJA) && c.tipo().equals("alta"));
		assertThat(alta.ids()).containsExactly(movimiento.id());
		assertThat(alta.cuentaId()).isEqualTo(actor.accountId());
	}

	@Test
	@DisplayName("un cobro avisa un alta de cobros con el paciente; anularlo avisa un cambio con quien lo anulo")
	void el_cobro_avisa_con_el_paciente() throws InterruptedException {
		long cuenta = fixture.actor().accountId();
		Long cobroId = jdbc.queryForObject("""
				INSERT INTO cobro (organization_id, consultorio_id, persona_id, total, moneda, comprobante_numero,
				                   cobrado_en, cobrado_por_cuenta_id, created_at, updated_at, version)
				VALUES (?, ?, ?, 4000, 'ARS', 990001, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)
				RETURNING id""", Long.class,
				fixture.organizationId(), fixture.consultorioId(), fixture.personaA(), cuenta);

		Cambio alta = esperar(c -> c.tema().equals(CambiosEnVivo.COBROS));
		assertThat(alta.tipo()).isEqualTo("alta");
		assertThat(alta.ids()).containsExactly(cobroId);
		assertThat(alta.personaIds()).containsExactly(fixture.personaA());
		assertThat(alta.cuentaId()).isEqualTo(cuenta);

		jdbc.update("UPDATE cobro SET deleted_at = CURRENT_TIMESTAMP, anulado_por_cuenta_id = ?, "
				+ "motivo_anulacion = 'prueba' WHERE id = ?", cuenta, cobroId);
		Cambio anulacion = esperar(c -> c.tema().equals(CambiosEnVivo.COBROS));
		assertThat(anulacion.tipo()).isEqualTo("cambio");
		assertThat(anulacion.personaIds()).containsExactly(fixture.personaA());
		assertThat(anulacion.cuentaId()).isEqualTo(cuenta);
	}

	private TurnoView reservar(int hora) {
		Instant inicio = LUNES.atTime(hora, 0).atZone(ZONA).toInstant();
		return turnoService.reservar(fixture.actor(), fixture.consultorioId(), fixture.ofertaId(),
				new ReservaCommand(fixture.personaA(), inicio, fixture.profesionalMembershipId(), null)).turno();
	}

	/** El primer cambio que cumple, descartando otros (la reserva tambien puede tocar el turno). */
	private Cambio esperar(java.util.function.Predicate<Cambio> buscado) throws InterruptedException {
		long hasta = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		List<Cambio> vistos = new java.util.ArrayList<>();
		while (System.nanoTime() < hasta) {
			Cambio c = llegados.poll(200, TimeUnit.MILLISECONDS);
			if (c == null) {
				continue;
			}
			if (buscado.test(c)) {
				return c;
			}
			vistos.add(c);
		}
		throw new AssertionError("No llego el cambio esperado; llegaron: " + vistos);
	}
}
