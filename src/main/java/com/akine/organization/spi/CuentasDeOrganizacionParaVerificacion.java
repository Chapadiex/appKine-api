package com.akine.organization.spi;

import java.util.List;

/** Cuentas vinculadas históricamente al tenant, para controlar texto generado. */
public interface CuentasDeOrganizacionParaVerificacion {
	List<Long> cuentas(long organizationId);
}
