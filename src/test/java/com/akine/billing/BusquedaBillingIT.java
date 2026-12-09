package com.akine.billing;

import com.akine.TestcontainersConfiguration;
import com.akine.billing.application.CajaService;
import com.akine.billing.application.EgresoCommand;
import com.akine.billing.application.EgresoService;
import com.akine.billing.application.EgresoView;
import com.akine.billing.application.PagoEgresoService;
import com.akine.billing.application.PresentacionService;
import com.akine.billing.application.PresentacionView;
import com.akine.billing.domain.CategoriaEgreso;
import com.akine.billing.domain.TipoBeneficiario;
import com.akine.person.support.CoberturaFixtures;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La busqueda {@code q} de egresos y presentaciones contra PostgreSQL real: lo que se agrego es
 * la busqueda por estado y categoria "en espanol" (egresos) y por estado, financiador y numero de
 * lote o factura (presentaciones). Cada test crea su propio tenant.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class BusquedaBillingIT {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private CajaService cajaService;
	@Autowired private EgresoService egresoService;
	@Autowired private PagoEgresoService pagoService;
	@Autowired private PresentacionService presentacionService;

	private EgresoItFixture egresos;
	private PresentacionItFixture presentaciones;

	@BeforeEach
	void preparar() {
		egresos = new EgresoItFixture(jdbc, cajaService, egresoService, pagoService);
		presentaciones = new PresentacionItFixture(jdbc, presentacionService);
	}

	// ---------------------------------------------------------------- egresos

	private EgresoView egreso(EgresoItFixture.Tenant t, CategoriaEgreso categoria, String concepto) {
		String numero = "0001-" + UUID.randomUUID().toString().substring(0, 8);
		return egresoService.registrar(t.actor(), t.consultorioId(), new EgresoCommand(
				categoria, TipoBeneficiario.EXTERNO, null, "Proveedor Zeta", "20-" + numero.substring(5) + "-1",
				null, null, concepto, new BigDecimal("1000.00"), EgresoItFixture.MONEDA,
				"FACTURA_C", numero, LocalDate.now(), null));
	}

	private List<Long> egresosPorTexto(EgresoItFixture.Tenant t, String q) {
		return egresoService.buscar(t.actor(), t.consultorioId(), null, null, null, null, null, q, 50, 0)
				.stream().map(EgresoView::id).toList();
	}

	@Test
	@DisplayName("egresos: q encuentra por el estado en espanol, con otras mayusculas, y no trae los de otro estado")
	void egresos_por_estado() {
		var t = egresos.crearTenant();
		long borrador = egreso(t, CategoriaEgreso.OTRO, "Cosa uno").id();
		long confirmado = egresoService.confirmar(t.actor(), t.consultorioId(),
				egreso(t, CategoriaEgreso.OTRO, "Cosa dos").id()).id();

		assertThat(egresosPorTexto(t, "BORRADOR")).containsExactly(borrador);
		assertThat(egresosPorTexto(t, "a PAGAR")).containsExactly(confirmado);
		assertThat(egresosPorTexto(t, "Confirmado, a pagar")).containsExactly(confirmado);
		assertThat(egresosPorTexto(t, "anulado")).isEmpty();
	}

	@Test
	@DisplayName("egresos: q encuentra por la categoria en espanol, con tildes y mayusculas distintas")
	void egresos_por_categoria() {
		var t = egresos.crearTenant();
		long insumos = egreso(t, CategoriaEgreso.INSUMOS, "Cosa uno").id();
		long servicios = egreso(t, CategoriaEgreso.SERVICIOS, "Cosa dos").id();
		long honorarios = egreso(t, CategoriaEgreso.HONORARIOS_PROFESIONALES, "Cosa tres").id();

		assertThat(egresosPorTexto(t, "ÍNSUMOS")).containsExactly(insumos);
		assertThat(egresosPorTexto(t, "LUZ, AGUA")).containsExactly(servicios);
		assertThat(egresosPorTexto(t, "honorários PROFESIONALES")).containsExactly(honorarios);
		assertThat(egresosPorTexto(t, "sueldos")).isEmpty();
	}

	@Test
	@DisplayName("egresos: sin texto (null o en blanco) devuelve todos, y un texto que solo pega en el concepto sigue funcionando")
	void egresos_sin_texto_y_por_concepto() {
		var t = egresos.crearTenant();
		long a = egreso(t, CategoriaEgreso.OTRO, "Reparación del ascensor").id();
		long b = egreso(t, CategoriaEgreso.OTRO, "Papelería").id();

		assertThat(egresosPorTexto(t, null)).containsExactlyInAnyOrder(a, b);
		assertThat(egresosPorTexto(t, "   ")).containsExactlyInAnyOrder(a, b);
		assertThat(egresosPorTexto(t, "ASCENSOR")).containsExactly(a);
		assertThat(egresosPorTexto(t, "reparacion")).containsExactly(a);
		assertThat(egresosPorTexto(t, "inexistente")).isEmpty();
	}

	// ---------------------------------------------------------- presentaciones

	private List<Long> lotesPorTexto(PresentacionItFixture.Tenant t, String q) {
		return presentacionService.buscar(t.actor(), t.consultorioId(), null, null, null, null, q, 50, 0)
				.stream().map(PresentacionView::id).toList();
	}

	/** Un financiador nuevo del tenant, con nombre dado y un plan (el nombre se busca por plan). */
	private long financiadorConPlan(PresentacionItFixture.Tenant t, String nombre) {
		var datos = new CoberturaFixtures(jdbc);
		long f = datos.financiador(t.organizationId());
		jdbc.update("UPDATE financiador SET nombre = ? WHERE id = ?", nombre, f);
		datos.plan(t.organizationId(), f);
		return f;
	}

	@Test
	@DisplayName("presentaciones: q encuentra por el nombre del financiador (cast a bigint[]) y no trae el de otro")
	void presentaciones_por_financiador() {
		var t = presentaciones.crearTenant();
		long fNandu = financiadorConPlan(t, "Ñandú Salud");
		long fOtro = financiadorConPlan(t, "Boreal Seguros");
		long delNandu = presentaciones.borrador(t, fNandu).id();
		long delOtro = presentaciones.borrador(t, fOtro).id();

		assertThat(lotesPorTexto(t, "NANDU")).containsExactly(delNandu);
		assertThat(lotesPorTexto(t, "boreal")).containsExactly(delOtro);
		assertThat(lotesPorTexto(t, "zzz")).isEmpty();
	}

	@Test
	@DisplayName("presentaciones: q encuentra por estado en espanol, por numero de lote y por numero de factura")
	void presentaciones_por_estado_lote_y_factura() {
		var t = presentaciones.crearTenant();
		long borrador = presentaciones.borrador(t, financiadorConPlan(t, "Austral Salud")).id();
		PresentacionView presentada = presentaciones.loteConfirmado(t, "5000.00");
		presentacionService.registrarFactura(t.actor(), t.consultorioId(), presentada.id(),
				new com.akine.billing.application.PresentacionCommands.Factura("FÁC-Ñ-0042", LocalDate.now()));

		assertThat(lotesPorTexto(t, "BORRADOR")).containsExactly(borrador);
		assertThat(lotesPorTexto(t, "presentada")).contains(presentada.id()).doesNotContain(borrador);
		assertThat(lotesPorTexto(t, String.valueOf(presentada.numero()))).contains(presentada.id())
				.doesNotContain(borrador);
		assertThat(lotesPorTexto(t, "fac-ñ-0042")).containsExactly(presentada.id());
		assertThat(lotesPorTexto(t, "FAC-N-0042")).containsExactly(presentada.id());
		assertThat(lotesPorTexto(t, "anulada")).isEmpty();
		assertThat(lotesPorTexto(t, "99999")).isEmpty();
	}

	@Test
	@DisplayName("presentaciones: sin texto devuelve todo y con texto sin financiadores coincidentes no falla")
	void presentaciones_sin_texto() {
		var t = presentaciones.crearTenant();
		long a = presentaciones.borrador(t, financiadorConPlan(t, "Austral Salud")).id();

		assertThat(lotesPorTexto(t, null)).containsExactly(a);
		assertThat(lotesPorTexto(t, "qqqq")).isEmpty();
	}
}
