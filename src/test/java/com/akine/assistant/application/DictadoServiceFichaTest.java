package com.akine.assistant.application;

import com.akine.assistant.domain.DictadoAjustes;
import com.akine.assistant.domain.exception.DictadoDeshabilitadoException;
import com.akine.assistant.domain.exception.DictadoInvalidoException;
import com.akine.assistant.domain.exception.DictadoNoDisponibleException;
import com.akine.assistant.domain.port.Transcriptor;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.FuncionesIaDelCentro;
import com.akine.organization.spi.PermissionGuard;
import com.akine.platform.infrastructure.modelo.ModeloDeLenguajeDePrueba;
import com.akine.platform.spi.modelo.ModeloSinServicioException;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Las puertas de {@code proponerFicha}: las mismas que las de la evaluacion, sin servidor ni base. */
class DictadoServiceFichaTest {

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(1L, false, 7L, 3L, "KINESIOLOGO");

	private final PermissionGuard permisos = mock(PermissionGuard.class);
	private final ConsultorioDirectory sedes = mock(ConsultorioDirectory.class);
	private final FuncionesIaDelCentro funcionesIa = mock(FuncionesIaDelCentro.class);

	private DictadoService servicio(boolean habilitado, RepartidorDeFicha repartidorDeFicha) {
		when(funcionesIa.consentimientoVigente(anyLong())).thenReturn(true);
		when(sedes.find(anyLong(), anyLong())).thenReturn(Optional.of(mock(ConsultorioSnapshot.class)));
		return new DictadoService(new DictadoAjustes(habilitado, Duration.ofSeconds(5), 1024), permisos, sedes,
				mock(Transcriptor.class),
				new RepartidorDeEvaluacion(organizacion -> null, "prompt", Duration.ofSeconds(1)), funcionesIa,
				repartidorDeFicha);
	}

	private static RepartidorDeFicha conModelo(String json) {
		return new RepartidorDeFicha(organizacion -> new ModeloDeLenguajeDePrueba(json), "prompt", Duration.ofSeconds(1));
	}

	@Test
	void propone_la_ficha_con_el_modelo() {
		DictadoService servicio = servicio(true, conModelo(
				"{\"items\":[{\"campo\":\"CONDICION\",\"valor\":\"DIABETES\",\"cita\":\"tiene diabetes\"}]}"));

		PropuestaDeFicha p = servicio.proponerFicha(ACTOR, 3L, "  Tiene diabetes.  ");

		assertThat(p.items()).singleElement().satisfies(i -> assertThat(i.valor()).isEqualTo("DIABETES"));
	}

	@Test
	void con_el_interruptor_apagado_es_409() {
		DictadoService servicio = servicio(false, conModelo("{}"));

		assertThatThrownBy(() -> servicio.proponerFicha(ACTOR, 3L, "Tiene diabetes"))
				.isInstanceOf(DictadoDeshabilitadoException.class);
	}

	@Test
	void sin_consentimiento_de_ia_es_409() {
		DictadoService servicio = servicio(true, conModelo("{}"));
		when(funcionesIa.consentimientoVigente(anyLong())).thenReturn(false);

		assertThatThrownBy(() -> servicio.proponerFicha(ACTOR, 3L, "Tiene diabetes"))
				.isInstanceOf(DictadoDeshabilitadoException.class);
	}

	@Test
	void sin_dictado_use_es_403() {
		DictadoService servicio = servicio(true, conModelo("{}"));
		doThrow(new AccessDeniedException("sin permiso")).when(permisos).requirePermission(any());

		assertThatThrownBy(() -> servicio.proponerFicha(ACTOR, 3L, "Tiene diabetes"))
				.isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void sin_modelo_es_503() {
		DictadoService servicio = servicio(true, new RepartidorDeFicha(organizacion -> {
			throw new ModeloSinServicioException(ModeloSinServicioException.Motivo.SIN_CREDENCIAL);
		}, "prompt", Duration.ofSeconds(1)));

		assertThatThrownBy(() -> servicio.proponerFicha(ACTOR, 3L, "Tiene diabetes"))
				.isInstanceOf(DictadoNoDisponibleException.class);
	}

	@Test
	void un_texto_vacio_o_de_mas_de_4000_caracteres_es_400() {
		DictadoService servicio = servicio(true, conModelo("{}"));

		assertThatThrownBy(() -> servicio.proponerFicha(ACTOR, 3L, "   ")).isInstanceOf(DictadoInvalidoException.class);
		assertThatThrownBy(() -> servicio.proponerFicha(ACTOR, 3L, null)).isInstanceOf(DictadoInvalidoException.class);
		assertThatThrownBy(() -> servicio.proponerFicha(ACTOR, 3L, "a".repeat(4001)))
				.isInstanceOf(DictadoInvalidoException.class);
		assertThat(servicio.proponerFicha(ACTOR, 3L, "a".repeat(4000))).isNotNull();
	}
}
