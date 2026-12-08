package com.akine.organization.spi;

/**
 * La IA de un centro segun su plan (docs/diseno/AKINE-ia-con-key-propia.md): como la tiene y con que clave se
 * atiende. Los modulos que prestan una funcion de IA piden la credencial aca; no leen la tabla ni conocen
 * quien cargo la clave.
 */
public interface IaDelCentro {

	/** Derivada de los adicionales contratados: {@link Adicional#IA}, {@link Adicional#IA_PROPIA} o ninguno. */
	NivelIa nivel(long organizationId);

	/**
	 * INTEGRADA usa la credencial de origen plataforma; PROPIA, la de origen centro; SIN_IA, ninguna. Una
	 * credencial del otro origen no cuenta: un centro que cambio de nivel no usa la clave de la anterior.
	 *
	 * @throws IaCupoAgotadoException con IA integrada, si el consumo estimado del mes llego al cupo del centro: es
	 *                                el corte unico de toda funcion de IA, y se resuelve antes de llamar a Claude
	 */
	CredencialDeIa resolver(long organizationId);
}
