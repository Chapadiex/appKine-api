package com.akine.encounter.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.akine.clinical.spi.AccesoClinicoDirectory;
import com.akine.clinical.spi.CasoDeLaHistoriaSnapshot;
import com.akine.clinical.spi.CasoDetalleSnapshot;
import com.akine.clinical.spi.CasoDirectory;
import com.akine.clinical.spi.HistoriaClinicaDirectory;
import com.akine.clinical.spi.HistoriaClinicaSnapshot;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.UmbralesDeEvolucion;
import com.akine.encounter.domain.exception.CasoNoAsignableException;
import com.akine.encounter.domain.port.SesionMedicionRepositoryPort;
import com.akine.encounter.domain.port.SesionRepositoryPort;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * La comparacion de episodios solo alinea casos de la sede activa, igual que el resumen: un caso de
 * otra sede de la misma historia responde como inexistente, sin pasar por la puerta clinica.
 */
class EvolucionDelPacienteServiceTest {

	private static final long ORGANIZACION = 7L;
	private static final long SEDE = 3L;
	private static final long OTRA_SEDE = 4L;
	private static final long HISTORIA = 12L;
	private static final OperatingActor ACTOR = new OperatingActor(1L, false, ORGANIZACION, SEDE);

	private final CasoDirectory casos = mock(CasoDirectory.class);
	private final AccesoClinicoDirectory acceso = mock(AccesoClinicoDirectory.class);
	private final SesionRepositoryPort sesiones = mock(SesionRepositoryPort.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private EvolucionDelPacienteService service;

	@BeforeEach
	void setUp() {
		ConsultorioDirectory consultorios = mock(ConsultorioDirectory.class);
		HistoriaClinicaDirectory historias = mock(HistoriaClinicaDirectory.class);
		given(consultorios.find(ORGANIZACION, SEDE))
				.willReturn(Optional.of(new ConsultorioSnapshot(SEDE, ORGANIZACION, "Sede", "UTC", true)));
		given(historias.findPorId(ORGANIZACION, HISTORIA))
				.willReturn(Optional.of(new HistoriaClinicaSnapshot(HISTORIA, ORGANIZACION, 99L, Instant.EPOCH,
						true, 0L)));
		given(casos.detalle(ORGANIZACION, 41L))
				.willReturn(Optional.of(new CasoDetalleSnapshot(41L, HISTORIA, 2, "ACTIVO", "Gonalgia", null)));
		given(casos.detalle(ORGANIZACION, 42L))
				.willReturn(Optional.of(new CasoDetalleSnapshot(42L, HISTORIA, 1, "CERRADO", "Gonalgia", null)));
		service = new EvolucionDelPacienteService(
				new ConfiguracionDeEvolucion(false, UmbralesDeEvolucion.porDefecto(), true),
				acceso, consultorios, historias, casos, sesiones, mock(SesionMedicionRepositoryPort.class),
				mock(ProfesionalesDeLaEvolucion.class), auditTrail, Clock.systemUTC());
	}

	@Test
	void elOtroCasoDeOtraSedeRespondeComoInexistente() {
		given(casos.deLaHistoria(ORGANIZACION, HISTORIA)).willReturn(List.of(caso(41L, SEDE), caso(42L, OTRA_SEDE)));

		assertThatThrownBy(() -> service.comparar(ACTOR, SEDE, 41L, 42L, "Interconsulta"))
				.isInstanceOf(CasoNoAsignableException.class);
		verifyNoInteractions(acceso, sesiones, auditTrail);
	}

	@Test
	void elCasoPedidoDeOtraSedeRespondeComoInexistente() {
		given(casos.deLaHistoria(ORGANIZACION, HISTORIA)).willReturn(List.of(caso(41L, OTRA_SEDE), caso(42L, SEDE)));

		assertThatThrownBy(() -> service.comparar(ACTOR, SEDE, 41L, 42L, "Interconsulta"))
				.isInstanceOf(CasoNoAsignableException.class);
		verifyNoInteractions(acceso, sesiones, auditTrail);
	}

	private static CasoDeLaHistoriaSnapshot caso(long id, long consultorioId) {
		return new CasoDeLaHistoriaSnapshot(id, (int) id, "ACTIVO", "Gonalgia", Instant.EPOCH, null, null,
				consultorioId);
	}
}
