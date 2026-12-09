package com.akine.billing.application;

import com.akine.billing.application.LiquidacionService.Imputacion;
import com.akine.billing.application.LiquidacionService.Ingreso;
import com.akine.billing.application.LiquidacionService.LiquidacionConSaldo;
import com.akine.billing.application.LiquidacionService.TramoDeAntiguedad;
import com.akine.billing.domain.EstadoPresentacion;
import com.akine.billing.domain.MedioDePago;
import com.akine.billing.domain.Obligacion;
import com.akine.billing.domain.Presentacion;
import com.akine.billing.domain.PresentacionAjuste;
import com.akine.billing.domain.PresentacionItem;
import com.akine.billing.domain.exception.ObligacionNotAccessibleException;
import com.akine.billing.domain.exception.ObligacionYaPresentadaException;
import com.akine.billing.domain.exception.PresentacionEstadoInvalidoException;
import com.akine.billing.domain.exception.PresentacionNotAccessibleException;
import com.akine.billing.domain.exception.PresentacionSaldoInsuficienteException;
import com.akine.billing.domain.port.FinanciadorPagoRepositoryPort;
import com.akine.billing.domain.port.ObligacionRepositoryPort;
import com.akine.billing.domain.port.PresentacionAjusteRepositoryPort;
import com.akine.billing.domain.port.PresentacionItemRepositoryPort;
import com.akine.billing.domain.port.PresentacionRepositoryPort;
import com.akine.billing.domain.port.TotalesPorFinanciador;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Lo que {@link LiquidacionService} rechaza antes de tocar la base, y los tramos de antiguedad. El camino
 * feliz y los CHECK del motor los prueba {@code LiquidacionIngresoIT} contra PostgreSQL.
 */
class LiquidacionServiceTest {

	private static final long ORG_ID = 10L;
	private static final long SEDE_ID = 20L;
	private static final long FINANCIADOR = 31L;

