package com.akine.contracting.spi;

import com.akine.contracting.spi.CoberturaResuelta.Origen;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los datos de prueba y los doce casos resueltos del requerimiento (secciones 5 y 10): tienen que
 * dar exactamente esos resultados.
 */
@DisplayName("Resolucion de la cobertura por reglas")
class ResolutorDeCoberturaTest {

	private static final LocalDate DESDE = LocalDate.of(2026, 1, 1);
	private static final LocalDate HOY = LocalDate.of(2026, 11, 30);

	private static final long KINESIOLOGIA = 1;
	private static final long ACTIVIDADES = 2;

	// Practicas y su arancel.
	private static final long SESION = 1;
	private static final long RPG = 2;
	private static final long HIDROKINESIA = 3;
	private static final long EVALUACION = 4;
	private static final long PILATES = 5;

	private static final long CENTRO = 1;
	private static final long NORTE = 2;
	private static final long CERRO = 3;

	// Planes.
	private static final long OSDE_210 = 210;
	private static final long OSDE_310 = 310;
	private static final long OSDE_410 = 410;
	private static final long APROSS_GENERAL = 500;
	private static final long SMG20 = 620;
	private static final long SMG30 = 630;

	private static final List<ReglaDeCobertura> OSDE = List.of(
			regla(1, null, null, null, TipoDeCobertura.PORCENTAJE, "80"),
			regla(2, OSDE_210, HIDROKINESIA, null, TipoDeCobertura.MONTO, "15000"),
			regla(3, null, null, NORTE, TipoDeCobertura.NO_CUBRE, null));
	private static final List<ReglaDeCobertura> APROSS = List.of(
			regla(4, null, null, null, TipoDeCobertura.TOTAL, null));
	private static final List<ReglaDeCobertura> SWISS = List.of(
			regla(5, null, null, null, TipoDeCobertura.MONTO, "12000"),
			regla(6, SMG30, RPG, null, TipoDeCobertura.TOTAL, null),
			regla(7, null, EVALUACION, null, TipoDeCobertura.MONTO, "20000"));

	@ParameterizedTest(name = "caso {0}: {1} plan {2}, practica {3}, sede {4} -> paga {7}, coseguro {8}")
	@CsvSource({
			"1,  OSDE,   310, 1, 1, 20000, 1, 16000, 4000",
			"2,  OSDE,   210, 3, 1, 30000, 2, 15000, 15000",
			"3,  OSDE,   210, 1, 1, 20000, 1, 16000, 4000",
			"4,  OSDE,   410, 2, 2, 25000, 3, 0,     25000",
			"5,  OSDE,   210, 3, 2, 30000, 3, 0,     30000",
			"6,  APROSS, 500, 4, 3, 18000, 4, 18000, 0",
			"7,  APROSS, 500, 5, 1, 12000, 0, 0,     12000",
			"8,  SWISS,  630, 2, 1, 25000, 6, 25000, 0",
			"9,  SWISS,  620, 2, 1, 25000, 5, 12000, 13000",
			"10, SWISS,  620, 1, 3, 20000, 5, 12000, 8000",
			"11, SWISS,  620, 4, 1, 18000, 7, 18000, 0"})
	void casos_del_requerimiento(
			int caso, String financiador, long plan, long practica, long sede, String arancel,
			long reglaQueGana, String paga, String coseguro) {

		CoberturaResuelta resultado = ResolutorDeCobertura.resolver(
				reglasDe(financiador), plan, servicioDe(practica), practica, sede, HOY,
				new BigDecimal(arancel));

		assertThat(resultado.arancel()).isEqualByComparingTo(arancel);
		assertThat(resultado.pagaFinanciador()).isEqualByComparingTo(paga);
		assertThat(resultado.coseguro()).isEqualByComparingTo(coseguro);
		if (reglaQueGana == 0) {
			assertThat(resultado.regla()).isNull();
			assertThat(resultado.origen()).isEqualTo(Origen.SIN_REGLA);
		}
		else {
			assertThat(resultado.regla().id()).isEqualTo(reglaQueGana);
		}
	}

	@Test
	@DisplayName("caso 12: sin obra social paga todo el paciente")
	void particular() {
		CoberturaResuelta resultado = ResolutorDeCobertura.particular(new BigDecimal("25000"));

		assertThat(resultado.origen()).isEqualTo(Origen.PARTICULAR);
		assertThat(resultado.pagaFinanciador()).isEqualByComparingTo("0");
		assertThat(resultado.coseguro()).isEqualByComparingTo("25000");
	}

