package com.akine.billing;

import com.akine.TestcontainersConfiguration;
import com.akine.billing.EgresoItFixture.Tenant;
import com.akine.billing.application.CajaService;
import com.akine.billing.application.ContraparteDeMovimiento;
import com.akine.billing.application.EgresoService;
import com.akine.billing.application.EgresoView;
import com.akine.billing.application.MovimientoCajaService;
import com.akine.billing.application.MovimientoCajaView;
import com.akine.billing.application.MovimientoManualCommand;
import com.akine.billing.application.MovimientosDelPeriodo;
import com.akine.billing.application.MovimientosDelPeriodo.MovimientoDelPeriodo;
import com.akine.billing.application.MovimientosDelPeriodo.Resumen;
import com.akine.billing.application.PagoEgresoService;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.OrigenMovimiento;
import com.akine.billing.domain.TipoMovimiento;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * La pantalla Movimientos contra el motor: el filtro por periodo y por origen, la contraparte que
 * resuelve la consulta con joins de {@code billing} y el resumen neto de reversiones.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class MovimientosDelPeriodoIT {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private CajaService cajaService;
	@Autowired private EgresoService egresoService;
	@Autowired private PagoEgresoService pagoService;
	@Autowired private MovimientoCajaService movimientoService;
	@Autowired private MovimientosDelPeriodo periodo;

	private EgresoItFixture fixture;

	@BeforeEach
	void preparar() {
		fixture = new EgresoItFixture(jdbc, cajaService, egresoService, pagoService);
	}

	@Test
	@DisplayName("lista el dia con su contraparte, filtra por origen y deja afuera lo que cae fuera del periodo")
	void lista_filtra_y_resuelve_contraparte() {
		Tenant tenant = fixture.crearTenant();
		fixture.abrirCaja(tenant, "5000.00");
		MovimientoCajaView ingreso = mover(tenant, TipoMovimiento.INGRESO, "1000.00");
		EgresoView egreso = fixture.registrarYConfirmar(tenant, "200.00");
		fixture.pagarEnEfectivo(tenant, egreso.id(), "200.00");
		LocalDate hoy = ingreso.fechaNegocio();

		List<MovimientoDelPeriodo> todos = periodo.listar(
				tenant.actor(), tenant.consultorioId(), hoy, hoy, null, null, 50, 0);
		assertThat(todos).hasSize(2);
		MovimientoDelPeriodo pagoDelEgreso = todos.stream()
				.filter(m -> m.movimiento().tipoOrigen().equals("PAGO_EGRESO"))
				.findFirst().orElseThrow();
		assertThat(pagoDelEgreso.contraparte())
				.isEqualTo(new ContraparteDeMovimiento(
						ContraparteDeMovimiento.EGRESO, egreso.id(), "Lic. Externa Sintetica"));
		assertThat(todos.stream().filter(m -> m.movimiento().id() == ingreso.id()).findFirst().orElseThrow()
				.contraparte())
				.as("un manual no tiene contraparte")
				.isNull();

		assertThat(periodo.listar(tenant.actor(), tenant.consultorioId(), hoy, hoy, null,
				Set.of(OrigenMovimiento.MANUAL), 50, 0))
				.extracting(m -> m.movimiento().id())
				.containsExactly(ingreso.id());
		assertThat(periodo.listar(tenant.actor(), tenant.consultorioId(), hoy.plusDays(1), null, null,
				null, 50, 0))
				.as("desde manana no hay nada")
				.isEmpty();
	}

	@Test
	@DisplayName("el resumen descuenta las reversiones y abre por medio")
	void resumen_neto_de_reversiones() {
		Tenant tenant = fixture.crearTenant();
		fixture.abrirCaja(tenant, "5000.00");
		MovimientoCajaView ingreso = mover(tenant, TipoMovimiento.INGRESO, "1000.00");
		movimientoService.registrarManual(tenant.actor(), tenant.consultorioId(),
				new MovimientoManualCommand(TipoMovimiento.EGRESO, MedioDePago.TRANSFERENCIA,
						new BigDecimal("300.00"), "Gasto sintetico", UUID.randomUUID().toString()));
		movimientoService.revertir(tenant.actor(), tenant.consultorioId(), ingreso.id(),
				"Cargado por error");
		LocalDate hoy = ingreso.fechaNegocio();

		Resumen resumen = periodo.resumen(tenant.actor(), tenant.consultorioId(), hoy, hoy);

		assertThat(resumen.ingresos()).isEqualByComparingTo("0.00");
		assertThat(resumen.egresos()).isEqualByComparingTo("300.00");
		assertThat(resumen.neto()).isEqualByComparingTo("-300.00");
		assertThat(resumen.porMedio()).extracting(MovimientosDelPeriodo.TotalPorMedio::medio)
				.containsExactly("EFECTIVO", "TRANSFERENCIA");
	}

	@Test
	@DisplayName("desde posterior a hasta es 400, no una lista vacia")
	void periodo_invertido_se_rechaza() {
		Tenant tenant = fixture.crearTenant();
		LocalDate hoy = LocalDate.now();

		assertThatThrownBy(() -> periodo.listar(tenant.actor(), tenant.consultorioId(), hoy,
				hoy.minusDays(1), null, null, 50, 0))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("desde no puede ser posterior");
		assertThatThrownBy(() -> periodo.resumen(tenant.actor(), tenant.consultorioId(), hoy,
				hoy.minusDays(1)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private MovimientoCajaView mover(Tenant tenant, TipoMovimiento tipo, String importe) {
		return movimientoService.registrarManual(tenant.actor(), tenant.consultorioId(),
				new MovimientoManualCommand(tipo, MedioDePago.EFECTIVO, new BigDecimal(importe),
						"Movimiento sintetico", UUID.randomUUID().toString()));
	}
}
