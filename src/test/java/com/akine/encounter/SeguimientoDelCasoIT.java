package com.akine.encounter;

import com.akine.TestcontainersConfiguration;
import com.akine.clinical.application.ActividadDelCasoService;
import com.akine.clinical.application.ActividadDelCasoView;
import com.akine.clinical.application.MetaDelCasoService;
import com.akine.clinical.application.MetaDelCasoView;
import com.akine.clinical.application.OperatingActor;
import com.akine.clinical.domain.exception.AccesoClinicoNoJustificadoException;
import com.akine.clinical.domain.exception.ActividadesDelCasoCompletasException;
import com.akine.clinical.domain.exception.CasoClinicoNotAccessibleException;
import com.akine.clinical.domain.exception.MetaDelCasoDuplicadaException;
import com.akine.clinical.spi.LadoDeLaMedida;
import com.akine.encounter.application.ActividadesDeSesionService;
import com.akine.encounter.application.SesionService;
import com.akine.encounter.application.SesionVersionView;
import com.akine.encounter.domain.ActividadEnmendada;
import com.akine.encounter.domain.Asistencia;
import com.akine.encounter.domain.CierreDeSesion;
import com.akine.encounter.domain.ContenidoDeSesion;
import com.akine.encounter.domain.Evolucion;
import com.akine.encounter.domain.exception.ActividadNoEsDelCasoDeLaSesionException;
import com.akine.encounter.domain.exception.SesionCerradaException;
import com.akine.encounter.support.EncounterFixtures;
import com.akine.encounter.support.EncounterFixtures.Miembro;
import com.akine.encounter.support.EncounterFixtures.Mundo;
import com.akine.organization.domain.exception.PermissionDeniedException;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Metas y actividades del caso (V95, V96) contra PostgreSQL real: el aislamiento entre centros, los
 * permisos, los topes que hace cumplir el motor y la foto de las actividades en cada version de la
 * sesion (cierre y enmienda).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("local")
@Import(TestcontainersConfiguration.class)
class SeguimientoDelCasoIT {

	@Autowired private MetaDelCasoService metas;
	@Autowired private ActividadDelCasoService actividades;
	@Autowired private ActividadesDeSesionService actividadesDeSesion;
	@Autowired private SesionService sesionService;
	@Autowired private JdbcTemplate jdbc;

	private EncounterFixtures fixtures;

	@BeforeEach
	void preparar() {
		fixtures = new EncounterFixtures(jdbc);
	}

	@Test
	@DisplayName("metas: una viva por medida y lado, se editan, se sacan y queda auditado")
	void metas_del_caso() {
		Mundo m = fixtures.crearMundo();
		long caso = fixtures.crearCaso(m, 1);
		fixtures.crearSesion(m); // relacion asistencial del profesional con el paciente

		MetaDelCasoView meta = metas.crear(clinico(m.actor()), m.consultorioId(), caso, m.medicionDefinicionId(),
				LadoDeLaMedida.DERECHA, new BigDecimal("120"), LocalDate.of(2027, 1, 15), null);
		assertThatThrownBy(() -> metas.crear(clinico(m.actor()), m.consultorioId(), caso, m.medicionDefinicionId(),
				LadoDeLaMedida.DERECHA, new BigDecimal("110"), null, null))
				.isInstanceOf(MetaDelCasoDuplicadaException.class);
		assertThatThrownBy(() -> metas.crear(clinico(m.actor()), m.consultorioId(), caso, m.medicionDefinicionId(),
				LadoDeLaMedida.IZQUIERDA, new BigDecimal("181"), null, null))
				.isInstanceOf(IllegalArgumentException.class);

		MetaDelCasoView editada = metas.editar(clinico(m.actor()), m.consultorioId(), caso, meta.id(),
				new BigDecimal("130"), null, meta.version(), null);
		assertThat(editada.valor()).isEqualByComparingTo("130");

		metas.sacar(clinico(m.actor()), m.consultorioId(), caso, meta.id(), null);
		assertThat(metas.listar(clinico(m.actor()), m.consultorioId(), caso, null)).isEmpty();
		// Sacada la meta, se puede volver a fijar una para la misma medida y lado.
		metas.crear(clinico(m.actor()), m.consultorioId(), caso, m.medicionDefinicionId(), LadoDeLaMedida.DERECHA,
				new BigDecimal("125"), null, null);

		assertThat(jdbc.queryForList("""
				SELECT event_type FROM audit_event WHERE organization_id = ? AND entity_type = 'MetaDelCaso'
				""", String.class, m.organizationId()))
				.contains("CASO_CLINICO_META_REGISTRADA", "CASO_CLINICO_META_EDITADA",
						"CASO_CLINICO_META_SACADA");
	}

