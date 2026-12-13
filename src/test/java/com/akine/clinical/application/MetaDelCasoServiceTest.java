package com.akine.clinical.application;

import com.akine.clinical.domain.ActividadDelCaso;
import com.akine.clinical.domain.CasoClinico;
import com.akine.clinical.domain.MetaDelCaso;
import com.akine.clinical.domain.exception.ActividadDelCasoDuplicadaException;
import com.akine.clinical.domain.exception.ActividadesDelCasoCompletasException;
import com.akine.clinical.domain.exception.CasoClinicoCerradoException;
import com.akine.clinical.domain.exception.MedidaDeLaMetaInactivaException;
import com.akine.clinical.domain.exception.MedidaDeLaMetaNoAccesibleException;
import com.akine.clinical.domain.exception.MetaDelCasoDuplicadaException;
import com.akine.clinical.domain.port.SeguimientoDelCasoPorts.ActividadDelCasoRepositoryPort;
import com.akine.clinical.domain.port.SeguimientoDelCasoPorts.MetaDelCasoRepositoryPort;
import com.akine.clinical.spi.LadoDeLaMedida;
import com.akine.organization.spi.PermissionDecision;
import com.akine.resource.spi.MedicionDefinicionSnapshot;
import com.akine.resource.spi.MedicionDirectory;
import com.akine.resource.spi.MedicionTipo;
import com.akine.resource.spi.SentidoDeMejora;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Reglas de las metas y actividades del caso en sus servicios (V95, V96), con puertos simulados. */
@DisplayName("Servicios de metas y actividades del caso")
class MetaDelCasoServiceTest {

	private static final long ORG = 1L;
	private static final long SEDE = 7L;
	private static final long CASO = 41L;
	private static final OperatingActor ACTOR = new OperatingActor(11L, false, ORG, SEDE);

	private final AccesoAlCaso acceso = mock(AccesoAlCaso.class);
	private final MetaDelCasoRepositoryPort metas = mock(MetaDelCasoRepositoryPort.class);
	private final ActividadDelCasoRepositoryPort actividades = mock(ActividadDelCasoRepositoryPort.class);
	private final MedicionDirectory medidas = mock(MedicionDirectory.class);
	private final MetaDelCasoService metaService = new MetaDelCasoService(acceso, metas, medidas);
	private final ActividadDelCasoService actividadService =
			new ActividadDelCasoService(acceso, actividades);

	private CasoClinico caso;

	@BeforeEach
	void preparar() {
		caso = new CasoClinico(ORG, 88L, 1, 4L, SEDE, "Gonalgia", null, Instant.EPOCH, 11L);
		given(acceso.exigir(eq(ACTOR), eq(SEDE), eq(CASO), anyString(), any(), anyString()))
				.willAnswer(invocacion -> new AccesoAlCaso.CasoAutorizado(caso, new AccesoClinico(
						PermissionDecision.concedida("CONSULTORIO", false), true, null)));
		given(metas.saveAndFlush(any())).willAnswer(invocacion -> conId(invocacion.getArgument(0)));
		given(actividades.saveAndFlush(any())).willAnswer(invocacion -> conId(invocacion.getArgument(0)));
		given(medidas.find(ORG, 12L)).willReturn(Optional.of(medida(12L, MedicionTipo.NUMERICO, true)));
	}

	@Test
	@DisplayName("Registra la meta; sin lado queda NO_APLICA y se audita")
	void registraLaMeta() {
		MetaDelCasoView vista = metaService.crear(ACTOR, SEDE, CASO, 12L, null, new BigDecimal("120"),
				null, null);

		assertThat(vista.lateralidad()).isEqualTo(LadoDeLaMedida.NO_APLICA);
		assertThat(vista.definicionNombre()).isEqualTo("Flexión de rodilla");
		verify(acceso).bloquear(caso);
		verify(acceso).auditar(eq(ACTOR), any(), eq(AuditEvents.CASO_META_REGISTRADA), any(), any(),
				any(), anyString(), any());
	}

