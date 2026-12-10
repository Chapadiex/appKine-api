package com.akine.billing;

import com.akine.TestcontainersConfiguration;
import com.akine.billing.PresentacionItFixture.Tenant;
import com.akine.billing.application.LiquidacionService;
import com.akine.billing.application.LiquidacionService.EstadoDeCuenta;
import com.akine.billing.application.LiquidacionService.Imputacion;
import com.akine.billing.application.LiquidacionService.Ingreso;
import com.akine.billing.application.LiquidacionService.IngresoView;
import com.akine.billing.application.PresentacionCommands;
import com.akine.billing.application.PresentacionService;
import com.akine.billing.application.PresentacionView;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.PresentacionAjuste;
import com.akine.billing.domain.exception.PresentacionNoConciliaException;
import com.akine.billing.domain.exception.PresentacionSaldoInsuficienteException;
import com.akine.billing.domain.exception.SaldoNoSeDaDeBajaException;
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
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Lo que pasa despues de presentar, contra el motor (V59, RQ-LIQ-01 a 07): un ingreso repartido entre
 * dos liquidaciones, la retencion que explica la diferencia, el cierre, el estado de cuenta y la baja
 * del resto de un debito.
 *
 * <p>Contra PostgreSQL y no con dobles porque todo lo que importa aca es del motor: el CHECK
 * {@code ck_presentacion_saldo_cuadra} con la retencion adentro, los {@code UPDATE} condicionales y que
 * un ingreso mal repartido no deje ninguna parte escrita.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class LiquidacionIngresoIT {

	@Autowired private PresentacionService presentacionService;
	@Autowired private LiquidacionService liquidaciones;
	@Autowired private JdbcTemplate jdbc;

	private PresentacionItFixture fixture;
	private Tenant tenant;

	@BeforeEach
	void armar() {
		fixture = new PresentacionItFixture(jdbc, presentacionService);
		tenant = fixture.crearTenant();
	}

	@Test
	@DisplayName("un ingreso de 9700 paga dos liquidaciones; la retencion de 300 explica el resto y se cierra")
	void ingreso_repartido_retencion_y_cierre() {
		PresentacionView primera = fixture.loteConfirmado(tenant, "6000.00");
		PresentacionView segunda = fixture.loteConfirmado(tenant, "4000.00");

		IngresoView ingreso = liquidaciones.ingresar(tenant.actor(), tenant.consultorioId(), tenant.financiadorId(),
				ingreso("9700.00", "clave-1", new Imputacion(primera.id(), new BigDecimal("5700.00")),
						new Imputacion(segunda.id(), new BigDecimal("4000.00"))));

		assertThat(ingreso.pagos()).hasSize(2);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(DISTINCT ingreso_id) FROM financiador_pago
				 WHERE organization_id = ? AND ingreso_id IS NOT NULL
				""", Integer.class, tenant.organizationId())).as("las dos partes comparten el ingreso").isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM movimiento_caja WHERE organization_id = ? AND tipo_origen = 'PAGO_FINANCIADOR'
				""", Integer.class, tenant.organizationId())).as("un asiento por parte").isEqualTo(2);
		assertThat((BigDecimal) lote(primera.id()).get("saldo")).isEqualByComparingTo("300.00");
		assertThat((BigDecimal) lote(segunda.id()).get("saldo")).isEqualByComparingTo("0.00");

		// El reintento con la misma clave no mueve nada dos veces.
		IngresoView reintento = liquidaciones.ingresar(tenant.actor(), tenant.consultorioId(),
				tenant.financiadorId(), ingreso("9700.00", "clave-1",
						new Imputacion(primera.id(), new BigDecimal("5700.00")),
						new Imputacion(segunda.id(), new BigDecimal("4000.00"))));
		assertThat(reintento.ingresoId()).isEqualTo(ingreso.ingresoId());
		assertThat((BigDecimal) lote(primera.id()).get("total_cobrado")).isEqualByComparingTo("5700.00");

		// Con saldo no se cierra: la diferencia hay que nombrarla.
		assertThatThrownBy(() -> presentacionService.conciliar(
				tenant.actor(), tenant.consultorioId(), primera.id()))
				.isInstanceOf(PresentacionNoConciliaException.class);

		liquidaciones.registrarAjuste(tenant.actor(), tenant.consultorioId(), primera.id(),
				PresentacionAjuste.Tipo.RETENCION, new BigDecimal("300.00"), "Retencion de ingresos brutos");
		Map<String, Object> conRetencion = lote(primera.id());
		assertThat((BigDecimal) conRetencion.get("total_retenido")).isEqualByComparingTo("300.00");
		assertThat((BigDecimal) conRetencion.get("saldo")).isEqualByComparingTo("0.00");

		presentacionService.conciliar(tenant.actor(), tenant.consultorioId(), primera.id());
		// La retencion no devuelve nada a presentar: la prestacion queda paga entera.
		long obligacionId = primera.items().getFirst().obligacionId();
		assertThat(jdbc.queryForObject("SELECT estado FROM obligacion WHERE id = ?", String.class, obligacionId))
				.isEqualTo("PAGADA");

		EstadoDeCuenta cuenta = liquidaciones.estadoDeCuenta(
				tenant.actor(), tenant.consultorioId(), tenant.financiadorId());
		assertThat(cuenta.totalPresentado()).isEqualByComparingTo("10000.00");
		assertThat(cuenta.totalRetenido()).isEqualByComparingTo("300.00");
		assertThat(cuenta.totalCobrado()).isEqualByComparingTo("9700.00");
		assertThat(cuenta.saldo()).isEqualByComparingTo("0.00");
		assertThat(cuenta.pagos()).hasSize(2);
		assertThat(liquidaciones.ajustesDe(tenant.actor(), tenant.consultorioId(), primera.id()))
				.singleElement().satisfies(ajuste -> assertThat(ajuste.tipo()).isEqualTo("RETENCION"));
	}

	@Test
	@DisplayName("un ingreso mal repartido, o con una parte que no entra, no deja ninguna parte escrita")
	void todo_o_nada() {
		PresentacionView primera = fixture.loteConfirmado(tenant, "6000.00");
		PresentacionView segunda = fixture.loteConfirmado(tenant, "4000.00");

		assertThatThrownBy(() -> liquidaciones.ingresar(tenant.actor(), tenant.consultorioId(),
				tenant.financiadorId(), ingreso("9000.00", null,
						new Imputacion(primera.id(), new BigDecimal("5000.00")),
						new Imputacion(segunda.id(), new BigDecimal("3000.00")))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no suma lo ingresado");

		// La primera parte entra; la segunda supera su saldo: no queda ninguna.
		assertThatThrownBy(() -> liquidaciones.ingresar(tenant.actor(), tenant.consultorioId(),
				tenant.financiadorId(), ingreso("10500.00", null,
						new Imputacion(primera.id(), new BigDecimal("6000.00")),
						new Imputacion(segunda.id(), new BigDecimal("4500.00")))))
				.isInstanceOf(PresentacionSaldoInsuficienteException.class);

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM financiador_pago WHERE organization_id = ?",
				Integer.class, tenant.organizationId())).isZero();
		assertThat((BigDecimal) lote(primera.id()).get("saldo")).isEqualByComparingTo("6000.00");

		// Lo presentado y sin cobrar aparece en el estado de cuenta, con su antiguedad.
		EstadoDeCuenta cuenta = liquidaciones.estadoDeCuenta(
				tenant.actor(), tenant.consultorioId(), tenant.financiadorId());
		assertThat(cuenta.liquidaciones()).hasSize(2);
		assertThat(cuenta.antiguedad()).hasSize(4);
		assertThat(cuenta.antiguedad().getFirst().saldo()).isEqualByComparingTo("10000.00");
		assertThat(cuenta.antiguedad().getFirst().liquidaciones()).isEqualTo(2);

		// El resumen de todas las obras sociales suma lo mismo, agrupado en la base.
		assertThat(liquidaciones.resumenDeFinanciadores(tenant.actor(), tenant.consultorioId()))
				.singleElement().satisfies(fila -> {
					assertThat(fila.financiadorId()).isEqualTo(tenant.financiadorId());
					assertThat(fila.totalPresentado()).isEqualByComparingTo(cuenta.totalPresentado());
					assertThat(fila.saldo()).isEqualByComparingTo(cuenta.saldo());
					assertThat(fila.sinPresentar()).isEqualByComparingTo(cuenta.sinPresentar());
					assertThat(fila.prestacionesSinPresentar()).isEqualTo(cuenta.prestacionesSinPresentar());
				});
	}

	@Test
	@DisplayName("el resto de un debito parcial se da de baja con motivo y deja de estar para presentar")
	void baja_del_resto_de_un_debito() {
		PresentacionView lote = fixture.loteConfirmado(tenant, "6000.00");
		long itemId = lote.items().getFirst().id();
		long obligacionId = lote.items().getFirst().obligacionId();

		// Sin ningun cobro no hay nada que dar de baja: esa deuda se anula.
		// (Ademas esta viva en la liquidacion: se rechaza antes por eso.)
		presentacionService.debitar(tenant.actor(), tenant.consultorioId(), lote.id(), itemId,
				new PresentacionCommands.Debito(new BigDecimal("1000.00"), "No reconoce la sesion"));
		liquidaciones.ingresar(tenant.actor(), tenant.consultorioId(), tenant.financiadorId(),
				ingreso("5000.00", null, new Imputacion(lote.id(), new BigDecimal("5000.00"))));
		presentacionService.conciliar(tenant.actor(), tenant.consultorioId(), lote.id());

		EstadoDeCuenta antes = liquidaciones.estadoDeCuenta(
				tenant.actor(), tenant.consultorioId(), tenant.financiadorId());
		assertThat(antes.sinPresentar()).as("el resto del debito vuelve a estar para presentar")
				.isEqualByComparingTo("1000.00");
		assertThat(antes.prestacionesSinPresentar()).isEqualTo(1);

		long version = jdbc.queryForObject("SELECT version FROM obligacion WHERE id = ?", Long.class, obligacionId);
		BigDecimal resignado = liquidaciones.darDeBajaElSaldo(tenant.actor(), tenant.consultorioId(), obligacionId,
				"No admite reclamo", version);

		assertThat(resignado).isEqualByComparingTo("1000.00");
		Map<String, Object> deuda = jdbc.queryForMap(
				"SELECT estado, saldo, saldo_dado_de_baja, baja_motivo FROM obligacion WHERE id = ?", obligacionId);
		assertThat(deuda.get("estado")).isEqualTo("PAGADA");
		assertThat((BigDecimal) deuda.get("saldo")).isEqualByComparingTo("0.00");
		assertThat((BigDecimal) deuda.get("saldo_dado_de_baja")).isEqualByComparingTo("1000.00");
		assertThat(deuda.get("baja_motivo")).isEqualTo("No admite reclamo");

		EstadoDeCuenta despues = liquidaciones.estadoDeCuenta(
				tenant.actor(), tenant.consultorioId(), tenant.financiadorId());
		assertThat(despues.sinPresentar()).isEqualByComparingTo("0.00");

		// Ya saldada, no hay nada mas que dar de baja.
		long versionNueva = jdbc.queryForObject(
				"SELECT version FROM obligacion WHERE id = ?", Long.class, obligacionId);
		assertThatThrownBy(() -> liquidaciones.darDeBajaElSaldo(
				tenant.actor(), tenant.consultorioId(), obligacionId, "otra vez", versionNueva))
				.isInstanceOf(SaldoNoSeDaDeBajaException.class);
	}

	private static Ingreso ingreso(String importe, String clave, Imputacion... imputaciones) {
		return new Ingreso(new BigDecimal(importe), MedioDePago.TRANSFERENCIA,
				LocalDate.now(ZoneId.of(PresentacionItFixture.ZONA)), "TRF-0001", clave, List.of(imputaciones));
	}

	private Map<String, Object> lote(long presentacionId) {
		return jdbc.queryForMap("""
				SELECT saldo, total_presentado, total_debitado, total_cobrado, total_retenido
				  FROM presentacion WHERE id = ?
				""", presentacionId);
	}
}
