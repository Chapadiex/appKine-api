package com.akine.encounter;

import com.akine.testsupport.InsertarConId;
import com.akine.TestcontainersConfiguration;
import com.akine.clinical.spi.RelacionAsistencialProbe;
import com.akine.encounter.infrastructure.EncounterRelacionAsistencialProbe;
import com.akine.organization.application.PermissionEvaluatorService;
import com.akine.organization.spi.PermissionDecision;
import com.akine.person.application.OperatingActor;
import com.akine.person.application.PersonaBusqueda;
import com.akine.person.application.PersonaPagina;
import com.akine.person.application.PersonaService;
import com.akine.person.application.PersonaView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;

/**
 * La relacion asistencial real (C-3) contra MySQL real: las dos consultas nuevas y los vinculos,
 * con datos.
 *
 * <p>El unitario ({@code EncounterRelacionAsistencialProbeTest}) fija el algoritmo con los puertos
 * mockeados; este fija que el SQL detras de ellos responda lo mismo. Un predicado que olvida la
 * sede, la organizacion o la baja logica no falla: devuelve {@code true} para quien no debia, y lo
 * paga el paciente cuyo acceso clinico deja de pedir justificacion.
 *
 * <p><b>Los profesionales se crean con membership de SEDE, que es el caso real.</b> Una version
 * anterior de este fixture los creaba de alcance organizacion para que el contrato viejo
 * ({@code AccountContextDirectory.membership}, que solo ve esa) diera verde, y el verde escondia
 * que un profesional de una sola sede nunca tendria relacion asistencial. El fixture no se adapta
 * al codigo.
 *
 * <p>Todo sintetico (AGENT.md seccion 10). Cada escenario arma su propia organizacion con sufijo
 * unico, asi que no dependen del orden ni se pisan entre si.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class RelacionAsistencialIT {

	private static final String ZONA = "America/Argentina/Cordoba";
	private static final Instant ANCLA =
			Instant.parse("2026-03-10T12:00:00Z").truncatedTo(ChronoUnit.MICROS);

	@Autowired private RelacionAsistencialProbe sonda;
	@Autowired private ApplicationContext contexto;
	@Autowired private JdbcTemplate jdbc;
	@Autowired private PersonaService personaService;

	/**
	 * Para «mis pacientes»: lo que se prueba es el SQL del padron contra la sonda, no la
	 * autorizacion (la prueba {@code PacienteReadIT}), y algunos casos piden contextos que el guard
	 * rechazaria antes de llegar a la consulta. La sonda no lo usa.
	 */
	@MockitoSpyBean private PermissionEvaluatorService permisos;

	@BeforeEach
	void concederPermisos() {
		doReturn(PermissionDecision.concedida("ORGANIZACION", false))
				.when(permisos).requirePermission(any());
	}

	// =================================================================================
	// El bean
	// =================================================================================

	@Test
	@DisplayName("hay un solo RelacionAsistencialProbe y es el de encounter")
	void hay_un_solo_bean_y_es_el_real() {
		// AC-1
		Map<String, RelacionAsistencialProbe> beans =
				contexto.getBeansOfType(RelacionAsistencialProbe.class);

		assertThat(beans)
				.as("el consumidor inyecta un bean singular: dos implementaciones conviviendo "
						+ "romperian el arranque, o peor, ganaria la que Spring prefiera")
				.hasSize(1);
		assertThat(sonda).isInstanceOf(EncounterRelacionAsistencialProbe.class);
	}

	// =================================================================================
	// Por turno
	// =================================================================================

	@Test
	@DisplayName("un turno RESERVADO del profesional con la persona da relacion")
	void turno_reservado_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), f.personaId(),
				f.ofertaId(), "RESERVADO");

		assertThat(consultar(f)).isTrue();
	}

	@Test
	@DisplayName("un turno CONFIRMADO del profesional con la persona da relacion")
	void turno_confirmado_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), f.personaId(),
				f.ofertaId(), "CONFIRMADO");

		assertThat(consultar(f)).isTrue();
	}

	@Test
	@DisplayName("un turno con el paciente en la recepcion (en espera) da relacion")
	void turno_en_espera_da_relacion() {
		// AC-1. Desde E-4 (DP-16) la espera es de la recepcion y el turno sigue RESERVADO: la
		// relacion no puede perderse porque el paciente haya pasado por el mostrador.
		Fixture f = crearFixture();
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), f.personaId(),
				f.ofertaId(), "RESERVADO");
		long turnoId = jdbc.queryForObject(
				"SELECT MAX(id) FROM turno WHERE organization_id = ? AND persona_id = ?",
				Long.class, f.organizationId(), f.personaId());
		jdbc.update("""
				INSERT INTO recepcion (organization_id, consultorio_id, turno_id, estado, llegada_en,
				                       llegada_por_cuenta_id, modalidad, motivo_particular,
				                       en_espera_desde, version)
				VALUES (?, ?, ?, 'EN_ESPERA', CURRENT_TIMESTAMP, ?, 'PARTICULAR', 'Abona en el mostrador',
				        CURRENT_TIMESTAMP, 0)
				""", f.organizationId(), f.sedeId(), turnoId, f.cuentaId());

		assertThat(consultar(f)).isTrue();
	}

	@Test
	@DisplayName("un turno CANCELADO no da relacion: la persona nunca fue atendida")
	void turno_cancelado_no_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), f.personaId(),
				f.ofertaId(), "CANCELADO");

		assertThat(consultar(f)).isFalse();
	}

	@Test
	@DisplayName("un turno AUSENTE no da relacion: la persona no vino")
	void turno_ausente_no_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), f.personaId(),
				f.ofertaId(), "AUSENTE");

		assertThat(consultar(f)).isFalse();
	}

	@Test
	@DisplayName("el turno de OTRO profesional con la persona no da relacion a este actor")
	void turno_de_otro_profesional_no_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarTurno(f, f.organizationId(), f.sedeId(), f.otroMembershipId(),
				f.personaId(), f.ofertaId(), "CONFIRMADO");

		assertThat(consultar(f)).isFalse();
		assertThat(sonda.tieneRelacionAsistencial(f.organizationId(), f.sedeId(),
				f.otraCuentaId(), f.personaId()))
				.as("y el turno si le da relacion a su profesional: el escenario esta bien armado")
				.isTrue();
	}

	@Test
	@DisplayName("un turno vivo en OTRA sede de la misma organizacion no da relacion en esta")
	void turno_de_otra_sede_no_da_relacion() {
		// AC-1
		// Con un vinculo de alcance organizacion, que cubre las dos sedes: lo que separa una
		// sede de la otra es solo el predicado de consultorio de la consulta de turnos.
		Fixture f = crearFixture();
		insertarTurno(f, f.organizationId(), f.otraSedeId(), f.membershipOrgId(), f.personaId(),
				f.ofertaOtraSedeId(), "CONFIRMADO");

		assertThat(sonda.tieneRelacionAsistencial(
				f.organizationId(), f.sedeId(), f.cuentaOrgId(), f.personaId())).isFalse();
		assertThat(sonda.tieneRelacionAsistencial(
				f.organizationId(), f.otraSedeId(), f.cuentaOrgId(), f.personaId()))
				.as("y en la sede del turno si hay relacion: el escenario esta bien armado")
				.isTrue();
	}

	@Test
	@DisplayName("un turno vivo de OTRA organizacion no da relacion")
	void turno_de_otra_organizacion_no_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		Fixture ajena = crearFixture();
		// Una fila de otro tenant que, de olvidarse el predicado de organizacion, calzaria por
		// profesional y por persona. La base la admite (no hay FK compuesta): es justamente el
		// dato que el WHERE tiene que dejar afuera.
		insertarTurno(f, ajena.organizationId(), ajena.sedeId(), f.membershipId(),
				f.personaId(), ajena.ofertaId(), "CONFIRMADO");

		assertThat(consultar(f)).isFalse();
	}

	// =================================================================================
	// Por sesion
	// =================================================================================

	@Test
	@DisplayName("una sesion iniciada por el actor sobre la historia de la persona da relacion")
	void sesion_iniciada_por_el_actor_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarSesion(f, f.sedeId(), f.otroMembershipId(), f.cuentaId(), false);

		assertThat(consultar(f)).isTrue();
	}

	@Test
	@DisplayName("una sesion con la membership del actor, iniciada por otra cuenta, da relacion")
	void sesion_con_la_membership_del_actor_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarSesion(f, f.sedeId(), f.membershipId(), f.otraCuentaId(), false);

		assertThat(consultar(f)).isTrue();
	}

	@Test
	@DisplayName("una sesion de otro actor sobre la misma historia no da relacion")
	void sesion_de_otro_actor_no_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarSesion(f, f.sedeId(), f.otroMembershipId(), f.otraCuentaId(), false);

		assertThat(consultar(f)).isFalse();
		assertThat(sonda.tieneRelacionAsistencial(f.organizationId(), f.sedeId(),
				f.otraCuentaId(), f.personaId()))
				.as("y esa sesion si le da relacion a su actor: el escenario esta bien armado")
				.isTrue();
	}

	@Test
	@DisplayName("una sesion del actor en OTRA sede no da relacion en esta")
	void sesion_de_otra_sede_no_da_relacion() {
		// AC-1
		// Vinculo de alcance organizacion, por la misma razon que en el turno de otra sede.
		Fixture f = crearFixture();
		insertarSesion(f, f.otraSedeId(), f.membershipOrgId(), f.cuentaOrgId(), false);

		assertThat(sonda.tieneRelacionAsistencial(
				f.organizationId(), f.sedeId(), f.cuentaOrgId(), f.personaId())).isFalse();
		assertThat(sonda.tieneRelacionAsistencial(
				f.organizationId(), f.otraSedeId(), f.cuentaOrgId(), f.personaId()))
				.as("y en la sede de la sesion si hay relacion: el escenario esta bien armado")
				.isTrue();
	}

	@Test
	@DisplayName("una sesion dada de baja no da relacion")
	void sesion_borrada_no_da_relacion() {
		// AC-1
		Fixture f = crearFixture();
		insertarSesion(f, f.sedeId(), f.membershipId(), f.cuentaId(), true);

		assertThat(consultar(f)).isFalse();
	}

	@Test
	@DisplayName("sin turnos ni sesiones no hay relacion")
	void sin_evidencia_no_hay_relacion() {
		// AC-1
		assertThat(consultar(crearFixture())).isFalse();
	}

	// =================================================================================
	// Alcance del vinculo: sede u organizacion
	// =================================================================================

	@Test
	@DisplayName("profesional de UNA sola sede con turno vivo: true en su sede, false en otra")
	void profesional_de_una_sede_con_turno() {
		// AC-1
		Fixture f = crearFixture();
		Actor solo = crearActor(f, f.sedeId(), "ACTIVA", -5 * 365, null, true);
		insertarTurno(f, f.organizationId(), f.sedeId(), solo.membershipId(), f.personaId(),
				f.ofertaId(), "CONFIRMADO");
		// Tambien tiene turno en la otra sede, con la misma membership, que no la cubre: la
		// unica razon para el false es el alcance del vinculo.
		insertarTurno(f, f.organizationId(), f.otraSedeId(), solo.membershipId(), f.personaId(),
				f.ofertaOtraSedeId(), "CONFIRMADO");

		assertThat(consultar(f, solo, f.sedeId())).isTrue();
		assertThat(consultar(f, solo, f.otraSedeId())).isFalse();
	}

	@Test
	@DisplayName("profesional de UNA sola sede con sesion: true en su sede, false en otra")
	void profesional_de_una_sede_con_sesion() {
		// AC-1
		Fixture f = crearFixture();
		Actor solo = crearActor(f, f.sedeId(), "ACTIVA", -5 * 365, null, true);
		insertarSesion(f, f.sedeId(), solo.membershipId(), solo.cuentaId(), false);
		insertarSesion(f, f.otraSedeId(), solo.membershipId(), solo.cuentaId(), false);

		assertThat(consultar(f, solo, f.sedeId())).isTrue();
		assertThat(consultar(f, solo, f.otraSedeId())).isFalse();
	}

	@Test
	@DisplayName("vinculo de alcance ORGANIZACION: true en cualquier sede donde haya evidencia")
	void vinculo_de_organizacion_cubre_cualquier_sede() {
		// AC-1
		Fixture f = crearFixture();
		Actor org = crearActor(f, null, "ACTIVA", -5 * 365, null, true);
		insertarTurno(f, f.organizationId(), f.sedeId(), org.membershipId(), f.personaId(),
				f.ofertaId(), "RESERVADO");
		insertarSesion(f, f.otraSedeId(), org.membershipId(), org.cuentaId(), false);

		assertThat(consultar(f, org, f.sedeId())).isTrue();
		assertThat(consultar(f, org, f.otraSedeId())).isTrue();
	}

	// =================================================================================
	// Vinculos que no cuentan: el estado, la ventana y la baja
	// =================================================================================

	@Test
	@DisplayName("membership SUSPENDIDA: false aunque tenga turno y sesion")
	void membership_suspendida_no_da_relacion() {
		// AC-1
		assertVinculoNoCuenta(crearFixture(), "SUSPENDIDA", -5 * 365, null, true);
	}

	@Test
	@DisplayName("membership REVOCADA: false aunque tenga turno y sesion")
	void membership_revocada_no_da_relacion() {
		// AC-1
		assertVinculoNoCuenta(crearFixture(), "REVOCADA", -5 * 365, null, true);
	}

	@Test
	@DisplayName("membership VENCIDA: false aunque tenga turno y sesion")
	void membership_vencida_no_da_relacion() {
		// AC-1
		assertVinculoNoCuenta(crearFixture(), "ACTIVA", -5 * 365, -1, true);
	}

	@Test
	@DisplayName("membership con BAJA LOGICA: false aunque tenga turno y sesion")
	void membership_dada_de_baja_no_da_relacion() {
		// AC-1
		assertVinculoNoCuenta(crearFixture(), "ACTIVA", -5 * 365, null, false);
	}

	/**
	 * Un profesional cuyo vinculo no cuenta, con un turno vivo y una sesion en su sede: el
	 * resultado tiene que ser {@code false}, y el control de que la evidencia existe es el mismo
	 * escenario con el vinculo en regla.
	 */
	private void assertVinculoNoCuenta(Fixture f, String estado, int desdeDias, Integer hastaDias,
			boolean active) {
		Actor sinValor = crearActor(f, f.sedeId(), estado, desdeDias, hastaDias, active);
		insertarTurno(f, f.organizationId(), f.sedeId(), sinValor.membershipId(), f.personaId(),
				f.ofertaId(), "CONFIRMADO");
		insertarSesion(f, f.sedeId(), sinValor.membershipId(), sinValor.cuentaId(), false);

		assertThat(consultar(f, sinValor, f.sedeId())).isFalse();

		Actor enRegla = crearActor(f, f.sedeId(), "ACTIVA", -5 * 365, null, true);
		insertarTurno(f, f.organizationId(), f.sedeId(), enRegla.membershipId(), f.personaId(),
				f.ofertaId(), "CONFIRMADO");
		assertThat(consultar(f, enRegla, f.sedeId()))
				.as("con el vinculo en regla la misma evidencia da relacion: el escenario esta "
						+ "bien armado")
				.isTrue();
	}

	// =================================================================================
	// «Mis pacientes» del padron: la misma regla, escrita en SQL en PersonaRepository
	// =================================================================================

	@Test
	@DisplayName("mios=true trae solo a los propios, con su total y su paginado")
	void mios_filtra_la_pagina_y_el_total() {
		Fixture f = crearFixture();
		Padron p = crearPadron(f);
		OperatingActor profesional = new OperatingActor(f.cuentaId(), false, f.organizationId(), f.sedeId());

		PersonaPagina todos = padron(profesional, true, 0, 50);

		assertThat(todos.contenido()).extracting(PersonaView::id)
				.containsExactlyInAnyOrderElementsOf(p.propias());
		assertThat(todos.total()).isEqualTo(p.propias().size());
		assertThat(todos.contenido()).extracting(PersonaView::esMiPaciente).containsOnly(true);

		PersonaPagina segunda = padron(profesional, true, 1, 3);
		assertThat(segunda.contenido()).hasSize(1);
		assertThat(segunda.total()).isEqualTo(p.propias().size());
	}

	@Test
	@DisplayName("esMiPaciente, mios y la sonda del acceso clinico responden lo mismo para cada persona")
	void el_padron_coincide_con_la_sonda() {
		Fixture f = crearFixture();
		Padron p = crearPadron(f);

		// El profesional de una sede y el de alcance organizacion (que no tiene nada propio aca
		// salvo lo que le demos), en las dos sedes.
		insertarTurno(f, f.organizationId(), f.otraSedeId(), f.membershipOrgId(), p.sinNada(),
				f.ofertaOtraSedeId(), "CONFIRMADO");
		for (long[] quien : new long[][] {
				{f.cuentaId(), f.sedeId()}, {f.otraCuentaId(), f.sedeId()},
				{f.cuentaOrgId(), f.sedeId()}, {f.cuentaOrgId(), f.otraSedeId()},
				{f.cuentaId(), f.otraSedeId()}}) {
			OperatingActor actor = new OperatingActor(quien[0], false, f.organizationId(), quien[1]);
			List<Long> segunLaSonda = p.todas().stream()
					.filter(id -> sonda.tieneRelacionAsistencial(f.organizationId(), quien[1], quien[0], id))
					.toList();

			PersonaPagina sinFiltro = padron(actor, false, 0, 50);

			assertThat(sinFiltro.contenido()).extracting(PersonaView::id)
					.containsExactlyInAnyOrderElementsOf(p.todas());
			assertThat(sinFiltro.contenido().stream().filter(PersonaView::esMiPaciente).map(PersonaView::id))
					.as("cuenta %s en sede %s", quien[0], quien[1])
					.containsExactlyInAnyOrderElementsOf(segunLaSonda);
			assertThat(padron(actor, true, 0, 50).contenido()).extracting(PersonaView::id)
					.containsExactlyInAnyOrderElementsOf(segunLaSonda);
		}
	}

	@Test
	@DisplayName("sin sede o sin vinculo en ella, mios viene vacio y nadie es mi paciente")
	void sin_vinculo_no_hay_mis_pacientes() {
		Fixture f = crearFixture();
		crearPadron(f);
		Actor suspendido = crearActor(f, f.sedeId(), "SUSPENDIDA", -5 * 365, null, true);

		for (OperatingActor actor : List.of(
				new OperatingActor(suspendido.cuentaId(), false, f.organizationId(), f.sedeId()),
				new OperatingActor(f.cuentaId(), false, f.organizationId(), f.otraSedeId()),
				new OperatingActor(f.cuentaId(), false, f.organizationId(), null))) {
			PersonaPagina mios = padron(actor, true, 0, 50);
			assertThat(mios.contenido()).isEmpty();
			assertThat(mios.total()).isZero();
			assertThat(padron(actor, false, 0, 50).contenido())
					.isNotEmpty()
					.extracting(PersonaView::esMiPaciente).containsOnly(false);
		}
	}

	/** Las personas del escenario: todas las de la organizacion y las propias de {@code f.cuentaId()}. */
	private record Padron(List<Long> todas, List<Long> propias, long sinNada) {
	}

	private Padron crearPadron(Fixture f) {
		Fixture ajena = crearFixture();

		long reservado = f.personaId();
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), reservado,
				f.ofertaId(), "RESERVADO");

		Paciente atendido = crearPaciente(f, "Atendido", true);
		insertarSesion(f, atendido.historiaId(), f.sedeId(), f.membershipId(), f.cuentaId(), false);

		// La sesion es de otro vinculo pero la inicio su cuenta.
		Paciente iniciado = crearPaciente(f, "Iniciado", true);
		insertarSesion(f, iniciado.historiaId(), f.sedeId(), f.otroMembershipId(), f.cuentaId(), false);

		Paciente cancelado = crearPaciente(f, "Cancelado", true);
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), cancelado.personaId(),
				f.ofertaId(), "CANCELADO");
		Paciente ausente = crearPaciente(f, "Ausente", true);
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), ausente.personaId(),
				f.ofertaId(), "AUSENTE");
		Paciente deOtro = crearPaciente(f, "DeOtro", true);
		insertarTurno(f, f.organizationId(), f.sedeId(), f.otroMembershipId(), deOtro.personaId(),
				f.ofertaId(), "RESERVADO");
		Paciente otraSede = crearPaciente(f, "OtraSede", true);
		insertarTurno(f, f.organizationId(), f.otraSedeId(), f.membershipId(), otraSede.personaId(),
				f.ofertaOtraSedeId(), "RESERVADO");
		Paciente borrada = crearPaciente(f, "SesionBorrada", true);
		insertarSesion(f, borrada.historiaId(), f.sedeId(), f.membershipId(), f.cuentaId(), true);
		Paciente sinHistoria = crearPaciente(f, "SinHistoria", false);
		insertarTurno(f, f.organizationId(), f.sedeId(), f.membershipId(), sinHistoria.personaId(),
				f.ofertaId(), "CONFIRMADO");
		// Un turno de OTRA organizacion que calzaria por vinculo y persona si faltara el tenant.
		Paciente turnoAjeno = crearPaciente(f, "TurnoAjeno", true);
		insertarTurno(f, ajena.organizationId(), f.sedeId(), f.membershipId(), turnoAjeno.personaId(),
				ajena.ofertaId(), "CONFIRMADO");
		// Y una persona de otra organizacion, con turno del mismo vinculo: no aparece nunca.
		insertarTurno(f, ajena.organizationId(), f.sedeId(), f.membershipId(), ajena.personaId(),
				ajena.ofertaId(), "CONFIRMADO");

		// El paciente nuevo, con turno y todavia sin historia, ya es propio (12/12/2026).
		List<Long> propias = List.of(reservado, atendido.personaId(), iniciado.personaId(),
				sinHistoria.personaId());
		List<Long> todas = List.of(reservado, atendido.personaId(), iniciado.personaId(),
				cancelado.personaId(), ausente.personaId(), deOtro.personaId(), otraSede.personaId(),
				borrada.personaId(), sinHistoria.personaId(), turnoAjeno.personaId());
		return new Padron(todas, propias, cancelado.personaId());
	}

	/** La busqueda del padron, sin texto, con o sin el filtro. */
	private PersonaPagina padron(OperatingActor actor, boolean mios, int page, int size) {
		return personaService.buscar(
				actor, new PersonaBusqueda(null, null, null, "", null, null, mios), page, size);
	}

	private record Paciente(long personaId, long historiaId) {
	}

	private Paciente crearPaciente(Fixture f, String apellido, boolean conHistoria) {
		long personaId = insertar("""
				INSERT INTO persona (organization_id, apellido, nombre, apellido_clave,
				                     nombre_clave, active, version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', ?, 'SINTETICO', true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{f.organizationId(), apellido, apellido.toUpperCase()});
		long historiaId = !conHistoria ? -1 : insertar("""
				INSERT INTO historia_clinica (organization_id, persona_id, abierta_en, abierta_por,
				                              active, version, created_at, updated_at)
				VALUES (?, ?, CURRENT_TIMESTAMP, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{f.organizationId(), personaId, f.cuentaId()});
		return new Paciente(personaId, historiaId);
	}

	// =================================================================================
	// Operaciones
	// =================================================================================

	private boolean consultar(Fixture f) {
		return sonda.tieneRelacionAsistencial(
				f.organizationId(), f.sedeId(), f.cuentaId(), f.personaId());
	}

	private boolean consultar(Fixture f, Actor actor, long sedeId) {
		return sonda.tieneRelacionAsistencial(
				f.organizationId(), sedeId, actor.cuentaId(), f.personaId());
	}

	/**
	 * Un turno insertado directo, con las columnas que exigen los CHECK de cada estado.
	 *
	 * <p>El CANCELADO lleva su baja logica ({@code deleted_at}) y su motivo, como lo deja el ciclo
	 * de M12; el AUSENTE conserva {@code deleted_at} en NULL (V38, punto 2). EN_ESPERA ya no es un
	 * estado del turno desde V78 (DP-16): {@code ck_turno_estado} lo rechaza.
	 */
	private void insertarTurno(Fixture f, long organizationId, long consultorioId,
			long membershipId, long personaId, long ofertaId, String estado) {

		Timestamp inicio = utc(ANCLA.plus(1, ChronoUnit.DAYS));
		Timestamp fin = utc(ANCLA.plus(1, ChronoUnit.DAYS).plus(60, ChronoUnit.MINUTES));
		Timestamp ahora = utc(ANCLA);
		boolean cancelado = estado.equals("CANCELADO");
		boolean ausente = estado.equals("AUSENTE");
		boolean enEspera = estado.equals("EN_ESPERA");

		jdbc.update("""
				INSERT INTO turno (organization_id, consultorio_id, oferta_id, persona_id,
				                   profesional_membership_id, inicio, fin, estado,
				                   motivo_cancelacion, cancelado_en, cancelado_por_cuenta_id,
				                   ausente_en, llegada_en, llegada_por_cuenta_id,
				                   reservado_por_cuenta_id, reservado_en, deleted_at, version,
				                   created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, CAST(? AS timestamptz), CAST(? AS timestamptz), ?, ?, CAST(? AS timestamptz), ?, CAST(? AS timestamptz), CAST(? AS timestamptz), ?, ?, CAST(? AS timestamptz), CAST(? AS timestamptz), 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""",
				organizationId, consultorioId, ofertaId, personaId, membershipId, inicio, fin,
				estado,
				cancelado ? "Cancelado por el paciente" : null,
				cancelado ? ahora : null,
				cancelado ? f.cuentaId() : null,
				ausente ? ahora : null,
				enEspera ? ahora : null,
				enEspera ? f.cuentaId() : null,
				f.cuentaId(), ahora,
				cancelado ? ahora : null);
	}

	/**
	 * Una sesion en BORRADOR sobre la historia del fixture. {@code profesional_membership_id} e
	 * {@code iniciada_por_cuenta_id} se pasan por separado porque son las dos puertas por las que
	 * el contrato reconoce al actor.
	 */
	private void insertarSesion(Fixture f, long consultorioId, long membershipId,
			long iniciadaPorCuentaId, boolean borrada) {

		insertarSesion(f, f.historiaClinicaId(), consultorioId, membershipId, iniciadaPorCuentaId, borrada);
	}

	private void insertarSesion(Fixture f, long historiaClinicaId, long consultorioId, long membershipId,
			long iniciadaPorCuentaId, boolean borrada) {

		jdbc.update("""
				INSERT INTO sesion (organization_id, consultorio_id, historia_clinica_id, oferta_id,
				                    profesional_membership_id, estado, numero_sesion, iniciada_en,
				                    iniciada_por_cuenta_id, asistencia, cerrada_en,
				                    cerrada_por_cuenta_id, ultimo_numero_version, deleted_at,
				                    version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, 'BORRADOR', NULL, CAST(? AS timestamptz), ?, NULL, NULL, NULL, 0, CAST(? AS timestamptz), 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""",
				f.organizationId(), consultorioId, historiaClinicaId, f.ofertaId(),
				membershipId, utc(ANCLA), iniciadaPorCuentaId, borrada ? utc(ANCLA) : null);
	}

	/**
	 * El instante como {@code Timestamp} en hora de pared UTC: la aplicacion configura
	 * {@code hibernate.jdbc.time_zone: UTC} y un {@code Timestamp.from} pasado por JDBC se
	 * correria tres horas (ver {@code TimelineIT}).
	 */
	private static Timestamp utc(Instant instante) {
		return Timestamp.valueOf(LocalDateTime.ofInstant(instante, ZoneOffset.UTC));
	}

	// =================================================================================
	// Fixture — todo sintetico (AGENT.md seccion 10)
	// =================================================================================

	/**
	 * Una organizacion con dos sedes, una persona con historia clinica, una oferta por sede y tres
	 * profesionales: el actor y "otro", ambos con membership de la sede A, y uno de alcance
	 * organizacion.
	 */
	private record Fixture(
			long organizationId, long sedeId, long otraSedeId,
			long cuentaId, long membershipId, long otraCuentaId, long otroMembershipId,
			long cuentaOrgId, long membershipOrgId,
			long personaId, long historiaClinicaId, long ofertaId, long ofertaOtraSedeId) {
	}

	/** Un profesional creado por un escenario: su cuenta y su membership. */
	private record Actor(long cuentaId, long membershipId) {
	}

	private Fixture crearFixture() {
		String sufijo = UUID.randomUUID().toString().substring(0, 12);

		long organizationId = insertar("""
				INSERT INTO organization (name, slug, timezone, active, version,
				                          created_at, updated_at)
				VALUES (?, ?, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{"Centro Sintetico " + sufijo, "relacion-it-" + sufijo, ZONA});

		long sedeId = crearConsultorio(organizationId, "Sede A " + sufijo);
		long otraSedeId = crearConsultorio(organizationId, "Sede B " + sufijo);

		long cuentaId = crearCuenta("actor-" + sufijo);
		long membershipId = crearMembership(
				organizationId, sedeId, cuentaId, "ACTIVA", -5 * 365, null, true);
		long otraCuentaId = crearCuenta("otro-" + sufijo);
		long otroMembershipId = crearMembership(
				organizationId, sedeId, otraCuentaId, "ACTIVA", -5 * 365, null, true);
		long cuentaOrgId = crearCuenta("org-" + sufijo);
		long membershipOrgId = crearMembership(
				organizationId, null, cuentaOrgId, "ACTIVA", -5 * 365, null, true);

		long personaId = insertar("""
				INSERT INTO persona (organization_id, apellido, nombre, apellido_clave,
				                     nombre_clave, active, version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', ?, 'SINTETICO', true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{
						organizationId, "Paciente" + sufijo, ("PACIENTE" + sufijo).toUpperCase()});

		insertar("""
				INSERT INTO perfil_paciente (organization_id, persona_id, activado_en, activado_por,
				                             active, version, created_at, updated_at)
				VALUES (?, ?, CURRENT_TIMESTAMP, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{organizationId, personaId, cuentaId});

		long historiaClinicaId = insertar("""
				INSERT INTO historia_clinica (organization_id, persona_id, abierta_en, abierta_por,
				                              active, version, created_at, updated_at)
				VALUES (?, ?, CURRENT_TIMESTAMP, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{organizationId, personaId, cuentaId});

		// V83: la oferta INDIVIDUAL es una practica de la sede (tipo PRACTICA, sin servicio). La
		// misma practica puede ofrecerse en las dos sedes: el unique es por sede.
		long especialidadId = insertar("""
				INSERT INTO especialidad (organization_id, codigo, name, valid_from, active, version,
				                          created_at, updated_at)
				VALUES (?, ?, ?, (CURRENT_TIMESTAMP - INTERVAL '5 years'), true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{organizationId, "ESP-" + sufijo, "Especialidad " + sufijo});
		long practicaId = insertar("""
				INSERT INTO practica (organization_id, especialidad_id, codigo, name, valid_from, active,
				                      tipo, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, (CURRENT_TIMESTAMP - INTERVAL '5 years'), true, 'PRACTICA', 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{organizationId, especialidadId, "PS-" + sufijo, "Practica de sede " + sufijo});
		jdbc.update("""
				INSERT INTO practica_arancel (organization_id, practica_id, importe, moneda, version,
				                              created_at, updated_at)
				VALUES (?, ?, 8500.00, 'ARS', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, practicaId);

		// Desde V86 la practica individual es una oferta del centro: la misma vale en las dos sedes.
		long ofertaId = crearOferta(organizationId, practicaId, "Oferta " + sufijo);
		long ofertaOtraSedeId = ofertaId;

		return new Fixture(organizationId, sedeId, otraSedeId, cuentaId, membershipId,
				otraCuentaId, otroMembershipId, cuentaOrgId, membershipOrgId, personaId,
				historiaClinicaId, ofertaId, ofertaOtraSedeId);
	}

	/**
	 * Un profesional nuevo en la organizacion del fixture. {@code consultorioId} nulo es alcance
	 * organizacion; los dias son relativos a hoy ({@code hastaDias} nulo es sin fin).
	 */
	private Actor crearActor(Fixture f, Long consultorioId, String estado, int desdeDias,
			Integer hastaDias, boolean active) {
		long cuentaId = crearCuenta("prof-" + UUID.randomUUID().toString().substring(0, 12));
		return new Actor(cuentaId, crearMembership(
				f.organizationId(), consultorioId, cuentaId, estado, desdeDias, hastaDias, active));
	}

	private long crearConsultorio(long organizationId, String nombre) {
		return insertar("""
				INSERT INTO consultorio (organization_id, name, timezone, active, version,
				                         created_at, updated_at)
				VALUES (?, ?, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{organizationId, nombre, ZONA});
	}

	private long crearCuenta(String alias) {
		String email = alias + "@ejemplo.test";
		return insertar("""
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado, active,
				                    version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', 'DePrueba', 'ACTIVA', true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{email, email});
	}

	/**
	 * Una membership con el estado, la ventana y la baja logica que pida el escenario. La baja
	 * logica es {@code active = 0} con {@code deleted_at}, como la deja el ciclo de M01.
	 */
	private long crearMembership(long organizationId, Long consultorioId, long cuentaId,
			String estado, int desdeDias, Integer hastaDias, boolean active) {
		return insertar("""
				INSERT INTO membership (organization_id, consultorio_id, account_id, role_code,
				                        is_founder, valid_from, valid_until, estado, active,
				                        deleted_at, version, created_at, updated_at)
				VALUES (?, ?, ?, 'PROFESIONAL', false,
				        (CURRENT_TIMESTAMP + make_interval(days => ?)),
				        (CURRENT_TIMESTAMP + make_interval(days => ?)),
				        ?, CAST(? AS boolean), CAST(? AS timestamptz), 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{organizationId, consultorioId, cuentaId, desdeDias,
						hastaDias, estado, active ? 1 : 0,
						active ? null : utc(ANCLA)});
	}

	private long crearOferta(long organizationId, long practicaId, String nombre) {
		return insertar("""
				INSERT INTO oferta_servicio_consultorio
				       (organization_id, practica_id, nombre_comercial, modalidad,
				        duracion_minutos, capacidad, precio_base, moneda, admite_obra_social,
				        requiere_caso_clinico, genera_registro_clinico, requiere_profesional,
				        requiere_espacio, vigencia_desde, active, version, created_at, updated_at)
				VALUES (?, ?, ?, 'INDIVIDUAL', 60, 1, 8500.00, 'ARS', false, false, false, true, false,
				        CAST(CURRENT_DATE - INTERVAL '5 years' AS date), true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", new Object[]{organizationId, practicaId, nombre});
	}

	private long insertar(String sql, Object[] args) {
		return InsertarConId.insertar(jdbc, sql, args);
	}
}