	@Test
	@DisplayName("actividades: hasta 3 vivas, sacar libera lugar")
	void tope_de_actividades() {
		Mundo m = fixtures.crearMundo();
		long caso = fixtures.crearCaso(m, 1);
		fixtures.crearSesion(m); // relacion asistencial del profesional con el paciente
		ActividadDelCasoView primera = actividades.crear(clinico(m.actor()), m.consultorioId(), caso,
				"Subir escaleras", null);
		actividades.crear(clinico(m.actor()), m.consultorioId(), caso, "Correr", null);
		actividades.crear(clinico(m.actor()), m.consultorioId(), caso, "Agacharse", null);

		assertThatThrownBy(() -> actividades.crear(clinico(m.actor()), m.consultorioId(), caso, "Saltar", null))
				.isInstanceOf(ActividadesDelCasoCompletasException.class);

		actividades.sacar(clinico(m.actor()), m.consultorioId(), caso, primera.id(), null);
		assertThat(actividades.crear(clinico(m.actor()), m.consultorioId(), caso, "Saltar", null).orden())
				.isEqualTo(4);
		assertThat(actividades.listar(clinico(m.actor()), m.consultorioId(), caso, null))
				.extracting(ActividadDelCasoView::nombre)
				.containsExactly("Correr", "Agacharse", "Saltar");
	}

	@Test
	@DisplayName("otro centro ve el caso como inexistente; sin hc:write no se escribe; sin relacion pide motivo")
	void aislamiento_y_permisos() {
		Mundo m = fixtures.crearMundo();
		long caso = fixtures.crearCaso(m, 1);
		Mundo otro = fixtures.crearMundo();
		Miembro administrativo = fixtures.crearMiembro(m.organizationId(), m.consultorioId(),
				"ADMINISTRATIVO", "adm-" + m.sufijo());
		Miembro colega = fixtures.crearMiembro(m.organizationId(), m.consultorioId(), "PROFESIONAL",
				"colega-" + m.sufijo());

		assertThatThrownBy(() -> metas.listar(clinico(otro.actor()), otro.consultorioId(), caso, null))
				.isInstanceOf(CasoClinicoNotAccessibleException.class);
		assertThatThrownBy(() -> actividades.crear(clinico(otro.actor()), otro.consultorioId(), caso, "Correr",
				null)).isInstanceOf(CasoClinicoNotAccessibleException.class);
		// La sede de la ruta tiene que ser la del contexto.
		assertThatThrownBy(() -> metas.listar(clinico(m.actor()), otro.consultorioId(), caso, null))
				.isInstanceOf(CasoClinicoNotAccessibleException.class);

		assertThatThrownBy(() -> actividades.crear(clinico(administrativo.actor()), m.consultorioId(), caso,
				"Correr", "Necesito cargarla")).isInstanceOf(PermissionDeniedException.class);
		assertThatThrownBy(() -> actividades.crear(clinico(colega.actor()), m.consultorioId(), caso, "Correr",
				null)).isInstanceOf(AccesoClinicoNoJustificadoException.class);
	}

