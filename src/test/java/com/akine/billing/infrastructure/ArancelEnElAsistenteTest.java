package com.akine.billing.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionDecision;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.billing.application.Cotizacion;
import com.akine.billing.application.CotizadorDeAtencion;
import com.akine.contracting.spi.ArancelDirectory;
import com.akine.contracting.spi.ArancelVigente;
import com.akine.contracting.spi.CoberturaCatalogoDirectory;
import com.akine.contracting.spi.ConvenioDeLaSede;
import com.akine.contracting.spi.MotivoSinArancel;
import com.akine.contracting.spi.PlanCoberturaSnapshot;
import com.akine.contracting.spi.ResolucionDeArancel;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.offering.spi.PrecioDeOferta;
import com.akine.organization.spi.PermissionGuard;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ArancelEnElAsistenteTest {

	private static final long ORG = 7L;
	private static final long SEDE = 3L;
	private static final LocalDate HOY = LocalDate.of(2026, 11, 23);
	private static PermissionEvaluator concedido() {
		PermissionEvaluator evaluador = mock(PermissionEvaluator.class);
		when(evaluador.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
		return evaluador;
	}

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, ORG, SEDE, "ADMINISTRATIVO");
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(HOY,
			ZoneId.of("America/Argentina/Cordoba"), null);

	private final CotizadorDeAtencion cotizador = mock(CotizadorDeAtencion.class);
	private final OfertaDirectory ofertas = mock(OfertaDirectory.class);
	private final ArancelDirectory aranceles = mock(ArancelDirectory.class);
	private final CoberturaCatalogoDirectory catalogo = mock(CoberturaCatalogoDirectory.class);
	private final PacienteDirectory pacientes = mock(PacienteDirectory.class);
	private final PermissionGuard permisos = mock(PermissionGuard.class);
	private final PermissionEvaluator evaluador = concedido();
	private final com.akine.resource.spi.CatalogoDirectory conceptos = mock(com.akine.resource.spi.CatalogoDirectory.class);
	private final ArancelEnElAsistente herramienta = new ArancelEnElAsistente(cotizador, ofertas,
			aranceles, catalogo, pacientes, permisos, evaluador, conceptos);

	// V83: la oferta individual es la practica de la sede; sin entrada en el mapa no tiene practica.
	private final java.util.Map<Long, Long> practicaDe = new java.util.HashMap<>();

	private OfertaSnapshot oferta(long id, String nombre) {
		return new OfertaSnapshot(id, ORG, SEDE, null, nombre, 45, 1, false, true, false, false, true,
				LocalDate.of(2020, 1, 1), null, true, practicaDe.get(id));
	}

	private void practicaDeLaSede(long ofertaId, Long practicaId) {
		practicaDe.put(ofertaId, practicaId);
		conOfertas();
	}

	private void conOfertas() {
		when(ofertas.activasDeLaSede(ORG, SEDE)).thenReturn(List.of(oferta(42L, "Kinesiología"),
				oferta(43L, "Kinesiología deportiva"), oferta(44L, "Yoga")));
		when(ofertas.find(ORG, SEDE, 42L)).thenReturn(Optional.of(oferta(42L, "Kinesiología")));
	}

	private static ArancelVigente arancel(long convenioId, long planId, String importe) {
		return new ArancelVigente(convenioId, "C" + convenioId, "Convenio " + convenioId, "POR_PRESTACION", 50L,
				planId, 900L, 1L, new BigDecimal(importe), new BigDecimal(importe), BigDecimal.ZERO, "ARS", false,
				false, false, 8, HOY, null, HOY, null, HOY, 42L);
	}

	private void conKinesiologia(BigDecimal precio, boolean admite) {
		conOfertas();
		when(ofertas.precioVigenteEl(ORG, SEDE, 42L, HOY)).thenReturn(Optional.of(
				new PrecioDeOferta(42L, precio, "ARS", admite)));
	}

	@Test
	void describe_la_herramienta() {
		assertThat(herramienta.nombre()).isEqualTo("arancel_vigente");
		assertThat(herramienta.descripcion()).isNotBlank();
		assertThat(herramienta.esquemaEntrada()).contains("oferta_id");
	}

	@Test
	void sin_persona_da_el_particular_y_un_plan_por_convenio_con_coseguro() {
		conKinesiologia(new BigDecimal("10000"), true);
		practicaDeLaSede(42L, 900L);
		when(aranceles.conveniosActivos(ORG, SEDE)).thenReturn(List.of(
				new ConvenioDeLaSede(1L, "C1", "Sede", 50L, 60L, false, null),
				new ConvenioDeLaSede(2L, "C2", "Plan", 50L, 60L, true, null),
				new ConvenioDeLaSede(3L, "C3", "Otro", 50L, 61L, true, null)));
		when(aranceles.resolver(ORG, SEDE, 50L, 60L, 900L, 42L, HOY))
				.thenReturn(ResolucionDeArancel.resuelta(arancel(1L, 60L, "7000")));
		when(aranceles.resolver(ORG, SEDE, 50L, 61L, 900L, 42L, HOY))
				.thenReturn(ResolucionDeArancel.sinArancel(MotivoSinArancel.SIN_CONVENIO_VIGENTE));
		when(catalogo.findPlan(ORG, 60L)).thenReturn(Optional.of(new PlanCoberturaSnapshot(60L, ORG, 50L, "OSDE",
				true, "210", "OSDE 210", HOY, null, false, false, BigDecimal.ZERO, "ARS", true)));

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("oferta", "kinesiologia"), CTX);

		assertThat(r.filas()).extracting(f -> f.get("fila")).containsExactly("PLAN");
		assertThat(r.resumen()).containsExactly(Map.entry("precio_particular", new BigDecimal("10000")),
				Map.entry("moneda", "ARS"), Map.entry("admite_obra_social", true));
		assertThat(r.filas().getFirst()).containsEntry("plan", "OSDE 210").containsEntry("alcance_convenio", "SEDE")
				.containsEntry("coseguro", new BigDecimal("3000"))
				.containsEntry("arancel_total", new BigDecimal("10000"));
		assertThat(r.advertencias()).hasSize(2).last().isEqualTo("Datos vigentes al 2026-11-23.");
		assertThat(r.advertencias().getFirst()).startsWith("1 plan(es)");
		assertThat(r.enlace()).isEqualTo("/servicios/ofertas/42/precios");
	}

	@Test
	void corta_en_el_tope_sin_contar_el_resumen() {
		conKinesiologia(new BigDecimal("10000"), true);
		practicaDeLaSede(42L, 900L);
		List<ConvenioDeLaSede> convenios = new ArrayList<>();
		for (long plan = 1; plan <= 55; plan++) {
			convenios.add(new ConvenioDeLaSede(plan, "C", "C", 50L, plan, false, null));
			when(aranceles.resolver(ORG, SEDE, 50L, plan, 900L, 42L, HOY))
					.thenReturn(ResolucionDeArancel.resuelta(arancel(plan, plan, "100")));
		}
		when(aranceles.conveniosActivos(ORG, SEDE)).thenReturn(convenios);
		when(catalogo.findPlan(eq(ORG), anyLong())).thenReturn(Optional.empty());

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("oferta_id", 42), CTX);

		assertThat(r.filas()).hasSize(ArancelEnElAsistente.TOPE);
		assertThat(r.advertencias()).contains("Hay 55 resultados; muestro los primeros 30");
	}

	@Test
	void sin_precio_ni_obra_social_avisa_las_dos_cosas() {
		conKinesiologia(null, false);

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("oferta", "Kinesiología"), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.resumen()).containsOnlyKeys("moneda", "admite_obra_social");
		assertThat(r.advertencias()).hasSize(3);
	}

	@Test
	void sin_practica_no_se_factura_a_obra_social() {
		conKinesiologia(new BigDecimal("10000"), true);
		practicaDeLaSede(42L, null);

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("oferta", "Kinesiología"), CTX);

		// Dos: la de la práctica y la de la etapa 1, que declara a qué fecha valen los datos.
		assertThat(r.advertencias()).hasSize(2).first().asString().contains("no tiene una práctica");
	}

	@Test
	void con_persona_devuelve_la_cotizacion() {
		when(ofertas.find(ORG, SEDE, 42L)).thenReturn(Optional.of(oferta(42L, "Kinesiología")));
		when(pacientes.find(ORG, 20L)).thenReturn(Optional.of(mock(PacienteSnapshot.class)));
		when(cotizador.cotizar(ORG, SEDE, 20L, 42L, null, HOY)).thenReturn(new Cotizacion(42L, "Kinesiología",
				new BigDecimal("10000"), "ARS", Cotizacion.COBERTURA, null, 5L, "OSDE", "OSDE 210", "Convenio",
				"PLAN", new BigDecimal("7000"), new BigDecimal("3000"), new BigDecimal("3000"), 8, 2, HOY, null,
				List.of("paso")));

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("oferta_id", 42, "persona_id", 20), CTX);

		assertThat(r.filas()).singleElement().satisfies(f -> {
			assertThat(f).containsEntry("fila", "COTIZACION").containsEntry("a_cobrar_al_paciente",
					new BigDecimal("3000"));
			assertThat((List<?>) f.get("donde_se_carga")).hasSize(2);
		});
	}

	@Test
	void la_cotizacion_nombra_a_la_persona() {
		when(ofertas.find(ORG, SEDE, 42L)).thenReturn(Optional.of(oferta(42L, "Kinesiología")));
		PacienteSnapshot maria = mock(PacienteSnapshot.class);
		when(maria.apellido()).thenReturn("López");
		when(maria.nombre()).thenReturn("María");
		when(pacientes.find(ORG, 20L)).thenReturn(Optional.of(maria));
		when(cotizador.cotizar(ORG, SEDE, 20L, 42L, null, HOY)).thenReturn(new Cotizacion(42L, "Kinesiología",
				new BigDecimal("10000"), "ARS", Cotizacion.COBERTURA, null, 5L, "OSDE", "OSDE 210", "Convenio",
				"PLAN", new BigDecimal("7000"), new BigDecimal("3000"), new BigDecimal("3000"), 8, 2, HOY, null,
				List.of("paso")));

		ResultadoDeHerramienta r = herramienta.ejecutar(ACTOR, Map.of("oferta_id", 42, "persona_id", 20), CTX);

		// Sin este campo el modelo no tiene marcador para el nombre, y el verificador le prohibe
		// escribirlo a mano: la respuesta no podria decir de quien es la cotizacion.
		assertThat(r.filas()).singleElement()
				.satisfies(f -> assertThat(f).containsEntry("persona", "López, María"));
	}

	@Test
	void con_persona_ajena_no_la_encuentra() {
		when(ofertas.find(ORG, SEDE, 42L)).thenReturn(Optional.of(oferta(42L, "Kinesiología")));
		when(pacientes.find(ORG, 20L)).thenReturn(Optional.empty());

		assertThat(herramienta.ejecutar(ACTOR, Map.of("oferta_id", 42, "persona_id", 20), CTX).advertencias())
				.containsExactly("No encontré esa persona");
	}

	@Test
	void la_actividad_ambigua_inexistente_o_ausente_es_un_error_legible() {
		conKinesiologia(new BigDecimal("1"), false);

		assertThatThrownBy(() -> herramienta.ejecutar(ACTOR, Map.of("oferta", "kine"), CTX))
				.hasMessageContaining("Hay varias actividades");
		assertThatThrownBy(() -> herramienta.ejecutar(ACTOR, Map.of("oferta", "zumba"), CTX))
				.hasMessageContaining("No encontré la actividad 'zumba'");
		assertThatThrownBy(() -> herramienta.ejecutar(ACTOR, Map.of(), CTX))
				.hasMessageContaining("Falta la actividad");
		when(ofertas.find(ORG, SEDE, 99L)).thenReturn(Optional.empty());
		assertThatThrownBy(() -> herramienta.ejecutar(ACTOR, Map.of("oferta_id", 99), CTX))
				.hasMessageContaining("99");
	}

	@Test
	void sin_permiso_o_sin_sede_rechaza() {
		when(evaluador.evaluate(any())).thenReturn(PermissionDecision.rechazada(com.akine.organization.spi.DenialKind.NO_PERMISSION));
		assertThat(herramienta.ejecutar(ACTOR, Map.of("oferta_id", 42), CTX).sinPermiso()).isTrue();
		assertThatThrownBy(() -> herramienta.ejecutar(new ActorDelAsistente(11L, false, ORG, null, "X"),
				Map.of("oferta_id", 42), CTX)).isInstanceOf(AccessDeniedException.class);
	}
	@Test
	void practica_por_codigo_filtra_ofertas_y_plan_en_fecha() {
		conKinesiologia(new BigDecimal("10000"), true);
		var concepto = new com.akine.resource.spi.CatalogoSnapshot(900L, ORG, "TENS", "Electroestimulación", null, null, true, true, null, null, 1);
		when(conceptos.practicasVigentes(eq(ORG), any())).thenReturn(List.of(concepto));
		practicaDeLaSede(42L, 900L);
		when(aranceles.conveniosActivos(ORG, SEDE)).thenReturn(List.of(new ConvenioDeLaSede(1L, "C", "C", 50L, 60L, false, null)));
		when(catalogo.findPlan(ORG, 60L)).thenReturn(Optional.of(planAmbar()));
		when(catalogo.planes(ORG)).thenReturn(List.of(planAmbar()));
		when(aranceles.resolver(ORG, SEDE, 50L, 60L, 900L, 42L, HOY)).thenReturn(ResolucionDeArancel.resuelta(arancel(1L, 60L, "7000")));
		var r = herramienta.ejecutar(ACTOR, Map.of("practica", "tens", "plan", "ambar", "fecha", "2026-11-23"), CTX);
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("oferta", "Kinesiología")
				.containsEntry("practica", "Electroestimulación").containsEntry("tope_mensual", 8).containsEntry("mes", "2026-11"));
	}

	@Test
	void practica_no_habilitada_no_cotiza_y_denegacion_precede_lectura() {
		conKinesiologia(BigDecimal.ONE, true);
		var concepto = new com.akine.resource.spi.CatalogoSnapshot(901L, ORG, "MAG", "Magnetoterapia", null, null, true, true, null, null, 1);
		when(conceptos.practicasVigentes(eq(ORG), any())).thenReturn(List.of(concepto));
		assertThat(herramienta.ejecutar(ACTOR, Map.of("practica", "mag"), CTX).filas()).isEmpty();
		when(evaluador.evaluate(any())).thenReturn(PermissionDecision.rechazada(com.akine.organization.spi.DenialKind.NO_PERMISSION));
		assertThat(herramienta.ejecutar(ACTOR, Map.of("practica", "mag"), CTX).sinPermiso()).isTrue();
	}

	private PlanCoberturaSnapshot planAmbar() {
		return new PlanCoberturaSnapshot(60L, ORG, 50L, "Financiador", true, "P", "Plan Ámbar", HOY, null, false, false, BigDecimal.ZERO, "ARS", true);
	}

	private void prepararPractica() {
		conKinesiologia(BigDecimal.TEN, true);
		var p = new com.akine.resource.spi.CatalogoSnapshot(900L, ORG, "TENS", "Electroestimulación", null, null, true, true, null, null, 1);
		when(conceptos.practicasVigentes(eq(ORG), any())).thenReturn(List.of(p));
		practicaDeLaSede(42L, 900L);
	}

	@Test
	void distingue_practica_ausente_plan_ausente_y_plan_sin_arancel() {
		prepararPractica();
		practicaDeLaSede(42L, null);
		assertThat(herramienta.ejecutar(ACTOR, Map.of("practica", "tens", "plan", "ambar"), CTX).advertencias())
				.anyMatch(a -> a.contains("práctica no está habilitada"));
		practicaDeLaSede(42L, 900L);
		var ausente = herramienta.ejecutar(ACTOR, Map.of("practica", "tens", "plan", "ambar"), CTX);
		assertThat(ausente.advertencias()).anyMatch(a -> a.contains("No encontré un plan"));
		assertThat(ausente.advertencias()).noneMatch(a -> a.contains("práctica no está habilitada"));
		when(catalogo.planes(ORG)).thenReturn(List.of(planAmbar()));
		var sinArancel = herramienta.ejecutar(ACTOR, Map.of("practica", "tens", "plan", "ambar"), CTX);
		assertThat(sinArancel.advertencias()).anyMatch(a -> a.contains("Sin arancel vigente para Kinesiología"));
		assertThat(sinArancel.filas()).isEmpty();
	}

	@Test
	void plan_sin_actividad_recorre_las_actividades_de_la_sede() {
		conKinesiologia(BigDecimal.TEN, true);
		practicaDeLaSede(42L, 900L);
		when(catalogo.planes(ORG)).thenReturn(List.of(planAmbar()));
		when(catalogo.findPlan(ORG, 60L)).thenReturn(Optional.of(planAmbar()));
		when(aranceles.conveniosActivos(ORG, SEDE)).thenReturn(List.of(new ConvenioDeLaSede(1L, "C", "C", 50L, 60L, false, 8)));
		when(aranceles.resolver(ORG, SEDE, 50L, 60L, 900L, 42L, HOY)).thenReturn(ResolucionDeArancel.sinArancel(MotivoSinArancel.SIN_CONVENIO_VIGENTE));
		var r = herramienta.ejecutar(ACTOR, Map.of("plan", "ambar"), CTX);
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("oferta", "Kinesiología")
				.containsEntry("tope_mensual", 8));
		assertThat(r.advertencias()).contains("No se indicó la actividad: se muestran las de la sede con ese plan.")
				.noneMatch(a -> a.startsWith("Sin arancel vigente para "));
	}

	@Test
	void tope_de_convenio_sin_arancel_no_inventa_montos() {
		prepararPractica();
		when(catalogo.planes(ORG)).thenReturn(List.of(planAmbar()));
		when(catalogo.findPlan(ORG, 60L)).thenReturn(Optional.of(planAmbar()));
		when(aranceles.conveniosActivos(ORG, SEDE)).thenReturn(List.of(new ConvenioDeLaSede(1L, "C", "C", 50L, 60L, false, 8)));
		when(aranceles.resolver(ORG, SEDE, 50L, 60L, 900L, 42L, HOY)).thenReturn(ResolucionDeArancel.sinArancel(MotivoSinArancel.SIN_CONVENIO_VIGENTE));
		var r = herramienta.ejecutar(ACTOR, Map.of("practica", "tens", "plan", "ambar"), CTX);
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("plan", "Plan Ámbar")
				.containsEntry("tope_mensual", 8).containsEntry("mes", "2026-11").containsEntry("tope_origen", "CONFIGURACION_ACTUAL").doesNotContainKeys("precio_particular", "coseguro", "paga_la_obra_social"));
		assertThat(r.advertencias()).anyMatch(a -> a.contains("Sin arancel vigente para Kinesiología"));
	}

	@Test
	void practica_en_varias_ofertas_y_cotizacion_con_persona() {
		prepararPractica();
		practicaDeLaSede(43L, 900L);
		when(ofertas.precioVigenteEl(ORG, SEDE, 43L, HOY)).thenReturn(Optional.of(new PrecioDeOferta(43L, BigDecimal.TEN, "ARS", false)));
		var r = herramienta.ejecutar(ACTOR, Map.of("practica", "tens"), CTX);
		// Con varias actividades cada particular es un item: queda como fila y no hay resumen.
		assertThat(r.filas()).extracting(f -> f.get("oferta")).containsExactly("Kinesiología", "Kinesiología deportiva");
		assertThat(r.filas()).allSatisfy(f -> assertThat(f).containsEntry("fila", "PARTICULAR").containsKey("precio_particular"));
		assertThat(r.resumen()).isEmpty();
		when(pacientes.find(ORG, 20L)).thenReturn(Optional.of(mock(PacienteSnapshot.class)));
		var c = new Cotizacion(42L, "Kinesiología", BigDecimal.TEN, "ARS", Cotizacion.COBERTURA, null, 5L, "F", "P", "C", "PLAN", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, 8, 2, HOY, null, List.of());
		when(cotizador.cotizarPractica(ORG, SEDE, 20L, 42L, 5L, HOY, 900L)).thenReturn(c);
		var persona = herramienta.ejecutar(ACTOR, Map.of("practica", "tens", "oferta_id", 42, "persona_id", 20, "cobertura_id", 5), CTX);
		assertThat(persona.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("practica", "Electroestimulación")
				.containsEntry("sesiones_cubiertas_en_el_mes", 2).containsEntry("mes", "2026-11"));
	}

	@Test
	void practica_fuera_de_la_actividad_indicada_o_pasada_como_actividad_se_busca_en_la_sede() {
		prepararPractica();
		practicaDeLaSede(42L, null);
		practicaDeLaSede(43L, 900L);
		when(ofertas.precioVigenteEl(ORG, SEDE, 43L, HOY)).thenReturn(Optional.of(new PrecioDeOferta(43L, BigDecimal.TEN, "ARS", false)));
		var enOtra = herramienta.ejecutar(ACTOR, Map.of("oferta", "Kinesiología", "practica", "tens"), CTX);
		assertThat(enOtra.filas()).extracting(f -> f.get("oferta")).containsExactly("Kinesiología deportiva");
		assertThat(enOtra.advertencias()).anyMatch(a -> a.startsWith("Electroestimulación no está habilitada en Kinesiología"));
		var comoActividad = herramienta.ejecutar(ACTOR, Map.of("oferta", "TENS"), CTX);
		assertThat(comoActividad.filas()).extracting(f -> f.get("oferta")).containsExactly("Kinesiología deportiva");
		assertThat(comoActividad.advertencias()).anyMatch(a -> a.contains("es una práctica, no una actividad"));
	}

	@Test
	void actividad_sin_obra_social_con_plan_pedido_da_el_particular_y_ninguna_fila_de_plan() {
		conKinesiologia(new BigDecimal("15000"), false);
		practicaDeLaSede(42L, 900L);
		when(catalogo.planes(ORG)).thenReturn(List.of(planAmbar()));
		when(catalogo.findPlan(ORG, 60L)).thenReturn(Optional.of(planAmbar()));
		when(aranceles.conveniosActivos(ORG, SEDE)).thenReturn(List.of(new ConvenioDeLaSede(1L, "C", "C", 50L, 60L, false, 2)));
		when(aranceles.resolver(ORG, SEDE, 50L, 60L, 900L, 42L, HOY)).thenReturn(ResolucionDeArancel.resuelta(arancel(1L, 60L, "12000")));
		var r = herramienta.ejecutar(ACTOR, Map.of("oferta", "kinesiologia", "plan", "ambar"), CTX);
		assertThat(r.filas()).isEmpty();
		assertThat(r.resumen()).containsEntry("precio_particular", new BigDecimal("15000"));
		assertThat(r.advertencias()).contains("La actividad no admite obra social: se cobra siempre como particular.");
	}

	@Test
	void el_plan_se_reconoce_escrito_con_su_financiador() {
		conKinesiologia(BigDecimal.TEN, true);
		practicaDeLaSede(42L, 900L);
		when(catalogo.planes(ORG)).thenReturn(List.of(planAmbar()));
		when(catalogo.findPlan(ORG, 60L)).thenReturn(Optional.of(planAmbar()));
		when(aranceles.conveniosActivos(ORG, SEDE)).thenReturn(List.of(new ConvenioDeLaSede(1L, "C", "C", 50L, 60L, false, 2)));
		when(aranceles.resolver(ORG, SEDE, 50L, 60L, 900L, 42L, HOY)).thenReturn(ResolucionDeArancel.resuelta(arancel(1L, 60L, "7")));
		var r = herramienta.ejecutar(ACTOR, Map.of("oferta", "kinesiologia", "plan", "Financiador Plan Ámbar"), CTX);
		assertThat(r.advertencias()).noneMatch(a -> a.contains("No encontré un plan"));
		assertThat(r.filas()).extracting(f -> f.get("fila")).containsExactly("PLAN");
	}

	@Test
	void un_periodo_que_incluye_hoy_cotiza_hoy() {
		conKinesiologia(new BigDecimal("18000"), false);
		var r = herramienta.ejecutar(ACTOR, Map.of("oferta", "kinesiologia", "fecha", "este_mes"), CTX);
		assertThat(r.resumen()).containsEntry("precio_particular", new BigDecimal("18000"));
		// Se pidio el mes (desde el 01) y se cotizo hoy: se declara el dia efectivo, y no como periodo.
		assertThat(r.advertencias()).contains("Datos vigentes al 2026-11-23.")
				.noneMatch(a -> a.startsWith("Período consultado:"));
	}

	@Test
	void una_sede_sin_actividades_activas_lo_dice_como_dato_y_no_como_error() {
		when(ofertas.activasDeLaSede(ORG, SEDE)).thenReturn(List.of());

		for (Map<String, Object> entrada : List.<Map<String, Object>>of(Map.of("oferta", "Fisioterapia"), Map.of(),
				Map.of("plan", "Plan 300"))) {
			var r = herramienta.ejecutar(ACTOR, entrada, CTX);
			assertThat(r.sinPermiso()).isFalse();
			assertThat(r.filas()).isEmpty();
			assertThat(r.advertencias()).anyMatch(a -> a.contains("no tiene actividades activas"));
		}
	}

	@Test
	void una_practica_que_no_esta_activa_es_un_dato_y_no_un_error() {
		prepararPractica();
		var r = herramienta.ejecutar(ACTOR, Map.of("practica", "ondas de choque", "plan", "ambar"), CTX);

		assertThat(r.sinPermiso()).isFalse();
		assertThat(r.filas()).isEmpty();
		assertThat(r.advertencias()).anyMatch(a -> a.contains("No hay una práctica activa llamada 'ondas de choque'"));
	}

	@Test
	void con_la_persona_sola_cotiza_las_actividades_con_su_cobertura() {
		conKinesiologia(BigDecimal.TEN, true);
		when(pacientes.find(ORG, 20L)).thenReturn(Optional.of(mock(PacienteSnapshot.class)));
		when(cotizador.cotizar(eq(ORG), eq(SEDE), eq(20L), anyLong(), org.mockito.ArgumentMatchers.isNull(), eq(HOY))).thenAnswer(inv -> {
			long oferta = inv.getArgument(3);
			boolean cubre = oferta == 42L;
			return new Cotizacion(oferta, "Actividad " + oferta, new BigDecimal("18000"), "ARS",
					cubre ? Cotizacion.COBERTURA : Cotizacion.SIN_COBERTURA, cubre ? null : "sin convenio", cubre ? 5L : null,
					cubre ? "Obra Social del Sur" : null, cubre ? "Plan 300" : null, null, "PLAN", new BigDecimal("12000"),
					new BigDecimal("6000"), new BigDecimal("6000"), cubre ? 8 : null, cubre ? 8 : null, HOY, null, List.of());
		});

		var r = herramienta.ejecutar(ACTOR, Map.of("persona_id", 20), CTX);

		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("fila", "COTIZACION"));
		assertThat(r.advertencias()).contains("No se indicó la actividad: se muestran las que esta persona usa con su cobertura.");
	}
}