	@Test
	@DisplayName("la exclusion gana aunque otra regla sea mas especifica, y se informa como exclusion")
	void la_exclusion_gana() {
		CoberturaResuelta resultado = ResolutorDeCobertura.resolver(
				OSDE, OSDE_210, KINESIOLOGIA, HIDROKINESIA, NORTE, HOY, new BigDecimal("30000"));

		assertThat(resultado.origen()).isEqualTo(Origen.EXCLUSION);
		assertThat(resultado.conCobertura()).isFalse();
	}

	@Test
	@DisplayName("el origen distingue la regla general de la excepcion")
	void origen() {
		assertThat(ResolutorDeCobertura.resolver(
				OSDE, OSDE_310, KINESIOLOGIA, SESION, CENTRO, HOY, new BigDecimal("20000")).origen())
				.isEqualTo(Origen.REGLA_GENERAL);
		assertThat(ResolutorDeCobertura.resolver(
				OSDE, OSDE_210, KINESIOLOGIA, HIDROKINESIA, CENTRO, HOY, new BigDecimal("30000")).origen())
				.isEqualTo(Origen.EXCEPCION);
	}

	@Test
	@DisplayName("criterio 1: al subir el arancel el porcentaje se ajusta y el monto fijo no")
	void cambio_de_arancel() {
		BigDecimal nuevo = new BigDecimal("22000");

		CoberturaResuelta porcentaje = ResolutorDeCobertura.resolver(
				OSDE, OSDE_310, KINESIOLOGIA, SESION, CENTRO, HOY, nuevo);
		CoberturaResuelta monto = ResolutorDeCobertura.resolver(
				SWISS, SMG20, KINESIOLOGIA, SESION, CERRO, HOY, nuevo);

		assertThat(porcentaje.pagaFinanciador()).isEqualByComparingTo("17600");
		assertThat(porcentaje.coseguro()).isEqualByComparingTo("4400");
		assertThat(monto.pagaFinanciador()).isEqualByComparingTo("12000");
		assertThat(monto.coseguro()).isEqualByComparingTo("10000");
	}

	@Test
	@DisplayName("criterio 9: un monto fijo de 15.000 sobre 30.000 se muestra como 50 %")
	void porcentaje_de_un_monto_fijo() {
		CoberturaResuelta resultado = ResolutorDeCobertura.resolver(
				OSDE, OSDE_210, KINESIOLOGIA, HIDROKINESIA, CENTRO, HOY, new BigDecimal("30000"));

		assertThat(resultado.porcentajeFinanciador()).isEqualByComparingTo("50");
	}

	@Test
	@DisplayName("criterio 7 y seccion 6: una regla vencida o que no empezo no participa")
	void vigencias() {
		List<ReglaDeCobertura> reglas = List.of(
				new ReglaDeCobertura(1, null, KINESIOLOGIA, null, null, TipoDeCobertura.PORCENTAJE,
						new BigDecimal("80"), DESDE, LocalDate.of(2026, 12, 31)),
				new ReglaDeCobertura(2, null, KINESIOLOGIA, null, null, TipoDeCobertura.PORCENTAJE,
						new BigDecimal("85"), LocalDate.of(2027, 1, 1), null));
		BigDecimal arancel = new BigDecimal("20000");

		assertThat(ResolutorDeCobertura.resolver(reglas, OSDE_310, KINESIOLOGIA, SESION, CENTRO,
				LocalDate.of(2026, 12, 15), arancel).coseguro()).isEqualByComparingTo("4000");
		assertThat(ResolutorDeCobertura.resolver(reglas, OSDE_310, KINESIOLOGIA, SESION, CENTRO,
				LocalDate.of(2027, 1, 10), arancel).coseguro()).isEqualByComparingTo("3000");
		assertThat(ResolutorDeCobertura.resolver(reglas, OSDE_310, KINESIOLOGIA, SESION, CENTRO,
				LocalDate.of(2025, 12, 31), arancel).origen()).isEqualTo(Origen.SIN_REGLA);
	}

	@Test
	@DisplayName("el porcentaje redondea half-up a dos decimales y el coseguro absorbe el resto")
	void redondeo() {
		List<ReglaDeCobertura> tercio = List.of(new ReglaDeCobertura(1, null, KINESIOLOGIA, null, null,
				TipoDeCobertura.PORCENTAJE, new BigDecimal("33.33"), DESDE, null));

		CoberturaResuelta resultado = ResolutorDeCobertura.resolver(
				tercio, OSDE_310, KINESIOLOGIA, SESION, CENTRO, HOY, new BigDecimal("100.05"));

		// 100,05 x 33,33 % = 33,346665
		assertThat(resultado.pagaFinanciador()).isEqualTo(new BigDecimal("33.35"));
		assertThat(resultado.coseguro()).isEqualTo(new BigDecimal("66.70"));
	}