	@Test
	@DisplayName("Una meta viva por medida y lado: la segunda es duplicada; otro lado no")
	void unaMetaViva() {
		MetaDelCaso existente = conId(new MetaDelCaso(ORG, CASO, 12L, LadoDeLaMedida.DERECHA,
				new BigDecimal("100"), null, 11L));
		given(metas.vivasDelCaso(ORG, CASO)).willReturn(List.of(existente));

		assertThatThrownBy(() -> metaService.crear(ACTOR, SEDE, CASO, 12L, LadoDeLaMedida.DERECHA,
				new BigDecimal("120"), null, null))
				.isInstanceOf(MetaDelCasoDuplicadaException.class);

		assertThat(metaService.crear(ACTOR, SEDE, CASO, 12L, LadoDeLaMedida.IZQUIERDA,
				new BigDecimal("120"), null, null).lateralidad()).isEqualTo(LadoDeLaMedida.IZQUIERDA);
	}

	@Test
	@DisplayName("El valor tiene que caer en el rango de la medida, que tiene que ser numerica y vigente")
	void medidaYRango() {
		assertThatThrownBy(() -> metaService.crear(ACTOR, SEDE, CASO, 12L, null,
				new BigDecimal("161"), null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("fuera del rango");

		given(medidas.find(ORG, 13L)).willReturn(Optional.of(medida(13L, MedicionTipo.BOOLEANO, true)));
		assertThatThrownBy(() -> metaService.crear(ACTOR, SEDE, CASO, 13L, null, BigDecimal.ONE,
				null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("numerica");

		given(medidas.find(ORG, 14L)).willReturn(Optional.of(medida(14L, MedicionTipo.NUMERICO, false)));
		assertThatThrownBy(() -> metaService.crear(ACTOR, SEDE, CASO, 14L, null, BigDecimal.ONE,
				null, null))
				.isInstanceOf(MedidaDeLaMetaInactivaException.class);

		assertThatThrownBy(() -> metaService.crear(ACTOR, SEDE, CASO, 99L, null, BigDecimal.ONE,
				null, null))
				.isInstanceOf(MedidaDeLaMetaNoAccesibleException.class);
		verify(metas, never()).saveAndFlush(any());
	}

	@Test
	@DisplayName("Con el caso cerrado no se escriben metas ni actividades")
	void casoCerrado() {
		caso.cerrar("Alta", Instant.EPOCH, 11L);

		assertThatThrownBy(() -> metaService.crear(ACTOR, SEDE, CASO, 12L, null, BigDecimal.TEN,
				null, null))
				.isInstanceOf(CasoClinicoCerradoException.class);
		assertThatThrownBy(() -> actividadService.crear(ACTOR, SEDE, CASO, "Correr", null))
				.isInstanceOf(CasoClinicoCerradoException.class);
	}

	@Test
	@DisplayName("Hasta 3 actividades y sin nombres repetidos (sin mirar mayusculas ni tildes)")
	void actividades() {
		List<ActividadDelCaso> vivas = new ArrayList<>();
		given(actividades.vivasDelCaso(ORG, CASO)).willReturn(vivas);

		vivas.add(conId(ActividadDelCaso.nueva(ORG, CASO, "Subir escaleras", 11L, vivas)));
		assertThatThrownBy(() -> actividadService.crear(ACTOR, SEDE, CASO, "subir ESCALERAS", null))
				.isInstanceOf(ActividadDelCasoDuplicadaException.class);

		vivas.add(conId(ActividadDelCaso.nueva(ORG, CASO, "Correr", 11L, vivas)));
		assertThat(actividadService.crear(ACTOR, SEDE, CASO, "Agacharse", null).orden()).isEqualTo(3);

		vivas.add(conId(ActividadDelCaso.nueva(ORG, CASO, "Agacharse", 11L, vivas)));
		assertThatThrownBy(() -> actividadService.crear(ACTOR, SEDE, CASO, "Saltar", null))
				.isInstanceOf(ActividadesDelCasoCompletasException.class);
		verify(acceso, org.mockito.Mockito.atLeastOnce()).bloquear(caso);
	}

	private static long siguienteId = 100;

	private static <T> T conId(T entidad) {
		if (ReflectionTestUtils.getField(entidad, "id") == null) {
			ReflectionTestUtils.setField(entidad, "id", siguienteId++);
		}
		return entidad;
	}

	private static MedicionDefinicionSnapshot medida(long id, MedicionTipo tipo, boolean activa) {
		boolean numerica = tipo.esNumerico();
		return new MedicionDefinicionSnapshot(id, null, "GONIO_RODILLA_FLEX", "Flexión de rodilla",
				tipo, numerica ? "°" : null, numerica ? BigDecimal.ZERO : null,
				numerica ? new BigDecimal("160") : null, activa, 0L,
				numerica ? SentidoDeMejora.SUBE : null);
	}
}
