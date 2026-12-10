package com.akine.encounter.application;

import com.akine.clinical.spi.AdjuntosDeLaHistoria;
import com.akine.clinical.spi.AutorizacionesDelCaso;
import com.akine.clinical.spi.CasoDelEquipoSnapshot;
import com.akine.clinical.spi.CasoDirectory;
import com.akine.clinical.spi.HistoriaClinicaDirectory;
import com.akine.clinical.spi.PlanVigenteDirectory;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.CasoEnSeguimiento;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.Seguimiento;
import com.akine.encounter.domain.ProximaConducta;
import com.akine.encounter.domain.Sesion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento.Marca;
import com.akine.encounter.domain.evolucion.UmbralesDeEvolucion;
import com.akine.encounter.domain.exception.EvolucionDeshabilitadaException;
import com.akine.encounter.domain.port.SesionMedicionRepositoryPort;
import com.akine.encounter.domain.port.SesionRepositoryPort;
import com.akine.encounter.domain.port.TratamientoRepositoryPorts.TratamientoRepositoryPort;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.ConsultorioMembershipSnapshot;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.person.spi.AutorizacionDirectory;
import com.akine.person.spi.AutorizacionSnapshot;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.resource.spi.MedicionDirectory;
import com.akine.scheduling.spi.TurnosDelCasoDirectory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * El seguimiento lee agrupado: las consultas que crecen con los casos son fijas, y por caso quedan
 * solo el plan y las autorizaciones (lo acota {@link #las_consultas_no_crecen_con_las_sesiones}).
 */
class SeguimientoDeMisPacientesServiceTest {

	private static final long ORG = 7L;
	private static final long SEDE = 3L;
	private static final long CUENTA = 11L;
	private static final long MIA = 500L;
	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Cordoba");
	private static final Instant AHORA = Instant.parse("2026-12-10T15:00:00Z");
	private static final LocalDate HOY = LocalDate.of(2026, 12, 10);
	private static final OperatingActor ACTOR = new OperatingActor(CUENTA, false, ORG, SEDE);

	private final PermissionGuard permisos = mock(PermissionGuard.class);
	private final ConsultorioDirectory consultorios = mock(ConsultorioDirectory.class);
	private final ConsultorioMembershipDirectory memberships = mock(ConsultorioMembershipDirectory.class);
	private final CasoDirectory casos = mock(CasoDirectory.class);
	private final HistoriaClinicaDirectory historias = mock(HistoriaClinicaDirectory.class);
	private final PacienteDirectory pacientes = mock(PacienteDirectory.class);
	private final PlanVigenteDirectory planes = mock(PlanVigenteDirectory.class);
	private final TurnosDelCasoDirectory turnos = mock(TurnosDelCasoDirectory.class);
	private final SesionRepositoryPort sesiones = mock(SesionRepositoryPort.class);
	private final SesionMedicionRepositoryPort mediciones = mock(SesionMedicionRepositoryPort.class);
	private final TratamientoRepositoryPort tratamientos = mock(TratamientoRepositoryPort.class);
	private final MedicionDirectory definiciones = mock(MedicionDirectory.class);
	private final AutorizacionesDelCaso autorizacionesDelCaso = mock(AutorizacionesDelCaso.class);
	private final AutorizacionDirectory autorizaciones = mock(AutorizacionDirectory.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private final Map<Long, List<Sesion>> sesionesPorCaso = new HashMap<>();

	private SeguimientoDeMisPacientesService servicio(boolean pestana) {
		ConfiguracionDeEvolucion configuracion =
				new ConfiguracionDeEvolucion(false, UmbralesDeEvolucion.porDefecto(), pestana);
		Clock reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
		AnalizadorDelCaso analizador = new AnalizadorDelCaso(configuracion, consultorios, casos, historias, planes,
				turnos, sesiones, mediciones, tratamientos, definiciones, reloj);
		LectorDelCaso lector = new LectorDelCaso(configuracion, mock(ProfesionalesDeLaEvolucion.class), planes,
				autorizacionesDelCaso, autorizaciones, mock(AdjuntosDeLaHistoria.class),
				mock(com.akine.person.spi.DatosDeLiquidacionDirectory.class),
				mock(com.akine.clinical.spi.MetasDelCasoDirectory.class),
				mock(com.akine.clinical.spi.ActividadesDelCasoDirectory.class),
				mock(com.akine.encounter.domain.port.SesionActividadRepositoryPort.class));
		return new SeguimientoDeMisPacientesService(configuracion, permisos, consultorios, memberships, casos,
				historias, pacientes, planes, turnos, sesiones, analizador, lector, auditTrail, reloj);
	}

	private void sede() {
		when(consultorios.find(ORG, SEDE)).thenReturn(Optional.of(new ConsultorioSnapshot(SEDE, ORG, "Centro",
				ZONA.getId(), true, true, null, null, null)));
		when(memberships.findTodasDeLaCuenta(ORG, CUENTA)).thenReturn(List.of(
				new ConsultorioMembershipSnapshot(MIA, CUENTA, ORG, SEDE, "PROFESIONAL", "ACTIVA", Instant.EPOCH, null,
						true, true),
				new ConsultorioMembershipSnapshot(900L, CUENTA, ORG, 99L, "PROFESIONAL", "ACTIVA", Instant.EPOCH,
						null, true, true)));
		when(sesiones.findCerradasDeCasos(eq(ORG), anyCollection(), anyInt())).thenAnswer(inv -> {
			List<Sesion> todas = new ArrayList<>();
			for (Object id : (Collection<?>) inv.getArgument(1)) {
				todas.addAll(sesionesPorCaso.getOrDefault((Long) id, List.of()).reversed());
			}
			return todas;
		});
		when(planes.delCaso(eq(ORG), anyLong())).thenReturn(Optional.empty());
		when(autorizacionesDelCaso.delCaso(eq(ORG), anyLong())).thenReturn(Set.of());
	}

	/** Casos del equipo, cada uno de la historia 1000 + id y la persona 2000 + id. */
	private void casosDelEquipo(long... ids) {
		List<CasoDelEquipoSnapshot> lista = LongStream.of(ids)
				.mapToObj(id -> new CasoDelEquipoSnapshot(id, 1000 + id, (int) id, AHORA.minusSeconds(86_400L * 60)))
				.toList();
		when(casos.activosDelEquipo(eq(ORG), eq(SEDE), any(), anyInt())).thenReturn(lista);
		Map<Long, Long> personas = new HashMap<>();
		Map<Long, PacienteSnapshot> padron = new HashMap<>();
		for (long id : ids) {
			personas.put(1000 + id, 2000 + id);
			padron.put(2000 + id, new PacienteSnapshot(2000 + id, ORG, "Paciente" + id, "Ana", "DNI", "1", null,
					true, true, null, null));
		}
		when(historias.personasDe(eq(ORG), any())).thenReturn(personas);
		when(pacientes.findAll(eq(ORG), any())).thenReturn(padron);
	}

	/** Una sesion cerrada presente del caso, hace {@code dias}, con ese dolor. */
	private void sesion(long casoId, int dias, Integer dolor, ProximaConducta conducta) {
		Sesion sesion = mock(Sesion.class);
		long id = casoId * 1000 + sesionesPorCaso.getOrDefault(casoId, List.of()).size();
		when(sesion.getId()).thenReturn(id);
		when(sesion.getCasoId()).thenReturn(casoId);
		when(sesion.getCerradaEn()).thenReturn(AHORA.minusSeconds(86_400L * dias));
		when(sesion.getDolorEva()).thenReturn(dolor);
		when(sesion.getProximaConducta()).thenReturn(conducta);
		when(sesion.getProfesionalMembershipId()).thenReturn(MIA);
		when(sesion.getTurnoId()).thenReturn(null);
		when(sesion.getNumeroEnCaso()).thenReturn(sesionesPorCaso.getOrDefault(casoId, List.of()).size() + 1);
		sesionesPorCaso.computeIfAbsent(casoId, k -> new ArrayList<>()).add(sesion);
	}

	private static CasoEnSeguimiento caso(Seguimiento seguimiento, long id) {
		return seguimiento.casos().stream().filter(c -> c.casoId() == id).findFirst().orElseThrow();
	}

	@Test
	void con_la_pestana_apagada_no_toca_nada() {
		assertThatThrownBy(() -> servicio(false).seguimiento(ACTOR, SEDE))
				.isInstanceOf(EvolucionDeshabilitadaException.class);
		verifyNoInteractions(permisos, casos, sesiones, auditTrail);
	}

	@Test
	void sin_hc_read_no_lee_ni_audita() {
		when(permisos.requirePermission(any())).thenThrow(new AccessDeniedException("sin permiso"));

		assertThatThrownBy(() -> servicio(true).seguimiento(ACTOR, SEDE)).isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(casos, sesiones, auditTrail);
	}

	@Test
	void exige_hc_read_en_la_sede_y_mira_solo_mis_memberships_de_la_sede() {
		sede();
		casosDelEquipo();

		Seguimiento seguimiento = servicio(true).seguimiento(ACTOR, SEDE);

		ArgumentCaptor<PermissionQuery> consulta = ArgumentCaptor.forClass(PermissionQuery.class);
		verify(permisos).requirePermission(consulta.capture());
		assertThat(consulta.getValue().permissionCode()).isEqualTo("hc:read");
		assertThat(consulta.getValue().consultorioId()).isEqualTo(SEDE);
		verify(casos).activosDelEquipo(ORG, SEDE, List.of(MIA), SeguimientoDeMisPacientesService.TOPE_DE_CASOS + 1);
		assertThat(seguimiento.casos()).isEmpty();
		verify(sesiones, never()).findCerradasDeCasos(anyLong(), anyCollection(), anyInt());
	}

	@Test
	void marca_cada_caso_con_lo_que_le_pasa_y_audita_sin_texto_clinico() {
		sede();
		casosDelEquipo(1, 2, 3, 4, 5);
		// 1: dolor igual en cuatro sesiones.
		for (int dias : new int[] {20, 15, 10, 5}) {
			sesion(1, dias, 6, ProximaConducta.CONTINUA);
		}
		// 2: la ultima sesion presente fue hace 20 dias.
		sesion(2, 20, null, ProximaConducta.CONTINUA);
		// 3: quedo para reevaluar.
		sesion(3, 2, null, ProximaConducta.REEVALUA);
		// 4: le quedan 2 autorizadas.
		sesion(4, 2, null, ProximaConducta.CONTINUA);
		when(autorizacionesDelCaso.delCaso(ORG, 4L)).thenReturn(Set.of(77L));
		when(autorizaciones.find(ORG, 2004L, 77L, HOY)).thenReturn(Optional.of(new AutorizacionSnapshot(77L, ORG,
				2004L, 1L, 1L, "A-1", 10, 8, 2, null, null, HOY, true, null)));
		// 5: viene bien.
		sesion(5, 1, null, ProximaConducta.CONTINUA);

		Seguimiento seguimiento = servicio(true).seguimiento(ACTOR, SEDE);

		assertThat(seguimiento.hoy()).isEqualTo(HOY);
		assertThat(seguimiento.recortado()).isFalse();
		assertThat(caso(seguimiento, 1).marcas()).contains(Marca.SIN_MEJORA_DE_DOLOR)
				.doesNotContain(Marca.SIN_SESIONES_14_DIAS);
		assertThat(caso(seguimiento, 2).marcas()).contains(Marca.SIN_SESIONES_14_DIAS);
		assertThat(caso(seguimiento, 3).marcas()).contains(Marca.REEVALUACION_PENDIENTE);
		assertThat(caso(seguimiento, 4).marcas()).contains(Marca.AUTORIZACIONES_POR_AGOTARSE);
		assertThat(caso(seguimiento, 5).marcas()).doesNotContain(Marca.SIN_MEJORA_DE_DOLOR,
				Marca.SIN_SESIONES_14_DIAS, Marca.REEVALUACION_PENDIENTE, Marca.AUTORIZACIONES_POR_AGOTARSE);
		assertThat(caso(seguimiento, 4).personaId()).isEqualTo(2004L);
		assertThat(caso(seguimiento, 4).persona()).isEqualTo("Paciente4, Ana");

		ArgumentCaptor<AuditEntry> auditoria = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(auditoria.capture());
		assertThat(auditoria.getValue().eventType()).isEqualTo("SEGUIMIENTO_DE_PACIENTES_CONSULTADO");
		assertThat(auditoria.getValue().consultorioId()).isEqualTo(SEDE);
		assertThat(auditoria.getValue().details()).containsEntry("casos", "5").containsKey("marcados");
	}

	@Test
	void las_consultas_no_crecen_con_las_sesiones() {
		sede();
		long[] ids = LongStream.rangeClosed(1, SeguimientoDeMisPacientesService.TOPE_DE_CASOS).toArray();
		casosDelEquipo(ids);
		for (long id : ids) {
			for (int dias = 30; dias > 0; dias -= 3) {
				sesion(id, dias, 5, ProximaConducta.CONTINUA);
			}
		}

		Seguimiento seguimiento = servicio(true).seguimiento(ACTOR, SEDE);

		assertThat(seguimiento.casos()).hasSize(SeguimientoDeMisPacientesService.TOPE_DE_CASOS);
		// Agrupadas: una vez cada una, sean 1 o 60 casos.
		verify(casos, times(1)).activosDelEquipo(anyLong(), anyLong(), any(), anyInt());
		verify(sesiones, times(1)).findCerradasDeCasos(anyLong(), anyCollection(), anyInt());
		verify(mediciones, times(1)).listarDeSesiones(anyLong(), any());
		verify(definiciones, times(1)).findTodas(anyLong(), any());
		verify(turnos, times(1)).deCasos(anyLong(), anyCollection());
		verify(historias, times(1)).personasDe(anyLong(), any());
		verify(pacientes, times(1)).findAll(anyLong(), any());
		// Ni un analisis por caso: nada de las lecturas de un solo caso.
		verify(sesiones, never()).findCerradasDelCaso(anyLong(), anyLong(), anyInt());
		verify(turnos, never()).delCaso(anyLong(), anyLong());
		verifyNoInteractions(tratamientos);
		// Por caso: el plan y las autorizaciones, que reusan el avance del plan y el saldo de M17.
		verify(planes, times(ids.length)).delCaso(eq(ORG), anyLong());
		verify(autorizacionesDelCaso, times(ids.length)).delCaso(eq(ORG), anyLong());
		verify(planes, never()).versionesDelCaso(anyLong(), anyLong());
	}

	@Test
	void con_mas_de_60_casos_avisa_el_recorte() {
		sede();
		casosDelEquipo(LongStream.rangeClosed(1, SeguimientoDeMisPacientesService.TOPE_DE_CASOS + 1).toArray());

		Seguimiento seguimiento = servicio(true).seguimiento(ACTOR, SEDE);

		assertThat(seguimiento.recortado()).isTrue();
		assertThat(seguimiento.casos()).hasSize(SeguimientoDeMisPacientesService.TOPE_DE_CASOS);
	}
}
