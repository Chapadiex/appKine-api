package com.akine.organization;

import com.akine.TestcontainersConfiguration;
import com.akine.organization.application.MembershipService;
import com.akine.organization.application.MembershipView;
import com.akine.organization.application.OperatingActor;
import com.akine.organization.application.PagoService;
import com.akine.organization.application.PermissionEvaluatorService;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.PedidoDeCambioDePlan;
import com.akine.organization.domain.SolicitudDePrueba;
import com.akine.organization.domain.port.MovimientosDePlataformaPort;
import com.akine.organization.domain.port.MovimientosDePlataformaPort.Filtro;
import com.akine.organization.infrastructure.PedidoDeCambioDePlanRepository;
import com.akine.organization.infrastructure.SolicitudDePruebaRepository;
import com.akine.organization.spi.PermissionDecision;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las busquedas {@code q} de la plataforma y de colaboradores contra PostgreSQL real, en los campos
 * que se sumaron: movimientos (detalle y nota), intentos de pago (referencia, motivo, plan),
 * pedidos de cambio de plan (plan nuevo y anterior), solicitudes de prueba (nombre y apellido
 * juntos), centros (plan) y colaboradores (rol, estado, alcance y motivo en espanol).
 *
 * <p>Cada test usa su propio centro y un token unico, porque plan y plataforma son globales.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class BusquedaOrganizationIT {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private MovimientosDePlataformaPort movimientos;
	@Autowired private PagoService pagos;
	@Autowired private PedidoDeCambioDePlanRepository pedidos;
	@Autowired private SolicitudDePruebaRepository solicitudes;
	@Autowired private com.akine.organization.application.OrganizationService organizaciones;
	@Autowired private MembershipService membershipService;

	/** Leer colaboradores exige permiso; aca se prueba la busqueda y no la autorizacion. */
	@MockitoSpyBean private PermissionEvaluatorService permisos;

	@BeforeEach
	void concederPermisos() {
		org.mockito.Mockito.doReturn(PermissionDecision.concedida("ORGANIZACION", false))
				.when(permisos).requirePermission(org.mockito.ArgumentMatchers.any());
	}

	private static String token() {
		return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
	}

	private long organizacion(String nombre) {
		String slug = "busq-" + token();
		return InsertarConId.insertar(jdbc, """
				INSERT INTO organization (name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, 'America/Argentina/Cordoba', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", nombre, slug);
	}

	/** Un plan propio del test, con tilde en el nombre; devuelve su codigo. */
	private String plan(String token, String nombre) {
		String codigo = "T" + token.substring(0, 8).toUpperCase();
		jdbc.update("""
				INSERT INTO plan (code, name, active, ofrecido, version, created_at, updated_at)
				VALUES (?, ?, true, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""", codigo, nombre);
		return codigo;
	}

	private long suscripcion(long org, String planCode) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO subscription (organization_id, plan_id, status, started_at, active, version,
				                          created_at, updated_at)
				SELECT ?, id, 'ACTIVA', CURRENT_TIMESTAMP, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
				  FROM plan WHERE code = ?""", org, planCode);
	}

	// ------------------------------------------------------------ movimientos

	private List<Long> movimientos(String q) {
		return movimientos.buscar(new Filtro(q, null, null, null, null, null), 0, 50).stream()
				.map(MovimientosDePlataformaPort.Movimiento::id).toList();
	}

	@Test
	@DisplayName("movimientos: q encuentra por el detalle y la nota de cobros y cargos, con otras mayusculas y tildes")
	void movimientos_por_detalle_y_nota() {
		String tok = token();
		long org = organizacion("Centro Mov " + tok);
		long sub = suscripcion(org, "BASE");
		// Cobro anulado: su detalle es el motivo de anulacion. Cobro vigente: solo nota.
		long cobroAnulado = InsertarConId.insertar(jdbc, """
				INSERT INTO subscription_cobro (organization_id, subscription_id, periodo_desde, periodo_hasta,
				       meses, nota, registrado_por, registrado_en, anulado_en, anulado_por, motivo_anulacion)
				VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days', 1, NULL, 1,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1, ?)""", org, sub, "Transferencia duplicada ñoña " + tok);
		long cobroConNota = InsertarConId.insertar(jdbc, """
				INSERT INTO subscription_cobro (organization_id, subscription_id, periodo_desde, periodo_hasta,
				       meses, nota, registrado_por, registrado_en)
				VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days', 1, ?, 1,
				        CURRENT_TIMESTAMP)""", org, sub, "Abonó en ventanilla " + tok);
		long cargo = InsertarConId.insertar(jdbc, """
				INSERT INTO cargo_de_suscripcion (organization_id, concepto, importe, estado, creado_por, creado_en, nota)
				VALUES (?, ?, 10.00, 'PENDIENTE', 1, CURRENT_TIMESTAMP, ?)""", org, "Capacitación extra " + tok, "Nota Única " + tok);

		assertThat(movimientos("DUPLICADA NONA " + tok.toUpperCase())).containsExactly(cobroAnulado);
		assertThat(movimientos("abono EN VENTANILLA " + tok)).containsExactly(cobroConNota);
		assertThat(movimientos("CAPACITACION extra " + tok)).containsExactly(cargo);
		assertThat(movimientos("nota unica " + tok)).containsExactly(cargo);
		assertThat(movimientos("zzz-" + tok)).isEmpty();
		assertThat(movimientos(null)).contains(cobroAnulado, cobroConNota, cargo);
		assertThat(movimientos(null)).hasSizeGreaterThanOrEqualTo(3);
	}

	// ----------------------------------------------------------------- intentos

	private long intento(long org, long sub, UUID referencia, String planCode, String estado, String motivo) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO intento_de_pago (referencia, origen, organization_id, subscription_id, plan_code,
				       kinesiologia, actividades, ia, meses, monto_mensual_usd, porcentaje_descuento,
				       total_usd, ars_por_usd, total, moneda, estado, motivo_revision, idempotency_key,
				       creado_por, expira_en, version, created_at, updated_at)
				VALUES (?, 'CENTRO', ?, ?, ?, true, false, false, 1, 10, 0, 10, 1000, 10000, 'ARS', ?, ?, ?,
				        1, CURRENT_TIMESTAMP + INTERVAL '1 day', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				referencia, org, sub, planCode, estado, motivo, "idem-" + referencia);
	}

	private List<UUID> intentos(EstadoDeIntento estado, String q) {
		return pagos.listarParaPlataforma(estado, q, PageRequest.of(0, 50)).getContent().stream()
				.map(v -> v.referencia()).toList();
	}

	@Test
	@DisplayName("intentos de pago: q encuentra por referencia, motivo y plan (nombre y codigo), con y sin estado")
	void intentos_por_referencia_motivo_y_plan() {
		String tok = token();
		String planCode = plan(tok, "Plan Élite " + tok);
		long org = organizacion("Centro Intento " + tok);
		long sub = suscripcion(org, planCode);
		UUID porReferencia = UUID.randomUUID();
		UUID otro = UUID.randomUUID();
		intento(org, sub, porReferencia, planCode, "A_REVISAR", "Monto distinto al esperado " + tok);
		long sub2 = suscripcion(organizacion("Centro Intento B " + tok), "BASE");
		long org2 = jdbc.queryForObject("SELECT organization_id FROM subscription WHERE id = ?", Long.class, sub2);
		intento(org2, sub2, otro, "BASE", "RECHAZADO", "Otro motivo " + tok);

		String ref = porReferencia.toString();
		assertThat(intentos(null, ref.toUpperCase())).containsExactly(porReferencia);
		assertThat(intentos(null, ref.substring(9, 23))).containsExactly(porReferencia);
		assertThat(intentos(EstadoDeIntento.A_REVISAR, ref.toUpperCase())).containsExactly(porReferencia);
		assertThat(intentos(null, "MONTO DISTINTO AL ESPERADO " + tok)).containsExactly(porReferencia);
		assertThat(intentos(null, "plan elite " + tok.toUpperCase())).containsExactly(porReferencia);
		assertThat(intentos(null, planCode.toLowerCase())).containsExactly(porReferencia);
		assertThat(intentos(EstadoDeIntento.A_REVISAR, "plan elite " + tok)).containsExactly(porReferencia);
		assertThat(intentos(EstadoDeIntento.RECHAZADO, "plan elite " + tok)).isEmpty();
		assertThat(intentos(EstadoDeIntento.RECHAZADO, "otro motivo " + tok)).containsExactly(otro);
		assertThat(intentos(null, "no-existe-" + tok)).isEmpty();
		assertThat(intentos(null, null)).contains(porReferencia, otro);
	}

	// ------------------------------------------------------------------ pedidos

	private long pedido(long org, String planNuevo, String planAnterior, String estado) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO pedido_de_cambio_de_plan (organization_id, plan_code, kinesiologia, actividades, ia,
				       plan_code_anterior, kinesiologia_anterior, actividades_anterior, ia_anterior,
				       estado, pedido_por, version, created_at, updated_at, resuelto_en)
				VALUES (?, ?, true, false, false, ?, true, false, false, ?, 1, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP,
				        CASE WHEN ?::text = 'PENDIENTE' THEN NULL ELSE CURRENT_TIMESTAMP END)""",
				org, planNuevo, planAnterior, estado, estado);
	}

	@Test
	@DisplayName("pedidos de cambio de plan: q encuentra por el plan nuevo y por el anterior, y no trae uno que no coincide")
	void pedidos_por_plan_nuevo_y_anterior() {
		String tok = token();
		String nuevo = plan(tok, "Plan Ñuevo " + tok);
		String tok2 = token();
		String anterior = plan(tok2, "Plan Previo Único " + tok2);
		long conAmbos = pedido(organizacion("Centro Ped A " + tok), nuevo, anterior, "PENDIENTE");
		long sinRelacion = pedido(organizacion("Centro Ped B " + tok), "BASE", "RED", "PENDIENTE");

		assertThat(ids(pedidos.buscar(null, ("PLAN NUEVO " + tok), PageRequest.of(0, 50)).getContent()))
				.containsExactly(conAmbos);
		assertThat(ids(pedidos.buscar(null, ("previo unico " + tok2.toUpperCase()), PageRequest.of(0, 50))
				.getContent())).containsExactly(conAmbos);
		assertThat(ids(pedidos.buscar(PedidoDeCambioDePlan.Estado.PENDIENTE, (nuevo.toLowerCase()),
				PageRequest.of(0, 50)).getContent())).containsExactly(conAmbos);
		assertThat(ids(pedidos.buscar(PedidoDeCambioDePlan.Estado.APROBADO, ("plan nuevo " + tok),
				PageRequest.of(0, 50)).getContent())).isEmpty();
		assertThat(pedidos.buscar(null, ("nada-" + tok), PageRequest.of(0, 50)).getContent()).isEmpty();
		assertThat(ids(pedidos.buscar(null, null, PageRequest.of(0, 50)).getContent()))
				.contains(conAmbos, sinRelacion);
	}

	private static List<Long> ids(List<PedidoDeCambioDePlan> filas) {
		return filas.stream().map(PedidoDeCambioDePlan::getId).toList();
	}

	// ------------------------------------------------------------- solicitudes

	private long solicitud(String nombre, String apellido, String centro) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO solicitud_de_prueba (nombre, apellido, email, nombre_centro, kinesiologia, actividades,
				       sedes, interesa_ia, estado, idempotency_key, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, true, false, 'UNA', false, 'PENDIENTE', ?, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				nombre, apellido, "s-" + token() + "@ejemplo.test", centro, "solicitud-" + UUID.randomUUID());
	}

	@Test
	@DisplayName("solicitudes de prueba: q con nombre y apellido juntos, en otro caso de mayusculas y tildes, encuentra; otro nombre no")
	void solicitudes_por_nombre_y_apellido_juntos() {
		String tok = token();
		long esa = solicitud("Ángeles", "Ñoño" + tok, "Centro Uno " + tok);
		long otra = solicitud("Beatriz", "Pérez" + tok, "Centro Dos " + tok);

		assertThat(ids2("angeles NONO" + tok)).containsExactly(esa);
		assertThat(ids2("ÁNGELES ÑOÑO" + tok.toUpperCase())).containsExactly(esa);
		assertThat(ids2("beatriz perez" + tok)).containsExactly(otra);
		assertThat(ids2("angeles perez" + tok)).isEmpty();
		assertThat(solicitudes.buscar(SolicitudDePrueba.Estado.DESCARTADA, ("angeles nono" + tok),
				PageRequest.of(0, 50)).getContent()).isEmpty();
		assertThat(solicitudes.buscar(SolicitudDePrueba.Estado.PENDIENTE, ("angeles nono" + tok),
				PageRequest.of(0, 50)).getContent()).extracting(SolicitudDePrueba::getId).containsExactly(esa);
		assertThat(solicitudes.buscar(null, null, PageRequest.of(0, 50)).getContent())
				.extracting(SolicitudDePrueba::getId).contains(esa, otra);
	}

	private List<Long> ids2(String q) {
		return solicitudes.buscar(null, (q), PageRequest.of(0, 50)).getContent().stream()
				.map(SolicitudDePrueba::getId).toList();
	}

	// ----------------------------------------------------------------- centros

	@Test
	@DisplayName("centros (suscripcion): q encuentra por nombre y codigo del plan, con otras mayusculas y tildes, y no trae otro plan")
	void centros_por_plan() {
		String tok = token();
		String planCode = plan(tok, "Plan Máximo Ñu " + tok);
		long conPlan = organizacion("Centro A " + tok);
		suscripcion(conPlan, planCode);
		long otro = organizacion("Centro B " + tok);
		suscripcion(otro, "BASE");

		assertThat(centros("PLAN MAXIMO NU " + tok)).containsExactly(conPlan);
		assertThat(centros(planCode.toLowerCase())).containsExactly(conPlan);
		assertThat(centros("zzz-" + tok)).isEmpty();
		assertThat(centros(null)).contains(conPlan, otro);
	}

	private List<Long> centros(String q) {
		return organizaciones.listForPlatform(q, null, PageRequest.of(0, 200))
				.getContent().stream().map(l -> l.id()).toList();
	}

	// ----------------------------------------------------------- colaboradores

	private long colaborador(long org, String nombre, String apellido, String rol, Long consultorio,
			String estado, String motivo) {
		String email = "c-" + token() + "@ejemplo.test";
		long cuenta = InsertarConId.insertar(jdbc, """
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado, active, version,
				                    created_at, updated_at)
				VALUES (?, ?, ?, ?, 'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				email, email, nombre, apellido);
		boolean revocada = "REVOCADA".equals(estado);
		return InsertarConId.insertar(jdbc, """
				INSERT INTO membership (organization_id, consultorio_id, account_id, role_code, is_founder,
				       valid_from, estado, active, revoked_by_account_id, revoked_reason, version,
				       created_at, updated_at)
				VALUES (?, ?, ?, ?, false, (CURRENT_TIMESTAMP - INTERVAL '5 years'), ?, ?, ?, ?, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				org, consultorio, cuenta, rol, estado, !revocada, revocada ? cuenta : null, motivo);
	}

	private List<Long> colaboradores(long org, String q) {
		OperatingActor actor = new OperatingActor(1L, true, null);
		return membershipService.list(actor, org, q, Optional.empty(), PageRequest.of(0, 50))
				.getContent().stream().map(MembershipView::id).toList();
	}

	@Test
	@DisplayName("colaboradores: q encuentra por rol, estado, alcance y motivo de revocacion en espanol, con otras mayusculas y tildes")
	void colaboradores_por_rol_estado_alcance_y_motivo() {
		long org = organizacion("Centro Colab " + token());
		long sede = InsertarConId.insertar(jdbc, """
				INSERT INTO consultorio (organization_id, name, timezone, active, version, created_at, updated_at)
				VALUES (?, 'Sede Uno', 'America/Argentina/Cordoba', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""", org);
		long admin = colaborador(org, "Zeta", "Uno", "ORG_ADMIN", null, "ACTIVA", null);
		long prof = colaborador(org, "Yota", "Dos", "PROFESIONAL", sede, "ACTIVA", null);
		long revocado = colaborador(org, "Equis", "Tres", "ADMINISTRATIVO", sede, "REVOCADA", "Cambió de trabajo");

		assertThat(colaboradores(org, "ADMINISTRADOR DE LA ORGANIZACIÓN")).containsExactly(admin);
		assertThat(colaboradores(org, "toda la organización")).containsExactly(admin);
		assertThat(colaboradores(org, "profesional")).containsExactly(prof);
		assertThat(colaboradores(org, "REVOCADA")).containsExactly(revocado);
		assertThat(colaboradores(org, "administrativo")).containsExactly(revocado);
		assertThat(colaboradores(org, "CAMBIO DE TRABAJO")).containsExactly(revocado);
		assertThat(colaboradores(org, "suspendida")).isEmpty();
		assertThat(colaboradores(org, "zzz")).isEmpty();
		assertThat(colaboradores(org, null)).containsExactlyInAnyOrder(admin, prof, revocado);
	}

	// -------------------------------------------- etiquetas que ve la consola

	@Test
	@DisplayName("intentos de pago: q encuentra por el estado y el plan como se ven (Aprobado, Inicial, Consultorio)")
	void intentos_por_estado_y_plan_como_se_ven() {
		String tok = token();
		long org1 = organizacion("Centro Etiq A " + tok);
		long org2 = organizacion("Centro Etiq B " + tok);
		long aprobado = intento(org1, suscripcion(org1, "BASE"), UUID.randomUUID(), "BASE", "APROBADO", null);
		long rechazado = intento(org2, suscripcion(org2, "CRECIMIENTO"), UUID.randomUUID(), "CRECIMIENTO",
				"RECHAZADO", null);
		UUID refAprobado = refDe(aprobado);
		UUID refRechazado = refDe(rechazado);

		assertThat(intentos(null, "APROBADO")).contains(refAprobado).doesNotContain(refRechazado);
		assertThat(intentos(null, "rechazado")).contains(refRechazado).doesNotContain(refAprobado);
		assertThat(intentos(null, "inicial")).contains(refAprobado).doesNotContain(refRechazado);
		assertThat(intentos(null, "CONSULTORIO")).contains(refRechazado).doesNotContain(refAprobado);
		assertThat(intentos(null, "co")).contains(refRechazado);
		assertThat(intentos(EstadoDeIntento.APROBADO, "aprobado")).contains(refAprobado).doesNotContain(refRechazado);
	}

	private UUID refDe(long id) {
		return jdbc.queryForObject("SELECT referencia FROM intento_de_pago WHERE id = ?", UUID.class, id);
	}

	@Test
	@DisplayName("pedidos de cambio de plan: q encuentra por el estado y el plan como se ven")
	void pedidos_por_estado_y_plan_como_se_ven() {
		String tok = token();
		long cancelado = pedido(organizacion("Centro Etiq C " + tok), "RED", "BASE", "CANCELADO");
		long pendiente = pedido(organizacion("Centro Etiq D " + tok), "CRECIMIENTO", "BASE", "PENDIENTE");

		assertThat(ids(pedidos.buscar(null, "CANCELADO POR EL CENTRO", PageRequest.of(0, 200)).getContent()))
				.contains(cancelado).doesNotContain(pendiente);
		assertThat(ids(pedidos.buscar(null, "pendiente", PageRequest.of(0, 200)).getContent()))
				.contains(pendiente).doesNotContain(cancelado);
		assertThat(ids(pedidos.buscar(null, "Consultorio", PageRequest.of(0, 200)).getContent()))
				.contains(pendiente).doesNotContain(cancelado);
		assertThat(ids(pedidos.buscar(null, "centro", PageRequest.of(0, 200)).getContent())).contains(cancelado);
	}

	@Test
	@DisplayName("solicitudes de prueba: q encuentra por el estado y las sedes como se ven")
	void solicitudes_por_estado_y_sedes_como_se_ven() {
		String tok = token();
		long hastaTres = InsertarConId.insertar(jdbc, """
				INSERT INTO solicitud_de_prueba (nombre, apellido, email, nombre_centro, kinesiologia, actividades,
				       sedes, interesa_ia, estado, idempotency_key, version, created_at, updated_at, resuelta_en)
				VALUES ('Ana', ?, ?, 'Centro X', true, false, 'HASTA_TRES', false, 'DESCARTADA', ?, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""",
				"Etiq" + tok, "e-" + tok + "@ejemplo.test", "sol-" + UUID.randomUUID());
		long una = solicitud("Luz", "Etiq" + tok, "Centro Y");

		assertThat(ids2("DESCARTADO")).contains(hastaTres).doesNotContain(una);
		assertThat(ids2("hasta TRES sedes")).contains(hastaTres).doesNotContain(una);
		assertThat(ids2("una sede")).contains(una).doesNotContain(hastaTres);
		assertThat(ids2("pendiente")).contains(una).doesNotContain(hastaTres);
	}

	@Test
	@DisplayName("colaboradores: q encuentra por el nombre de la sede del alcance y por 'Fundador'")
	void colaboradores_por_sede_y_fundador() {
		long org = organizacion("Centro Colab2 " + token());
		long sede = InsertarConId.insertar(jdbc, """
				INSERT INTO consultorio (organization_id, name, timezone, active, version, created_at, updated_at)
				VALUES (?, 'Sede \u00d1and\u00fa', 'America/Argentina/Cordoba', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)""", org);
		long enSede = colaborador(org, "Zeta", "Uno", "PROFESIONAL", sede, "ACTIVA", null);
		long global = colaborador(org, "Yota", "Dos", "PROFESIONAL", null, "ACTIVA", null);
		jdbc.update("UPDATE membership SET is_founder = true WHERE id = ?", global);

		assertThat(colaboradores(org, "SEDE NANDU")).containsExactly(enSede);
		assertThat(colaboradores(org, "\u00f1and\u00fa")).containsExactly(enSede);
		assertThat(colaboradores(org, "fundador")).containsExactly(global);
		assertThat(colaboradores(org, "FUNDADORA")).isEmpty();
	}

	@Test
	@DisplayName("registro de pagos: q encuentra por el origen como se ve (Mercado Pago, D\u00e9bito autom\u00e1tico)")
	void movimientos_por_origen() {
		String tok = token();
		long org = organizacion("Centro Orig " + tok);
		long sub = suscripcion(org, "BASE");
		long mp = InsertarConId.insertar(jdbc, """
				INSERT INTO subscription_cobro (organization_id, subscription_id, periodo_desde, periodo_hasta,
				       meses, nota, origen, registrado_por, registrado_en)
				VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days', 1, ?, 'MERCADO_PAGO', 1,
				        CURRENT_TIMESTAMP)""", org, sub, "mp " + tok);
		long deb = InsertarConId.insertar(jdbc, """
				INSERT INTO subscription_cobro (organization_id, subscription_id, periodo_desde, periodo_hasta,
				       meses, nota, origen, registrado_por, registrado_en)
				VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days', 1, ?, 'DEBITO_AUTOMATICO', 1,
				        CURRENT_TIMESTAMP)""", org, sub, "deb " + tok);

		assertThat(movimientos("MERCADO PAGO")).contains(mp).doesNotContain(deb);
		assertThat(movimientos("debito automatico")).contains(deb).doesNotContain(mp);
		assertThat(movimientos("D\u00c9BITO")).contains(deb).doesNotContain(mp);
	}
}
