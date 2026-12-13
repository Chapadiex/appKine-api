package com.akine.encounter.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.akine.clinical.spi.AccesoClinicoDirectory;
import com.akine.clinical.spi.AccesoClinicoConcedido;
import com.akine.clinical.spi.CasoDetalleSnapshot;
import com.akine.clinical.spi.HistoriaClinicaSnapshot;
import com.akine.encounter.domain.evolucion.DatosDelCaso;
import com.akine.encounter.domain.evolucion.ReglasDeEvolucion;
import com.akine.platform.spi.audit.AuditEntry;
import org.mockito.ArgumentCaptor;
import com.akine.encounter.domain.evolucion.UmbralesDeEvolucion;
import com.akine.encounter.domain.port.SesionRepositoryPort;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** D1: con la funcion de IA del centro apagada responde igual, sin alertas. */
class EvolucionDelCasoServiceTest {

	@Test
	void conLaFuncionDelCentroApagadaRespondeSinAlertas() {
		AnalizadorDelCaso analizador = mock(AnalizadorDelCaso.class);
		AccesoClinicoDirectory acceso = mock(AccesoClinicoDirectory.class);
		AuditTrail auditTrail = mock(AuditTrail.class);
		given(analizador.analizar(7L, 3L, 41L)).willReturn(calculo());
		given(acceso.exigirLectura(any(), eq(99L), eq(null), anyString()))
				.willReturn(new AccesoClinicoConcedido(true, null, false));
		EvolucionDelCasoService service = new EvolucionDelCasoService(
				acceso, analizador, mock(SesionRepositoryPort.class), auditTrail, (org, f) -> false,
				Clock.systemUTC());

		EvolucionDelCasoView vista = service.analizar(new OperatingActor(1L, false, 7L, 3L), 3L, 41L, null);

		assertThat(vista.alertasDisponibles()).isFalse();
		assertThat(vista.hallazgos()).isEmpty();
		assertThat(vista.analisis().hallazgos()).isNotEmpty();
		ArgumentCaptor<AuditEntry> auditoria = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(auditoria.capture());
		assertThat(auditoria.getValue().eventType()).isEqualTo("EVOLUCION_DEL_CASO_ANALIZADA");
	}

	private static CasoAnalizado calculo() {
		LocalDate hoy = LocalDate.of(2026, 12, 10);
		DatosDelCaso datos = new DatosDelCaso(true, List.of(), List.of(), null, Map.of());
		return new CasoAnalizado(null,
				new CasoDetalleSnapshot(41L, 12L, 1, "ACTIVO", "Gonalgia", null),
				new HistoriaClinicaSnapshot(12L, 7L, 99L, Instant.EPOCH, true, 0L),
				List.of(), false, Optional.empty(), datos,
				ReglasDeEvolucion.analizar(datos, UmbralesDeEvolucion.porDefecto(), hoy),
				List.of(), ZoneOffset.UTC, hoy);
	}
}
