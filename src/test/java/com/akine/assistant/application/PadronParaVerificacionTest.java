package com.akine.assistant.application;

import com.akine.organization.infrastructure.CuentasDeOrganizacionParaVerificacionAdapter;
import com.akine.person.infrastructure.NombresDePersonasDeOrganizacionAdapter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PadronParaVerificacionTest {
	@Test
	@SuppressWarnings("unchecked")
	void padrones_filtran_por_organizacion_sin_excluir_bajas() {
		JdbcTemplate jdbc = mock(JdbcTemplate.class);
		String personas = "select p.id, p.nombre, p.apellido, p.active and p.deleted_at is null, "
				+ "exists (select 1 from perfil_paciente pp where pp.organization_id = p.organization_id "
				+ "and pp.persona_id = p.id and pp.active = true and pp.deleted_at is null) "
				+ "from persona p where p.organization_id = ?";
		String cuentas = "select distinct account_id from membership where organization_id = ?";
		when(jdbc.query(eq(personas), any(RowMapper.class), eq(7L))).thenReturn(List.of(new com.akine.assistant.spi.NombresDePersonasDeOrganizacion.Persona(1L, "Nombre", "Apellido", true, true)));
		when(jdbc.queryForList(cuentas, Long.class, 7L)).thenReturn(List.of(11L));
		assertThat(new NombresDePersonasDeOrganizacionAdapter(jdbc).personas(7L)).hasSize(1);
		assertThat(new CuentasDeOrganizacionParaVerificacionAdapter(jdbc).cuentas(7L)).containsExactly(11L);
		verify(jdbc).query(eq(personas), any(RowMapper.class), eq(7L));
		verify(jdbc).queryForList(cuentas, Long.class, 7L);
	}
}
