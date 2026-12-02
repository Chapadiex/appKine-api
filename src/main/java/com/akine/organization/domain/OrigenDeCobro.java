package com.akine.organization.domain;

/** Como llego un cobro de la suscripcion: lo registro la plataforma a mano o lo pago el centro por Mercado Pago. */
public enum OrigenDeCobro {
	MANUAL,
	MERCADO_PAGO,
	DEBITO_AUTOMATICO
}