	@Test
	@DisplayName("el monto que supera el arancel se avisa; con arancel cero el porcentaje es cero")
	void bordes() {
		assertThat(ResolutorDeCobertura.superaElArancel(
				TipoDeCobertura.MONTO, new BigDecimal("20000"), new BigDecimal("18000"))).isTrue();
		assertThat(ResolutorDeCobertura.superaElArancel(
				TipoDeCobertura.PORCENTAJE, new BigDecimal("100"), new BigDecimal("18000"))).isFalse();

		CoberturaResuelta sinCargo = ResolutorDeCobertura.resolver(
				APROSS, APROSS_GENERAL, KINESIOLOGIA, SESION, CENTRO, HOY, BigDecimal.ZERO);
		assertThat(sinCargo.porcentajeFinanciador()).isEqualByComparingTo("0");
		assertThat(sinCargo.coseguro()).isEqualByComparingTo("0");
	}

	@Test
	@DisplayName("el puntaje es plan 8 + practica 4 + sede 2 + servicio 1")
	void puntaje() {
		assertThat(sinServicio(1, null, null, TipoDeCobertura.TOTAL, null).puntaje()).isZero();
		assertThat(regla(1, null, null, null, TipoDeCobertura.TOTAL, null).puntaje()).isEqualTo(1);
		assertThat(regla(1, null, null, NORTE, TipoDeCobertura.TOTAL, null).puntaje()).isEqualTo(3);
		assertThat(regla(1, null, RPG, null, TipoDeCobertura.TOTAL, null).puntaje()).isEqualTo(5);
		assertThat(regla(1, OSDE_210, null, null, TipoDeCobertura.TOTAL, null).puntaje()).isEqualTo(9);
		assertThat(regla(1, OSDE_210, RPG, NORTE, TipoDeCobertura.TOTAL, null).puntaje()).isEqualTo(15);
	}

	@Test
	@DisplayName("una regla sin servicio vale para cualquier practica, aunque su arancel no tenga servicio")
	void regla_sin_servicio() {
		List<ReglaDeCobertura> reglas = List.of(sinServicio(8, null, null, TipoDeCobertura.PORCENTAJE, "50"));

		CoberturaResuelta pilates = ResolutorDeCobertura.resolver(
				reglas, APROSS_GENERAL, ACTIVIDADES, PILATES, CENTRO, HOY, new BigDecimal("12000"));
		CoberturaResuelta nueva = ResolutorDeCobertura.resolver(
				reglas, APROSS_GENERAL, null, SESION, CENTRO, HOY, new BigDecimal("20000"));

		assertThat(pilates.pagaFinanciador()).isEqualByComparingTo("6000");
		assertThat(nueva.pagaFinanciador()).isEqualByComparingTo("10000");
	}

	@Test
	@DisplayName("una regla anterior con servicio solo vale para su servicio y le gana a la general sin servicio")
	void regla_con_servicio_anterior_a_v72() {
		List<ReglaDeCobertura> reglas = List.of(
				sinServicio(8, null, null, TipoDeCobertura.PORCENTAJE, "50"),
				regla(9, null, null, null, TipoDeCobertura.PORCENTAJE, "80"));

		CoberturaResuelta kinesiologia = ResolutorDeCobertura.resolver(
				reglas, APROSS_GENERAL, KINESIOLOGIA, SESION, CENTRO, HOY, new BigDecimal("20000"));
		CoberturaResuelta sinServicio = ResolutorDeCobertura.resolver(
				reglas, APROSS_GENERAL, null, HIDROKINESIA, CENTRO, HOY, new BigDecimal("20000"));

		assertThat(kinesiologia.regla().id()).isEqualTo(9);
		assertThat(sinServicio.regla().id()).isEqualTo(8);
	}

	private static List<ReglaDeCobertura> reglasDe(String financiador) {
		return switch (financiador) {
			case "OSDE" -> OSDE;
			case "APROSS" -> APROSS;
			default -> SWISS;
		};
	}

	private static long servicioDe(long practica) {
		return practica == PILATES ? ACTIVIDADES : KINESIOLOGIA;
	}

	private static ReglaDeCobertura sinServicio(
			long id, Long plan, Long practica, TipoDeCobertura tipo, String valor) {
		return new ReglaDeCobertura(id, plan, null, practica, null, tipo,
				valor == null ? null : new BigDecimal(valor), DESDE, null);
	}

	private static ReglaDeCobertura regla(
			long id, Long plan, Long practica, Long sede, TipoDeCobertura tipo, String valor) {
		return new ReglaDeCobertura(id, plan, KINESIOLOGIA, practica, sede, tipo,
				valor == null ? null : new BigDecimal(valor), DESDE, null);
	}
}
