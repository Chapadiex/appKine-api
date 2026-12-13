package com.akine.encounter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.akine.organization.application.FuncionesIaService;
import com.akine.TestcontainersConfiguration;
import com.akine.clinical.domain.exception.AccesoClinicoNoJustificadoException;
import com.akine.encounter.application.EvolucionDelCasoService;
import com.akine.encounter.application.EvolucionDelCasoView;
import com.akine.encounter.application.EvolucionDelPacienteService;
import com.akine.encounter.application.EvolucionDelPacienteService.ComparacionDeEpisodios;
import com.akine.encounter.application.EvolucionDelPacienteService.ResumenDeLaPersona;
import com.akine.encounter.application.SeguimientoDeMisPacientesService;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.CasoEnSeguimiento;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.Seguimiento;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento.Marca;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.exception.CasoNoAsignableException;
import com.akine.encounter.domain.exception.HistoriaNoAccesibleException;
import com.akine.encounter.support.EncounterFixtures;
import com.akine.encounter.support.EncounterFixtures.Miembro;
import com.akine.encounter.support.EncounterFixtures.Mundo;
import com.akine.organization.domain.exception.PermissionDeniedException;
import com.akine.testsupport.InsertarConId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * La pestana Evolucion del paciente contra PostgreSQL (D1): la evolucion del caso sin alertas, el
 * resumen de la persona, la comparacion de episodios, la puerta clinica, el tenant y la auditoria.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class EvolucionDelPacienteIT {

	private static final Instant AHORA = Instant.now().truncatedTo(ChronoUnit.MICROS);
	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Cordoba");

	@Autowired private EvolucionDelCasoService evolucionDelCaso;
	@Autowired private EvolucionDelPacienteService evolucionDelPaciente;
	@Autowired private SeguimientoDeMisPacientesService seguimiento;
	@Autowired private JdbcTemplate jdbc;
	@Autowired private FuncionesIaService funciones;

	private EncounterFixtures fixtures;
	private final AtomicInteger numeroDeSesion = new AtomicInteger();

	@BeforeEach
	void setUp() {
		fixtures = new EncounterFixtures(jdbc);
		numeroDeSesion.set(0);
	}

	@Test
	@DisplayName("con la funcion de IA del centro apagada, la evolucion del caso trae la lectura sin alertas")
	void evolucion_del_caso_sin_alertas() {
		Mundo m = fixtures.crearMundo();
		funciones.actualizar(m.organizationId(), true, false, true, true, 0, null);
		long caso = fixtures.crearCaso(m, 1);
		plan(m, caso, AHORA.minus(50, ChronoUnit.DAYS), 16);
		int[] dolor = {7, 7, 6, 5, 4, 3};
		for (int i = 0; i < dolor.length; i++) {
			Instant cuando = AHORA.minus(45 - 7L * i, ChronoUnit.DAYS);
			long sesion = sesionCerrada(m, caso, cuando, dolor[i], true);
			medicion(m, sesion, cuando, 90 + 5 * i);
		}
		Instant mediodiaDeHoy = LocalDate.now(ZONA).atTime(12, 0).atZone(ZONA).toInstant();
		turno(m, caso, mediodiaDeHoy, "RESERVADO");

		EvolucionDelCasoView vista = evolucionDelCaso.analizar(m.actor(), m.consultorioId(), caso, null);

		assertThat(vista.alertasDisponibles()).isFalse();
		assertThat(vista.hallazgos()).isEmpty();
		LecturaDelCaso lectura = vista.lectura();
		assertThat(lectura.problema()).isEqualTo("Rodilla derecha");
		assertThat(lectura.sesiones()).hasSize(6)
				.allSatisfy(s -> assertThat(s.profesionalNombre()).isEqualTo("Sintetico DePrueba"));
		assertThat(lectura.sesiones().getFirst().numero()).isEqualTo(1);
		assertThat(lectura.cambioDelDolor().estado()).isEqualTo(LecturaDelCaso.Estado.MEJORA_IMPORTANTE);
		assertThat(lectura.eventosDelPlan()).extracting(LecturaDelCaso.EventoDelPlan::texto)
				.containsExactly("Plan v1: 2 por semana, 8 semanas", "Plan v2: Se suma magnetoterapia");
		assertThat(lectura.medidas()).singleElement()
				.satisfies(medida -> {
					// La definicion del fixture no declara sentido de mejora: solo se dice que cambio.
					assertThat(medida.texto()).isEqualTo("Cambió (90 → 115 grados)");
					assertThat(medida.sesionesDesdeUltima()).isZero();
				});
		assertThat(lectura.paraHoy()).extracting(LecturaDelCaso.ItemParaHoy::texto)
				.contains("Dolor ↓ en 3 sesiones (5 → 3)", "Sesión 6 de 16 del plan", "Turno hoy 12:00 con vos");
		assertThat(lectura.desdeLaUltimaSesion().quedoDicho()).contains("Nota: Sintetica");
		assertThat(lectura.desdeLaUltimaSesion().cambios())
				.containsExactly("Sin inasistencias desde la última sesión");

		Integer auditorias = jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event
				 WHERE organization_id = ? AND event_type = 'EVOLUCION_DEL_CASO_ANALIZADA' AND entity_id = ?
				""", Integer.class, m.organizationId(), caso);
		assertThat(auditorias).isEqualTo(1);
	}

	@Test
	@DisplayName("el resumen da los casos de la historia, activos primero, y la comparacion los alinea")
	void resumen_y_comparacion() {
		Mundo m = fixtures.crearMundo();
		long anterior = fixtures.crearCaso(m, 1);
		for (int i = 0; i < 3; i++) {
			Instant cuando = AHORA.minus(300 - 7L * i, ChronoUnit.DAYS);
			long sesion = sesionCerrada(m, anterior, cuando, 8 - i, true);
			medicion(m, sesion, cuando, 80 + i);
		}
		cerrar(m, anterior, AHORA.minus(320, ChronoUnit.DAYS), AHORA.minus(250, ChronoUnit.DAYS));
		long actual = fixtures.crearCaso(m, 2);
		for (int i = 0; i < 4; i++) {
			Instant cuando = AHORA.minus(30 - 7L * i, ChronoUnit.DAYS);
			long sesion = sesionCerrada(m, actual, cuando, 7 - i, i != 1);
			if (i != 1) {
				medicion(m, sesion, cuando, 95 + i);
			}
		}

		ResumenDeLaPersona resumen = evolucionDelPaciente.resumen(m.actor(), m.consultorioId(),
				m.historiaClinicaId(), null);

		assertThat(resumen.casos()).extracting(c -> c.resumen().caso().casoId()).containsExactly(actual, anterior);
		EvolucionDelPacienteService.CasoResumido delActual = resumen.casos().getFirst();
		assertThat(delActual.resumen().sesiones()).isEqualTo(3);
		assertThat(delActual.resumen().dolorInicial()).isEqualTo(7);
		assertThat(delActual.resumen().dolorFinal()).isEqualTo(4);
		assertThat(delActual.resumen().problema()).isEqualTo("Rodilla derecha");
		assertThat(delActual.resumen().comparableCon()).isEqualTo(anterior);
		assertThat(delActual.profesionalPrincipal()).isEqualTo("Sintetico DePrueba");
		assertThat(delActual.resumen().medidas()).singleElement()
				.satisfies(medida -> assertThat(medida.valorFinal()).isEqualByComparingTo("98"));
		assertThat(resumen.casos().get(1).resumen().caso().motivoCierre()).isEqualTo("Alta sintetica");

		ComparacionDeEpisodios comparacion = evolucionDelPaciente.comparar(m.actor(), m.consultorioId(), actual,
				anterior, null);

		assertThat(comparacion.comparacion().actual().dolor()).extracting(p -> p.numero()).containsExactly(1, 2, 3);
		assertThat(comparacion.comparacion().anterior().dolor()).extracting(p -> p.valor().intValue())
				.containsExactly(8, 7, 6);
		assertThat(comparacion.comparacion().medidas()).singleElement()
				.satisfies(medida -> assertThat(medida.anterior()).hasSize(3));

		assertThat(auditadas(m, "EVOLUCION_DEL_PACIENTE_CONSULTADA", "HistoriaClinica", m.historiaClinicaId()))
				.isEqualTo(1);
		assertThat(auditadas(m, "EVOLUCION_EPISODIOS_COMPARADOS", "CasoClinico", actual)).isEqualTo(1);
	}

	@Test
	@DisplayName("la zona del caso, sus metas y sus actividades entran en la evolucion y en el resumen")
	void evolucion_con_zona_metas_y_actividades() {
		Mundo m = fixtures.crearMundo();
		long anterior = fixtures.crearCaso(m, 1);
		sesionCerrada(m, anterior, AHORA.minus(300, ChronoUnit.DAYS), 6, true);
		cerrar(m, anterior, AHORA.minus(320, ChronoUnit.DAYS), AHORA.minus(250, ChronoUnit.DAYS));
		zona(anterior, "RODILLA", "IZQUIERDA");
		long caso = fixtures.crearCaso(m, 2);
		// Las sesiones dicen "rodilla derecha": la zona del caso manda.
		zona(caso, "RODILLA", "IZQUIERDA");
		jdbc.update("""
				UPDATE medicion_definicion SET mejora_cuando = 'SUBE', grupo = 'MOVILIDAD', cambio_importante = 10
				 WHERE id = ?
				""", m.medicionDefinicionId());
		LocalDate objetivo = LocalDate.now(ZONA).plusWeeks(6);
		jdbc.update("""
				INSERT INTO caso_meta (organization_id, caso_id, definicion_id, lateralidad, valor, fecha_objetivo,
				                       creada_por, created_at, updated_at)
				VALUES (?, ?, ?, 'DERECHA', 130, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), caso, m.medicionDefinicionId(), objetivo, m.profesional().cuentaId());
		long escaleras = actividad(m, caso, "Subir escaleras", 1);
		long caminar = actividad(m, caso, "Caminar 20 cuadras", 2);
		int[] escalerasPorSesion = {3, 5, 7};
		for (int i = 0; i < 3; i++) {
			Instant cuando = AHORA.minus(20 - 7L * i, ChronoUnit.DAYS);
			long sesion = sesionCerrada(m, caso, cuando, 6 - i, true);
			medicion(m, sesion, cuando, 95 + 10 * i);
			valorDeActividad(m, sesion, escaleras, escalerasPorSesion[i], cuando);
			if (i == 0) {
				valorDeActividad(m, sesion, caminar, 4, cuando);
			}
		}

		LecturaDelCaso lectura = evolucionDelCaso.analizar(m.actor(), m.consultorioId(), caso, null).lectura();

		assertThat(lectura.problema()).isEqualTo("Rodilla izquierda");
		assertThat(lectura.zona()).isEqualTo("RODILLA");
		assertThat(lectura.lateralidad()).isEqualTo("IZQUIERDA");
		assertThat(lectura.medidas()).singleElement().satisfies(medida -> {
			assertThat(medida.grupo()).isEqualTo("MOVILIDAD");
			assertThat(medida.cambioImportante()).isEqualByComparingTo("10");
			assertThat(medida.estado()).isEqualTo(LecturaDelCaso.Estado.MEJORA_IMPORTANTE);
			assertThat(medida.texto()).isEqualTo("Mejora importante (95 → 115 grados)");
			assertThat(medida.meta().valor()).isEqualByComparingTo("130");
			assertThat(medida.meta().fechaObjetivo()).isEqualTo(objetivo);
		});
		assertThat(lectura.actividades()).extracting(LecturaDelCaso.ActividadLeida::nombre)
				.containsExactly("Subir escaleras", "Caminar 20 cuadras");
		assertThat(lectura.actividades().getFirst().serie().puntos()).extracting(p -> p.valor().intValue())
				.containsExactly(3, 5, 7);
		assertThat(lectura.actividades().getFirst().lectura().texto()).isEqualTo("Mejora (3 → 7/10)");
		assertThat(lectura.actividades().get(1).lectura().sesionesDesdeUltima()).isEqualTo(2);

		ResumenDeLaPersona resumen = evolucionDelPaciente.resumen(m.actor(), m.consultorioId(),
				m.historiaClinicaId(), null);

		EvolucionDelPacienteService.CasoResumido delCaso = resumen.casos().getFirst();
		assertThat(delCaso.resumen().caso().casoId()).isEqualTo(caso);
		assertThat(delCaso.resumen().problema()).isEqualTo("Rodilla izquierda");
		assertThat(delCaso.resumen().caso().zona()).isEqualTo("RODILLA");
		assertThat(delCaso.resumen().lateralidad()).isEqualTo("IZQUIERDA");
		assertThat(delCaso.resumen().comparableCon()).isEqualTo(anterior);
	}

	@Test
	@DisplayName("sin relacion hace falta justificacion; sin hc:read no se ve")
	void sin_relacion_ni_permiso() {
		Mundo m = fixtures.crearMundo();
		long caso = fixtures.crearCaso(m, 1);
		long otroCaso = fixtures.crearCaso(m, 2);
		sesionCerrada(m, caso, AHORA.minus(3, ChronoUnit.DAYS), 4, true);
		Miembro otro = fixtures.crearMiembro(m.organizationId(), m.consultorioId(), "PROFESIONAL",
				"otro-" + m.sufijo());
		Miembro administrativo = fixtures.crearMiembro(m.organizationId(), m.consultorioId(), "ADMINISTRATIVO",
				"adm-" + m.sufijo());

		assertThatThrownBy(() -> evolucionDelPaciente.resumen(otro.actor(), m.consultorioId(),
				m.historiaClinicaId(), null)).isInstanceOf(AccesoClinicoNoJustificadoException.class);
		assertThatThrownBy(() -> evolucionDelPaciente.comparar(otro.actor(), m.consultorioId(), caso, otroCaso,
				null)).isInstanceOf(AccesoClinicoNoJustificadoException.class);
		assertThatThrownBy(() -> evolucionDelPaciente.resumen(administrativo.actor(), m.consultorioId(),
				m.historiaClinicaId(), "Necesito verlo")).isInstanceOf(PermissionDeniedException.class);

		ResumenDeLaPersona resumen = evolucionDelPaciente.resumen(otro.actor(), m.consultorioId(),
				m.historiaClinicaId(), "Interconsulta pedida por el equipo");
		assertThat(resumen.casos()).hasSize(2);
		Integer conMotivo = jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event
				 WHERE organization_id = ? AND event_type = 'EVOLUCION_DEL_PACIENTE_CONSULTADA'
				   AND entity_id = ? AND reason = 'Interconsulta pedida por el equipo'
				""", Integer.class, m.organizationId(), m.historiaClinicaId());
		assertThat(conMotivo).isEqualTo(1);
	}

	@Test
	@DisplayName("la historia o el caso de otro centro responden como inexistentes, y otra sede no los ve")
	void otro_centro_y_otra_sede() {
		Mundo m = fixtures.crearMundo();
		long caso = fixtures.crearCaso(m, 1);
		Mundo otro = fixtures.crearMundo();
		long casoDelOtro = fixtures.crearCaso(otro, 1);

		assertThatThrownBy(() -> evolucionDelPaciente.resumen(otro.actor(), otro.consultorioId(),
				m.historiaClinicaId(), null)).isInstanceOf(HistoriaNoAccesibleException.class);
		assertThatThrownBy(() -> evolucionDelPaciente.comparar(otro.actor(), otro.consultorioId(), caso,
				casoDelOtro, null)).isInstanceOf(CasoNoAsignableException.class);
		assertThatThrownBy(() -> evolucionDelPaciente.comparar(m.actor(), m.consultorioId(), caso,
				casoDelOtro, null)).isInstanceOf(CasoNoAsignableException.class);

		long otraSede = fixtures.crearConsultorio(m.organizationId(), "Otra sede " + m.sufijo());
		Miembro deLaOtraSede = fixtures.crearMiembro(m.organizationId(), otraSede, "PROFESIONAL",
				"sede-" + m.sufijo());
		ResumenDeLaPersona resumen = evolucionDelPaciente.resumen(deLaOtraSede.actor(), otraSede,
				m.historiaClinicaId(), "Interconsulta");
		assertThat(resumen.casos()).isEmpty();

		long otroCaso = fixtures.crearCaso(m, 2);
		assertThatThrownBy(() -> evolucionDelPaciente.comparar(deLaOtraSede.actor(), otraSede, caso, otroCaso,
				"Interconsulta")).isInstanceOf(CasoNoAsignableException.class);
	}

	@Test
	@DisplayName("el seguimiento mira los casos activos de mi equipo en la sede, con sus sesiones y turnos agrupados")
	void seguimiento_de_mis_pacientes() {
		Mundo m = fixtures.crearMundo();
		long mio = fixtures.crearCaso(m, 1);
		long deOtro = fixtures.crearCaso(m, 2);
		long cerrado = fixtures.crearCaso(m, 3);
		long sali = fixtures.crearCaso(m, 4);
		equipo(m, mio, null);
		equipo(m, cerrado, null);
		equipo(m, sali, AHORA.minus(1, ChronoUnit.DAYS));
		cerrar(m, cerrado, AHORA.minus(90, ChronoUnit.DAYS), AHORA.minus(30, ChronoUnit.DAYS));
		// Dolor igual en cinco sesiones; la ultima, hace 20 dias.
		for (int i = 0; i < 5; i++) {
			sesionCerrada(m, mio, AHORA.minus(48 - 7L * i, ChronoUnit.DAYS), 6, true);
		}
		sesionCerrada(m, deOtro, AHORA.minus(3, ChronoUnit.DAYS), 6, true);
		turno(m, mio, AHORA.minus(10, ChronoUnit.DAYS), "AUSENTE");

		Seguimiento resultado = seguimiento.seguimiento(m.actor(), m.consultorioId());

		assertThat(resultado.casos()).extracting(CasoEnSeguimiento::casoId).containsExactly(mio);
		CasoEnSeguimiento caso = resultado.casos().getFirst();
		assertThat(caso.lectura().sesiones()).hasSize(5);
		assertThat(caso.analisis().indicadores().adherencia().ausentesEnTurno()).isEqualTo(1);
		assertThat(caso.marcas()).contains(Marca.SIN_MEJORA_DE_DOLOR, Marca.SIN_SESIONES_14_DIAS);
		assertThat(caso.personaId()).isEqualTo(jdbc.queryForObject(
				"SELECT persona_id FROM historia_clinica WHERE id = ?", Long.class, m.historiaClinicaId()));
		assertThat(caso.persona()).startsWith("Paciente" + m.sufijo());
		Integer auditorias = jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event
				 WHERE organization_id = ? AND event_type = 'SEGUIMIENTO_DE_PACIENTES_CONSULTADO'
				""", Integer.class, m.organizationId());
		assertThat(auditorias).isEqualTo(1);
	}

	// =================================================================================
	// Armado
	// =================================================================================

	/** El profesional del mundo en el equipo del caso; con {@code hasta}, ya salio. */
	private void equipo(Mundo m, long caso, Instant hasta) {
		jdbc.update("""
				INSERT INTO caso_profesional (organization_id, caso_id, profesional_membership_id, rol, desde, hasta,
				                              created_at, updated_at)
				VALUES (?, ?, ?, 'TRATANTE', ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), caso, m.profesional().membershipId(),
				ts(AHORA.minus(100, ChronoUnit.DAYS)), hasta == null ? null : ts(hasta));
	}

	private int auditadas(Mundo m, String evento, String entidad, long id) {
		return jdbc.queryForObject("""
				SELECT COUNT(*) FROM audit_event
				 WHERE organization_id = ? AND event_type = ? AND entity_type = ? AND entity_id = ?
				""", Integer.class, m.organizationId(), evento, entidad, id);
	}

	private void cerrar(Mundo m, long caso, Instant abierto, Instant cerrado) {
		jdbc.update("""
				UPDATE caso_clinico SET estado = 'CERRADO', abierto_en = ?, cerrado_en = ?, cerrado_por = ?,
				                        motivo_cierre = 'Alta sintetica'
				 WHERE id = ?
				""", ts(abierto), ts(cerrado), m.profesional().cuentaId(), caso);
	}

	private void zona(long caso, String zona, String lado) {
		jdbc.update("UPDATE caso_clinico SET zona = ?, lateralidad = ? WHERE id = ?", zona, lado, caso);
	}

	private long actividad(Mundo m, long caso, String nombre, int orden) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO caso_actividad (organization_id, caso_id, nombre, orden, creada_por, created_at,
				                            updated_at)
				VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), caso, nombre, orden, m.profesional().cuentaId());
	}

	private void valorDeActividad(Mundo m, long sesion, long actividad, int valor, Instant cuando) {
		jdbc.update("""
				INSERT INTO sesion_actividad (organization_id, sesion_id, actividad_id, valor, registrada_en,
				                              registrada_por_cuenta_id, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), sesion, actividad, valor, ts(cuando), m.profesional().cuentaId());
	}

	private void plan(Mundo m, long caso, Instant activadoEn, int planificadas) {
		long plan = InsertarConId.insertar(jdbc, """
				INSERT INTO plan_tratamiento (organization_id, caso_clinico_id, numero_plan, estado,
				                              creado_en, creado_por, activado_en, activado_por,
				                              created_at, updated_at)
				VALUES (?, ?, 1, 'ACTIVO', ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), caso, ts(activadoEn), m.profesional().cuentaId(), ts(activadoEn),
				m.profesional().cuentaId());
		InsertarConId.insertar(jdbc, """
				INSERT INTO plan_tratamiento_version (organization_id, plan_tratamiento_id, numero_version,
				        objetivos, frecuencia_semanal, duracion_semanas, registrada_en, registrada_por,
				        created_at, updated_at)
				VALUES (?, ?, 1, 'Objetivo sintetico', 2, 8, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), plan, ts(activadoEn), m.profesional().cuentaId());
		Instant cambio = activadoEn.plus(20, ChronoUnit.DAYS);
		long version = InsertarConId.insertar(jdbc, """
				INSERT INTO plan_tratamiento_version (organization_id, plan_tratamiento_id, numero_version,
				        objetivos, frecuencia_semanal, duracion_semanas, motivo_modificacion, registrada_en,
				        registrada_por, created_at, updated_at)
				VALUES (?, ?, 2, 'Objetivo sintetico', 2, 8, 'Se suma magnetoterapia', ?, ?,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), plan, ts(cambio), m.profesional().cuentaId());
		jdbc.update("""
				INSERT INTO plan_item (organization_id, plan_tratamiento_version_id, oferta_id,
				        oferta_consultorio_id, oferta_nombre, servicio_id, cantidad_planificada,
				        origen_autorizacion, created_at, updated_at)
				VALUES (?, ?, ?, ?, 'Oferta sintetica',
				        (SELECT servicio_id FROM oferta_servicio_consultorio WHERE id = ?), ?, 'DECLARADA',
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), version, m.ofertaId(), m.consultorioId(), m.ofertaId(), planificadas);
	}

	private void turno(Mundo m, long caso, Instant inicio, String estado) {
		InsertarConId.insertar(jdbc, """
				INSERT INTO turno (organization_id, consultorio_id, oferta_id, persona_id,
				                   profesional_membership_id, caso_id, inicio, fin, estado,
				                   reservado_por_cuenta_id, reservado_en, version, created_at, updated_at)
				VALUES (?, ?, ?, (SELECT persona_id FROM historia_clinica WHERE id = ?), ?, ?, ?, ?, ?,
				        ?, ?, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""",
				m.organizationId(), m.consultorioId(), m.ofertaId(), m.historiaClinicaId(),
				m.profesional().membershipId(), caso, ts(inicio), ts(inicio.plus(1, ChronoUnit.HOURS)), estado,
				m.profesional().cuentaId(), ts(inicio.minus(7, ChronoUnit.DAYS)));
	}

	private long sesionCerrada(Mundo m, long caso, Instant cerradaEn, int dolorEva, boolean presente) {
		int numero = numeroDeSesion.incrementAndGet();
		return InsertarConId.insertar(jdbc, """
				INSERT INTO sesion (organization_id, consultorio_id, historia_clinica_id, oferta_id,
				                    profesional_membership_id, estado, iniciada_en,
				                    iniciada_por_cuenta_id, caso_id, numero_en_caso,
				                    numero_sesion, cerrada_en, cerrada_por_cuenta_id, asistencia,
				                    dolor_eva, dolor_zona, dolor_lateralidad, nota_de_cierre,
				                    ultimo_numero_version, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, 'CERRADA', ?, ?, ?, ?, ?, ?, ?, ?, ?, 'rodilla', 'DERECHA', 'Sintetica',
				        1, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""",
				m.organizationId(), m.consultorioId(), m.historiaClinicaId(), m.ofertaId(),
				m.profesional().membershipId(), ts(cerradaEn.minus(1, ChronoUnit.HOURS)),
				m.profesional().cuentaId(), caso, numero, numero, ts(cerradaEn), m.profesional().cuentaId(),
				presente ? "PRESENTE" : "AUSENTE", presente ? dolorEva : null);
	}

	private void medicion(Mundo m, long sesion, Instant cuando, int valor) {
		jdbc.update("""
				INSERT INTO sesion_medicion (organization_id, sesion_id, definicion_id, definicion_codigo,
				                             definicion_nombre, definicion_unidad, definicion_tipo,
				                             definicion_version, lateralidad, valor_numerico,
				                             registrada_en, registrada_por_cuenta_id, version,
				                             created_at, updated_at)
				VALUES (?, ?, ?, 'ROM', 'Rango articular', 'grados', 'NUMERICO', 0, 'DERECHA', ?, ?, ?, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", m.organizationId(), sesion, m.medicionDefinicionId(), valor, ts(cuando),
				m.profesional().cuentaId());
	}

	private static Timestamp ts(Instant instante) {
		return Timestamp.from(instante);
	}
}