	@Test
	@DisplayName("los valores de la sesion se fotografian al cerrar y la enmienda los corrige en una version nueva")
	void la_version_copia_las_actividades() {
		Mundo m = fixtures.crearMundo();
		long caso = fixtures.crearCaso(m, 1);
		long sesion = fixtures.crearSesion(m);
		jdbc.update("UPDATE sesion SET caso_id = ? WHERE id = ?", caso, sesion);
		long subir = actividades.crear(clinico(m.actor()), m.consultorioId(), caso, "Subir escaleras", null).id();
		long correr = actividades.crear(clinico(m.actor()), m.consultorioId(), caso, "Correr", null).id();

		actividadesDeSesion.registrar(m.actor(), m.consultorioId(), sesion,
				List.of(new ActividadEnmendada(subir, 4), new ActividadEnmendada(correr, 7)));
		// PUT de reemplazo: lo que no viene se borra.
		actividadesDeSesion.registrar(m.actor(), m.consultorioId(), sesion,
				List.of(new ActividadEnmendada(subir, 5)));
		assertThat(actividadesDeSesion.listar(m.actor(), m.consultorioId(), sesion))
				.singleElement().satisfies(valor -> assertThat(valor.valor()).isEqualTo(5));

		// Una actividad de otro caso no entra.
		long otroCaso = fixtures.crearCaso(m, 2);
		long ajena = actividades.crear(clinico(m.actor()), m.consultorioId(), otroCaso, "Nadar", null).id();
		assertThatThrownBy(() -> actividadesDeSesion.registrar(m.actor(), m.consultorioId(), sesion,
				List.of(new ActividadEnmendada(ajena, 3))))
				.isInstanceOf(ActividadNoEsDelCasoDeLaSesionException.class);

		sesionService.cerrar(m.actor(), m.consultorioId(), sesion,
				new CierreDeSesion(Asistencia.PRESENTE, "Terapia manual", null, null, null, null),
				version(m, sesion));
		assertThatThrownBy(() -> actividadesDeSesion.registrar(m.actor(), m.consultorioId(), sesion,
				List.of(new ActividadEnmendada(subir, 6))))
				.isInstanceOf(SesionCerradaException.class);

		sesionService.enmendar(m.actor(), m.consultorioId(), sesion, contenido(), null, null,
				List.of(new ActividadEnmendada(subir, 6), new ActividadEnmendada(correr, 2)),
				"Se habia cargado mal la escala", version(m, sesion));

		List<SesionVersionView> versiones = sesionService.versiones(m.actor(), m.consultorioId(), sesion);
		assertThat(versiones).hasSize(2);
		assertThat(versiones.get(0).actividades()).singleElement().satisfies(foto -> {
			assertThat(foto.nombre()).isEqualTo("Subir escaleras");
			assertThat(foto.valor()).isEqualTo(5);
		});
		assertThat(versiones.get(1).actividades())
				.extracting(SesionVersionView.ActividadEnVersion::valor).containsExactlyInAnyOrder(6, 2);
		assertThat(jdbc.queryForObject("""
				SELECT COUNT(*) FROM sesion_version_actividad WHERE organization_id = ?
				""", Integer.class, m.organizationId())).isEqualTo(3);

		// La serie del caso sale de las sesiones cerradas.
		assertThat(actividadesDeSesion.serieDelCaso(m.organizationId(), caso)).hasSize(2);
	}

	private static OperatingActor clinico(com.akine.encounter.application.OperatingActor actor) {
		return new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.contextOrganizationId(),
				actor.consultorioId());
	}

	private long version(Mundo m, long sesionId) {
		return sesionService.ver(m.actor(), m.consultorioId(), sesionId).version();
	}

	private static ContenidoDeSesion contenido() {
		return new ContenidoDeSesion(null, null, null, null, Evolucion.IGUAL, null, null,
				"Terapia manual", null, null, null, null);
	}
}
