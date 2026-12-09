package com.akine.organization.application;

import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.port.ContratacionRepositoryPort;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.CredencialDeIa;
import com.akine.organization.spi.CredencialDeIa.Estado;
import com.akine.organization.spi.NivelIa;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** El nivel sale de los adicionales; la credencial que vale es la del origen de ese nivel. */
class IaDelCentroServiceTest {

	private static final long ORG = 3L;
	private static final String CLAVE = "sk-ant-api03-claveSinteticaSoloParaTests_abcdefghijklmnopqrstuvwxyzW9xY";

	private final ContratacionRepositoryPort contratacion = mock(ContratacionRepositoryPort.class);
	private final IaCredencialRepositoryPort credenciales = mock(IaCredencialRepositoryPort.class);
	private final IaDelCentroService ia = new IaDelCentroService(contratacion, credenciales, "claude-sonnet-5-5", "medium");

	private void contratado(Adicional... adicionales) {
		Set<Adicional> set = EnumSet.noneOf(Adicional.class);
		set.addAll(Set.of(adicionales));
		when(contratacion.adicionalesDe(ORG)).thenReturn(set);
	}

	private void credencial(IaCredencial.Origen origen, String clave, String modelo, long version) {
		when(credenciales.buscar(ORG)).thenReturn(Optional.of(new IaCredencial(ORG, origen, IaCredencial.ANTHROPIC,
				clave, "W9xY", 1L, Instant.now(), null, modelo, version)));
	}

	@Test
	void la_modalidad_sale_del_adicional_contratado() {
		contratado(Adicional.IA);
		assertThat(ia.nivel(ORG)).isEqualTo(NivelIa.INTEGRADA);
		contratado(Adicional.IA_PROPIA);
		assertThat(ia.nivel(ORG)).isEqualTo(NivelIa.PROPIA);
		contratado();
		assertThat(ia.nivel(ORG)).isEqualTo(NivelIa.NINGUNA);
	}

	@Test
	void si_aparecen_los_dos_adicionales_gana_la_cuenta_propia() {
		contratado(Adicional.IA, Adicional.IA_PROPIA);

		assertThat(ia.nivel(ORG)).isEqualTo(NivelIa.PROPIA);
	}

	@Test
	void ia_incluida_usa_la_credencial_de_plataforma_con_el_modelo_y_el_effort_por_defecto() {
		contratado(Adicional.IA);
		credencial(IaCredencial.Origen.PLATAFORMA, CLAVE, null, 9);

		CredencialDeIa c = ia.resolver(ORG);

		assertThat(c.utilizable()).isTrue();
		assertThat(c.nivelIa()).isEqualTo(NivelIa.INTEGRADA);
		assertThat(c.clave()).isEqualTo(CLAVE);
		assertThat(c.proveedor()).isEqualTo("ANTHROPIC");
		assertThat(c.modelo()).isEqualTo("claude-sonnet-5-5");
		assertThat(c.effort()).isEqualTo("medium");
		assertThat(c.version()).isEqualTo(9);
		assertThat(c.toString()).doesNotContain(CLAVE);
	}

	@Test
	void el_modelo_de_la_credencial_manda_sobre_el_del_despliegue() {
		contratado(Adicional.IA);
		credencial(IaCredencial.Origen.PLATAFORMA, CLAVE, "claude-opus-5-5", 9);

		assertThat(ia.resolver(ORG).modelo()).isEqualTo("claude-opus-5-5");
	}

	@Test
	void cuenta_propia_usa_la_credencial_del_centro() {
		contratado(Adicional.IA_PROPIA);
		credencial(IaCredencial.Origen.CENTRO, CLAVE, null, 4);

		CredencialDeIa c = ia.resolver(ORG);

		assertThat(c.utilizable()).isTrue();
		assertThat(c.nivelIa()).isEqualTo(NivelIa.PROPIA);
		assertThat(c.clave()).isEqualTo(CLAVE);
	}

	@Test
	void sin_ia_no_hay_credencial_aunque_haya_una_guardada_y_ni_se_la_busca() {
		contratado();

		CredencialDeIa c = ia.resolver(ORG);

		assertThat(c.estado()).isEqualTo(Estado.SIN_IA);
		assertThat(c.utilizable()).isFalse();
		assertThat(c.clave()).isNull();
		verifyNoInteractions(credenciales);
	}

	@Test
	void una_credencial_del_otro_origen_no_cuenta() {
		contratado(Adicional.IA);
		credencial(IaCredencial.Origen.CENTRO, CLAVE, null, 4);
		assertThat(ia.resolver(ORG).estado()).isEqualTo(Estado.SIN_CREDENCIAL);

		contratado(Adicional.IA_PROPIA);
		credencial(IaCredencial.Origen.PLATAFORMA, CLAVE, null, 4);
		CredencialDeIa c = ia.resolver(ORG);
		assertThat(c.estado()).isEqualTo(Estado.SIN_CREDENCIAL);
		assertThat(c.clave()).isNull();
	}

	@Test
	void sin_ninguna_credencial_es_sin_credencial() {
		contratado(Adicional.IA);
		when(credenciales.buscar(ORG)).thenReturn(Optional.empty());

		assertThat(ia.resolver(ORG).estado()).isEqualTo(Estado.SIN_CREDENCIAL);
	}

	@Test
	void una_credencial_que_no_se_descifra_es_inutilizable_y_no_lleva_clave() {
		contratado(Adicional.IA_PROPIA);
		credencial(IaCredencial.Origen.CENTRO, null, null, 4);

		CredencialDeIa c = ia.resolver(ORG);

		assertThat(c.estado()).isEqualTo(Estado.CREDENCIAL_INUTILIZABLE);
		assertThat(c.utilizable()).isFalse();
		assertThat(c.clave()).isNull();
		assertThat(c.nivelIa()).isEqualTo(NivelIa.PROPIA);
	}

	@Test
	void un_effort_que_la_api_no_acepta_no_deja_arrancar() {
		assertThatThrownBy(() -> new IaDelCentroService(contratacion, credenciales, "claude-sonnet-5-5", "altisimo"))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("akine.ia.effort");
	}
}
