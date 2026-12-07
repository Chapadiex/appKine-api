package com.akine.organization.infrastructure;

import com.akine.organization.spi.CuentasDeOrganizacionParaVerificacion;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class CuentasDeOrganizacionParaVerificacionAdapter implements CuentasDeOrganizacionParaVerificacion {
	private final JdbcTemplate jdbc;

	public CuentasDeOrganizacionParaVerificacionAdapter(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Long> cuentas(long organizationId) {
		return jdbc.queryForList("select distinct account_id from membership where organization_id = ?", Long.class,
				organizationId);
	}
}
