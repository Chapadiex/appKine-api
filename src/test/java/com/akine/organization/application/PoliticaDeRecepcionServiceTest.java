package com.akine.organization.application;

import java.util.Optional;

import com.akine.organization.domain.Organization;
import com.akine.organization.domain.OrganizationRecepcion;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.port.OrganizationRecepcionRepositoryPort;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.ModoCobroPrevio;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Cobro previo por centro: sin fila es APAGADO, y cambiarlo compara la version y deja auditoria. */
@DisplayName("Politica de recepcion del centro")
class PoliticaDeRecepcionServiceTest {

	private static final long ORG = 7L;

	private final OrganizationRepositoryPort organizaciones = mock(OrganizationRepositoryPort.class);
	private final OrganizationRecepcionRepositoryPort recepciones = mock(OrganizationRecepcionRepositoryPort.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private final PoliticaDeRecepcionService servicio =
			new PoliticaDeRecepcionService(organizaciones, recepciones, auditTrail);

	@Test
	@DisplayName("un centro que nunca lo edito responde APAGADO con version 0")
	void sin_fila_es_apagado() {
		vigente();
		given(recepciones.findByOrganizationId(ORG)).willReturn(Optional.empty());

		assertThat(servicio.modo(ORG)).isEqualTo(ModoCobroPrevio.APAGADO);
		assertThat(servicio.ver(ORG)).isEqualTo(new PoliticaDeRecepcionView(ORG, 0L, ModoCobroPrevio.APAGADO));
	}

	@Test
	@DisplayName("con fila se lee el modo guardado")
	void con_fila_lee_el_modo() {
		vigente();
		given(recepciones.findByOrganizationId(ORG))
				.willReturn(Optional.of(fila(ModoCobroPrevio.OBLIGATORIO, 4L)));

		assertThat(servicio.modo(ORG)).isEqualTo(ModoCobroPrevio.OBLIGATORIO);
		assertThat(servicio.ver(ORG)).isEqualTo(new PoliticaDeRecepcionView(ORG, 4L, ModoCobroPrevio.OBLIGATORIO));
	}

	@Test
	@DisplayName("una organizacion dada de baja o ajena es 404")
	void organizacion_no_vigente() {
		given(organizaciones.findByIdAndActiveTrue(ORG)).willReturn(Optional.empty());

		assertThatThrownBy(() -> servicio.ver(ORG)).isInstanceOf(OrganizationNotFoundException.class);
		assertThatThrownBy(() -> servicio.actualizar(ORG, ModoCobroPrevio.AVISO, 0L, 42L))
				.isInstanceOf(OrganizationNotFoundException.class);
		verify(recepciones, never()).asegurarFila(any());
	}

	@Test
	@DisplayName("cambiar el modo asegura la fila, guarda y audita el modo anterior y el nuevo")
	void actualizar_guarda_y_audita() {
		vigente();
		OrganizationRecepcion fila = fila(ModoCobroPrevio.APAGADO, 0L);
		given(recepciones.findByOrganizationId(ORG)).willReturn(Optional.of(fila));
		given(recepciones.saveAndFlush(fila)).willReturn(fila);

		PoliticaDeRecepcionView vista = servicio.actualizar(ORG, ModoCobroPrevio.OBLIGATORIO, 0L, 42L);

		assertThat(vista.cobroPrevio()).isEqualTo(ModoCobroPrevio.OBLIGATORIO);
		verify(recepciones).asegurarFila(ORG);
		ArgumentCaptor<AuditEntry> entrada = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(entrada.capture());
		assertThat(entrada.getValue().toString())
				.contains(AuditEvents.ORGANIZATION_RECEPCION_UPDATED)
				.contains("APAGADO")
				.contains("OBLIGATORIO");
	}

	@Test
	@DisplayName("la version vieja no guarda ni audita")
	void version_vieja() {
		vigente();
		given(recepciones.findByOrganizationId(ORG)).willReturn(Optional.of(fila(ModoCobroPrevio.AVISO, 3L)));

		assertThatThrownBy(() -> servicio.actualizar(ORG, ModoCobroPrevio.OBLIGATORIO, 2L, 42L))
				.isInstanceOf(OptimisticLockingFailureException.class);
		verify(recepciones, never()).saveAndFlush(any());
		verify(auditTrail, never()).record(any());
	}

	private void vigente() {
		given(organizaciones.findByIdAndActiveTrue(ORG)).willReturn(Optional.of(mock(Organization.class)));
	}

	private static OrganizationRecepcion fila(ModoCobroPrevio modo, long version) {
		OrganizationRecepcion fila = BeanUtils.instantiateClass(OrganizationRecepcion.class);
		ReflectionTestUtils.setField(fila, "organizationId", ORG);
		ReflectionTestUtils.setField(fila, "version", version);
		fila.cambiarCobroPrevio(modo);
		return fila;
	}
}