	private final PresentacionRepositoryPort presentaciones = mock(PresentacionRepositoryPort.class);
	private final PresentacionItemRepositoryPort items = mock(PresentacionItemRepositoryPort.class);
	private final PresentacionAjusteRepositoryPort ajustes = mock(PresentacionAjusteRepositoryPort.class);
	private final FinanciadorPagoRepositoryPort pagos = mock(FinanciadorPagoRepositoryPort.class);
	private final ObligacionRepositoryPort obligaciones = mock(ObligacionRepositoryPort.class);
	private final FinanciadorPagoService pagosDeFinanciador = mock(FinanciadorPagoService.class);
	private final PresentacionAcceso acceso = mock(PresentacionAcceso.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private final LiquidacionService service = new LiquidacionService(
			presentaciones, items, ajustes, pagos, obligaciones, pagosDeFinanciador, acceso, auditTrail);
	private final OperatingActor actor = new OperatingActor(40L, false, ORG_ID, SEDE_ID);

	@Test
	@DisplayName("el resumen junta liquidaciones y prestaciones sin presentar, y pone primero a las que deben")
	void resumen_de_financiadores() {
		given(presentaciones.sumarCuentasPorFinanciador(ORG_ID)).willReturn(List.of(
				new TotalesPorFinanciador(1L, new BigDecimal("100.00"), BigDecimal.ZERO.setScale(2),
						BigDecimal.ZERO.setScale(2), new BigDecimal("100.00"), BigDecimal.ZERO.setScale(2)),
				new TotalesPorFinanciador(2L, new BigDecimal("500.00"), new BigDecimal("20.00"),
						new BigDecimal("10.00"), new BigDecimal("300.00"), new BigDecimal("170.00"))));
		given(obligaciones.resumirSinPresentarPorFinanciador(ORG_ID)).willReturn(List.of(
				new Object[] {2L, new BigDecimal("40.00"), 3L},
				new Object[] {3L, new BigDecimal("60.00"), 1L}));
		given(acceso.nombreDe(ORG_ID, 1L)).willReturn("PAMI");
		given(acceso.nombreDe(ORG_ID, 2L)).willReturn("OSDE");
		given(acceso.nombreDe(ORG_ID, 3L)).willReturn("APROSS");

		List<LiquidacionService.ResumenDeFinanciador> resumen = service.resumenDeFinanciadores(actor, SEDE_ID);

		assertThat(resumen).extracting(LiquidacionService.ResumenDeFinanciador::financiadorNombre)
				.containsExactly("OSDE", "APROSS", "PAMI");
		assertThat(resumen.get(0).saldo()).isEqualByComparingTo("170.00");
		assertThat(resumen.get(0).prestacionesSinPresentar()).isEqualTo(3);
		// Sin liquidaciones: todo en cero, pero aparece por lo que falta presentar.
		assertThat(resumen.get(1).totalPresentado()).isEqualByComparingTo("0");
		assertThat(resumen.get(1).sinPresentar()).isEqualByComparingTo("60.00");
		assertThat(resumen.get(2).saldo()).isEqualByComparingTo("0");
	}

	@Test
	@DisplayName("un ingreso sin imputaciones, con importe invalido, repetido o que no suma no registra nada")
	void ingreso_mal_imputado() {
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR, ingreso("100.00")))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("a que liquidaciones");
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				new Ingreso(new BigDecimal("100.00"), MedioDePago.TRANSFERENCIA, LocalDate.now(), null, null, null)))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				ingreso("100.00", new Imputacion(1L, BigDecimal.ZERO))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("importe positivo");
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				ingreso("100.00", new Imputacion(1L, new BigDecimal("50.00")),
						new Imputacion(1L, new BigDecimal("50.00")))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("dos veces");
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				ingreso("100.00", new Imputacion(1L, new BigDecimal("90.00")))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no suma lo ingresado");
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				new Ingreso(null, MedioDePago.TRANSFERENCIA, LocalDate.now(), null, null,
						List.of(new Imputacion(1L, new BigDecimal("90.00"))))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sin importe");

		List<Imputacion> demasiadas = new ArrayList<>();
		for (long i = 1; i <= LiquidacionService.MAXIMO_DE_IMPUTACIONES + 1; i++) {
			demasiadas.add(new Imputacion(i, BigDecimal.ONE));
		}
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				new Ingreso(new BigDecimal("51.00"), MedioDePago.TRANSFERENCIA, LocalDate.now(), null, null,
						demasiadas)))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mas de");

		verifyNoInteractions(pagosDeFinanciador);
	}

	@Test
	@DisplayName("una liquidacion de otra obra social, o que no existe, para el ingreso es 404 y no se registra nada")
	void ingreso_a_liquidacion_ajena() {
		Presentacion deOtra = mock(Presentacion.class);
		given(deOtra.getFinanciadorId()).willReturn(99L);
		given(presentaciones.findByIdInScope(ORG_ID, SEDE_ID, 1L)).willReturn(Optional.of(deOtra));
		given(presentaciones.findByIdInScope(ORG_ID, SEDE_ID, 2L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				ingreso("100.00", new Imputacion(1L, new BigDecimal("100.00")))))
				.isInstanceOf(PresentacionNotAccessibleException.class);
		assertThatThrownBy(() -> service.ingresar(actor, SEDE_ID, FINANCIADOR,
				ingreso("100.00", new Imputacion(2L, new BigDecimal("100.00")))))
				.isInstanceOf(PresentacionNotAccessibleException.class);
		verifyNoInteractions(pagosDeFinanciador);
	}

	@Test
	@DisplayName("una retencion sobre una liquidacion que no esta presentada, o mayor que el saldo, no se guarda")
	void retencion_rechazada() {
		Presentacion cerrada = mock(Presentacion.class);
		given(cerrada.getEstado()).willReturn(EstadoPresentacion.CONCILIADA);
		given(presentaciones.findByIdInScope(ORG_ID, SEDE_ID, 88L)).willReturn(Optional.of(cerrada));
		given(presentaciones.registrarRetencion(anyLong(), anyLong(), any())).willReturn(0);

		assertThatThrownBy(() -> service.registrarAjuste(actor, SEDE_ID, 88L, PresentacionAjuste.Tipo.RETENCION,
				new BigDecimal("300.00"), "Ingresos brutos"))
				.isInstanceOf(PresentacionEstadoInvalidoException.class);

		Presentacion enCurso = mock(Presentacion.class);
		given(enCurso.getEstado()).willReturn(EstadoPresentacion.PRESENTADA);
		given(enCurso.getSaldo()).willReturn(new BigDecimal("100.00"));
		given(presentaciones.findByIdInScope(ORG_ID, SEDE_ID, 89L)).willReturn(Optional.of(enCurso));
		assertThatThrownBy(() -> service.registrarAjuste(actor, SEDE_ID, 89L, PresentacionAjuste.Tipo.DESCUENTO,
				new BigDecimal("300.00"), "Gastos"))
				.isInstanceOf(PresentacionSaldoInsuficienteException.class);

		// Tipo, importe o motivo invalidos se rechazan antes de mover el saldo.
		assertThatThrownBy(() -> service.registrarAjuste(actor, SEDE_ID, 89L, null, new BigDecimal("1.00"), "x"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.registrarAjuste(actor, SEDE_ID, 89L, PresentacionAjuste.Tipo.DESCUENTO,
				BigDecimal.ZERO, "x")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.registrarAjuste(actor, SEDE_ID, 89L, PresentacionAjuste.Tipo.DESCUENTO,
				new BigDecimal("1.00"), " ")).isInstanceOf(IllegalArgumentException.class);

		verify(ajustes, never()).guardar(any());
		verify(auditTrail, never()).record(any());
	}

	@Test
	@DisplayName("la baja de saldo exige la version leida y que la deuda no este viva en una liquidacion")
	void baja_rechazada() {
		given(obligaciones.findByIdInScope(ORG_ID, SEDE_ID, 1L)).willReturn(Optional.empty());
		assertThatThrownBy(() -> service.darDeBajaElSaldo(actor, SEDE_ID, 1L, "motivo", 0))
				.isInstanceOf(ObligacionNotAccessibleException.class);

		Obligacion deuda = mock(Obligacion.class);
		given(deuda.getVersion()).willReturn(5L);
		given(obligaciones.findByIdInScope(ORG_ID, SEDE_ID, 2L)).willReturn(Optional.of(deuda));
		assertThatThrownBy(() -> service.darDeBajaElSaldo(actor, SEDE_ID, 2L, "motivo", 4))
				.isInstanceOf(OptimisticLockingFailureException.class);

		PresentacionItem vivo = mock(PresentacionItem.class);
		given(vivo.getPresentacionId()).willReturn(88L);
		given(items.findVivoDeLaObligacion(ORG_ID, 2L)).willReturn(Optional.of(vivo));
		assertThatThrownBy(() -> service.darDeBajaElSaldo(actor, SEDE_ID, 2L, "motivo", 5))
				.isInstanceOf(ObligacionYaPresentadaException.class);

		verify(obligaciones, never()).save(any());
		verify(auditTrail, never()).record(any());
	}

	@Test
	@DisplayName("los tramos son siempre cuatro y cada liquidacion cae en el suyo por sus dias")
	void tramos_de_antiguedad() {
		List<TramoDeAntiguedad> tramos = LiquidacionService.tramos(List.of(
				conSaldo(1L, "100.00", 0), conSaldo(2L, "200.00", 30), conSaldo(3L, "400.00", 31),
				conSaldo(4L, "800.00", 90), conSaldo(5L, "1600.00", 91)));

		assertThat(tramos).extracting(TramoDeAntiguedad::tramo)
				.containsExactly("HASTA_30", "DE_31_A_60", "DE_61_A_90", "MAS_DE_90");
		assertThat(tramos.get(0).saldo()).isEqualByComparingTo("300.00");
		assertThat(tramos.get(0).liquidaciones()).isEqualTo(2);
		assertThat(tramos.get(1).saldo()).isEqualByComparingTo("400.00");
		assertThat(tramos.get(2).saldo()).isEqualByComparingTo("800.00");
		assertThat(tramos.get(3).saldo()).isEqualByComparingTo("1600.00");
		assertThat(LiquidacionService.tramos(List.of())).allSatisfy(
				tramo -> assertThat(tramo.liquidaciones()).isZero());
	}

	private static Ingreso ingreso(String importe, Imputacion... imputaciones) {
		return new Ingreso(new BigDecimal(importe), MedioDePago.TRANSFERENCIA, LocalDate.now(), "TRF-1", null,
				List.of(imputaciones));
	}

	private static LiquidacionConSaldo conSaldo(long id, String saldo, int dias) {
		return new LiquidacionConSaldo(id, SEDE_ID, (int) id, LocalDate.now(), LocalDate.now(), "PRESENTADA",
				new BigDecimal(saldo), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal(saldo),
				Instant.now(), dias);
	}
}
