package com.akine.contracting;

import com.akine.TestcontainersConfiguration;
import com.akine.contracting.ConvenioFixtures.Desenlace;
import com.akine.contracting.ConvenioFixtures.Escenario;
import com.akine.contracting.application.CoberturaViews.FinanciadorView;
import com.akine.contracting.application.CoberturaViews.PracticaView;
import com.akine.contracting.application.CoberturaViews.ReglaCommand;
import com.akine.contracting.application.CoberturaViews.ReglaView;
import com.akine.contracting.application.CoberturaViews.SimulacionView;
import com.akine.contracting.application.CoberturasService;
import com.akine.contracting.application.OperatingActor;
import com.akine.contracting.domain.exception.FinanciadorNotAccessibleException;
import com.akine.contracting.domain.exception.ReglaCoberturaSolapadaException;
import com.akine.contracting.spi.CoberturaDePractica;
import com.akine.contracting.spi.CoberturaPorReglasDirectory;
import com.akine.contracting.spi.TipoDeCobertura;
import com.akine.testsupport.InsertarConId;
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
import java.util.concurrent.Callable;

import static com.akine.contracting.ConvenioFixtures.causaEs;
import static com.akine.contracting.ConvenioFixtures.enParalelo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Aranceles por practica y reglas de cobertura contra PostgreSQL (V65): lo que la base y el lock
 * tienen que garantizar, y los criterios de aceptacion 1, 3, 4, 5 y 6 del requerimiento.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class CoberturasIT {

	private static final LocalDate ENERO = LocalDate.of(2026, 1, 1);
	private static final LocalDate HOY = LocalDate.of(2026, 11, 30);

	@Autowired private CoberturasService coberturas;
	@Autowired private CoberturaPorReglasDirectory directorio;
	@Autowired private JdbcTemplate jdbc;

	private ConvenioFixtures fixtures;
	private Escenario centro;
	private OperatingActor actor;
	private long kinesiologia;
	private long sesion;
	private long hidrokinesia;
	private long sedeNorte;

	@BeforeEach
	void setUp() {
		fixtures = new ConvenioFixtures(jdbc);
		centro = fixtures.crear();
		actor = actorDe(centro);
		kinesiologia = insertarServicio(centro.organizationId());
		sesion = centro.practicaId();
		hidrokinesia = fixtures.otraPractica(centro);
		sedeNorte = fixtures.otraSede(centro);

		coberturas.definirArancel(actor, sesion, kinesiologia, new BigDecimal("20000"), null);
		coberturas.definirArancel(actor, hidrokinesia, kinesiologia, new BigDecimal("30000"), null);
	}

	@Test
	@DisplayName("general, excepcion de plan y exclusion por sede: la pantalla y el spi dan lo mismo")
	void resolucion_de_punta_a_punta() {
		crear(general(TipoDeCobertura.PORCENTAJE, "80"));
		crear(new ReglaCommand(centro.planId(), kinesiologia, hidrokinesia, null,
				TipoDeCobertura.MONTO, new BigDecimal("15000"), ENERO, null));
		crear(new ReglaCommand(null, kinesiologia, null, sedeNorte,
				TipoDeCobertura.NO_CUBRE, null, ENERO, null));

		List<PracticaView> enLaSede = coberturas.practicas(
				actor, centro.financiadorId(), centro.planId(), centro.consultorioId(), HOY);
		assertThat(fila(enLaSede, sesion).coseguro()).isEqualByComparingTo("4000");
		assertThat(fila(enLaSede, sesion).reglaAplicada()).isEqualTo("Regla general");
		assertThat(fila(enLaSede, hidrokinesia).pagaFinanciador()).isEqualByComparingTo("15000");
		assertThat(fila(enLaSede, hidrokinesia).porcentajeFinanciador()).isEqualByComparingTo("50");
		assertThat(fila(enLaSede, hidrokinesia).reglaAplicada()).startsWith("Excepción plan ");

		List<PracticaView> enNorte = coberturas.practicas(
				actor, centro.financiadorId(), centro.planId(), sedeNorte, HOY);
		assertThat(fila(enNorte, hidrokinesia).coseguro()).isEqualByComparingTo("30000");
		assertThat(fila(enNorte, hidrokinesia).origen()).isEqualTo("EXCLUSION");
		assertThat(fila(enNorte, hidrokinesia).reglaAplicada()).startsWith("No se atiende en ");

		List<PracticaView> particular = coberturas.practicas(actor, null, null, null, HOY);
		assertThat(fila(particular, sesion).coseguro()).isEqualByComparingTo("20000");
		assertThat(fila(particular, sesion).reglaAplicada()).isEqualTo("Particular");

		// Criterio 6: el spi que va a usar el registro de la prestacion da el mismo resultado.
		CoberturaDePractica porElSpi = directorio.resolver(centro.organizationId(),
				centro.financiadorId(), centro.planId(), hidrokinesia, centro.consultorioId(), HOY)
				.orElseThrow();
		assertThat(porElSpi.cobertura().pagaFinanciador())
				.isEqualByComparingTo(fila(enLaSede, hidrokinesia).pagaFinanciador());
		assertThat(porElSpi.cobertura().coseguro())
				.isEqualByComparingTo(fila(enLaSede, hidrokinesia).coseguro());
	}

	@Test
	@DisplayName("V72: arancel y regla sin servicio; la regla anterior con servicio le gana en su servicio")
	void sin_servicio() {
		long rpg = fixtures.otraPractica(centro);
		coberturas.definirArancel(actor, rpg, null, new BigDecimal("10000"), null);
		crear(new ReglaCommand(null, null, null, null,
				TipoDeCobertura.PORCENTAJE, new BigDecimal("50"), ENERO, null));
		crear(general(TipoDeCobertura.PORCENTAJE, "80"));

		List<PracticaView> filas = coberturas.practicas(
				actor, centro.financiadorId(), centro.planId(), centro.consultorioId(), HOY);
		assertThat(fila(filas, rpg).servicioId()).isNull();
		assertThat(fila(filas, rpg).pagaFinanciador()).isEqualByComparingTo("5000");
		assertThat(fila(filas, rpg).reglaAplicada()).isEqualTo("Regla general");
		assertThat(fila(filas, sesion).pagaFinanciador()).isEqualByComparingTo("16000");

		CoberturaDePractica porElSpi = directorio.resolver(centro.organizationId(),
				centro.financiadorId(), centro.planId(), rpg, centro.consultorioId(), HOY)
				.orElseThrow();
		assertThat(porElSpi.cobertura().coseguro()).isEqualByComparingTo("5000");
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM regla_cobertura WHERE financiador_id = ? AND servicio_id IS NULL",
				Long.class, centro.financiadorId())).isEqualTo(1);
	}

	@Test
	@DisplayName("criterio 1: cambiar el arancel recalcula el coseguro")
	void cambiar_el_arancel() {
		crear(general(TipoDeCobertura.PORCENTAJE, "80"));
		long version = fila(coberturas.practicas(actor, null, null, null, HOY), sesion).arancelVersion();

		coberturas.definirArancel(actor, sesion, null, new BigDecimal("22000"), version);

		PracticaView despues = fila(coberturas.practicas(
				actor, centro.financiadorId(), centro.planId(), centro.consultorioId(), HOY), sesion);
		assertThat(despues.pagaFinanciador()).isEqualByComparingTo("17600");
		assertThat(despues.coseguro()).isEqualByComparingTo("4400");
	}

	@Test
	@DisplayName("criterio 3: una regla igual con vigencia superpuesta se rechaza; cerrada la vieja, entra")
	void solapamiento() {
		ReglaView vieja = crear(general(TipoDeCobertura.PORCENTAJE, "80"));

		assertThatThrownBy(() -> crear(new ReglaCommand(null, kinesiologia, null, null,
				TipoDeCobertura.PORCENTAJE, new BigDecimal("85"), LocalDate.of(2027, 1, 1), null)))
				.isInstanceOf(ReglaCoberturaSolapadaException.class);

		coberturas.editarRegla(actor, centro.financiadorId(), vieja.id(),
				new ReglaCommand(null, kinesiologia, null, null, TipoDeCobertura.PORCENTAJE,
						new BigDecimal("80"), ENERO, LocalDate.of(2026, 12, 31)),
				vieja.version());
		crear(new ReglaCommand(null, kinesiologia, null, null,
				TipoDeCobertura.PORCENTAJE, new BigDecimal("85"), LocalDate.of(2027, 1, 1), null));

		assertThat(coberturas.reglas(actor, centro.financiadorId())).hasSize(2);
		// Otra combinacion (una sede puntual) convive en el mismo periodo.
		crear(new ReglaCommand(null, kinesiologia, null, sedeNorte,
				TipoDeCobertura.TOTAL, null, ENERO, null));
	}

	@Test
	@DisplayName("dos altas simultaneas de la misma regla: entra una sola")
	void carrera() {
		Callable<ReglaView> alta = () -> crear(general(TipoDeCobertura.PORCENTAJE, "80"));

		List<Desenlace<ReglaView>> desenlaces = enParalelo(List.of(alta, alta, alta, alta));

		assertThat(desenlaces.stream().filter(d -> !d.fallo())).hasSize(1);
		assertThat(desenlaces.stream().filter(Desenlace::fallo))
				.allMatch(d -> causaEs(d.error(), ReglaCoberturaSolapadaException.class));
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM regla_cobertura WHERE financiador_id = ?", Long.class,
				centro.financiadorId())).isEqualTo(1);
	}

	@Test
	@DisplayName("criterio 4 y validaciones: plan de otra obra social, practica de otro servicio, valores")
	void validaciones() {
		Escenario otro = fixtures.crear();
		long otroServicio = insertarServicio(centro.organizationId());

		assertThatThrownBy(() -> crear(new ReglaCommand(otro.planId(), kinesiologia, null, null,
				TipoDeCobertura.TOTAL, null, ENERO, null)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("plan");
		assertThatThrownBy(() -> crear(new ReglaCommand(null, otroServicio, hidrokinesia, null,
				TipoDeCobertura.TOTAL, null, ENERO, null)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("servicio");
		assertThatThrownBy(() -> crear(general(TipoDeCobertura.PORCENTAJE, "101")))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> crear(general(TipoDeCobertura.TOTAL, "10")))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> crear(new ReglaCommand(null, kinesiologia, null, null,
				TipoDeCobertura.TOTAL, null, ENERO, LocalDate.of(2025, 12, 31))))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(coberturas.reglas(actor, centro.financiadorId())).isEmpty();
	}

	@Test
	@DisplayName("criterio 5: otro centro no ve ni usa las reglas, las practicas ni los aranceles")
	void aislamiento() {
		crear(general(TipoDeCobertura.TOTAL, null));
		Escenario otro = fixtures.crear();
		OperatingActor ajeno = actorDe(otro);

		assertThatThrownBy(() -> coberturas.reglas(ajeno, centro.financiadorId()))
				.isInstanceOf(FinanciadorNotAccessibleException.class);
		assertThatThrownBy(() -> coberturas.crearRegla(ajeno, centro.financiadorId(),
				general(TipoDeCobertura.TOTAL, null)))
				.isInstanceOf(FinanciadorNotAccessibleException.class);
		assertThat(coberturas.practicas(ajeno, null, null, null, HOY)).isEmpty();
		assertThat(coberturas.financiadores(ajeno))
				.extracting(FinanciadorView::id).containsExactly(otro.financiadorId());
		assertThat(directorio.resolver(otro.organizationId(), null, null, sesion, null, HOY)).isEmpty();
	}

	@Test
	@DisplayName("el listado de obras sociales cuenta las reglas y marca el plan con excepcion vigente")
	void listado_de_financiadores() {
		crear(general(TipoDeCobertura.PORCENTAJE, "80"));
		crear(new ReglaCommand(centro.planId(), kinesiologia, null, null,
				TipoDeCobertura.TOTAL, null, ENERO, null));

		FinanciadorView financiador = coberturas.financiadores(actor).getFirst();

		assertThat(financiador.reglas()).isEqualTo(2);
		assertThat(financiador.planes()).singleElement()
				.satisfies(plan -> assertThat(plan.conExcepcion()).isTrue());
	}

	@Test
	@DisplayName("la vista previa avisa cuando el monto supera el arancel y no guarda nada")
	void simulacion() {
		SimulacionView vista = coberturas.simular(actor, centro.financiadorId(),
				new ReglaCommand(null, kinesiologia, sesion, null, TipoDeCobertura.MONTO,
						new BigDecimal("25000"), ENERO, null));

		assertThat(vista.frase()).contains("(todos los planes)").contains("paga $ 25.000 fijos");
		assertThat(vista.pagaFinanciador()).isEqualByComparingTo("20000");
		assertThat(vista.coseguro()).isEqualByComparingTo("0");
		assertThat(vista.superaElArancel()).isTrue();
		assertThat(coberturas.reglas(actor, centro.financiadorId())).isEmpty();
	}

	private ReglaView crear(ReglaCommand command) {
		return coberturas.crearRegla(actor, centro.financiadorId(), command);
	}

	private ReglaCommand general(TipoDeCobertura tipo, String valor) {
		return new ReglaCommand(null, kinesiologia, null, null, tipo,
				valor == null ? null : new BigDecimal(valor), ENERO, null);
	}

	private static PracticaView fila(List<PracticaView> filas, long practicaId) {
		return filas.stream().filter(f -> f.practicaId() == practicaId).findFirst().orElseThrow();
	}

	private static OperatingActor actorDe(Escenario escenario) {
		return new OperatingActor(
				escenario.accountId(), false, escenario.organizationId(), escenario.consultorioId());
	}

	private long insertarServicio(long organizationId) {
		String sufijo = UUID.randomUUID().toString().substring(0, 12);
		return InsertarConId.insertar(jdbc, """
				INSERT INTO servicio (organization_id, codigo, nombre, naturaleza, modalidad_default,
				                      active, version, created_at, updated_at)
				VALUES (?, ?, ?, 'TERAPEUTICO', 'INDIVIDUAL', true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, "SRV-" + sufijo, "Servicio " + sufijo);
	}
}
