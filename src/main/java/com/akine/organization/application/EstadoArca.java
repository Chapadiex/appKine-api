package com.akine.organization.application;

/** Que le falta al centro para facturar con ARCA (docs/diseno/AKINE-arca.md §4.4). */
public enum EstadoArca {
	SIN_CONFIGURAR,
	ESPERANDO_CERTIFICADO,
	LISTA,
	CERTIFICADO_VENCIDO
}
