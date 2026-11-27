package com.akine.organization.domain;

/** Lo que tiene precio mensual en la suscripcion (27/11/2026, docs/diseno/AKINE-pago-mercadopago.md §4). */
public enum ConceptoDePrecio {
	/** El plan; incluye un servicio. El codigo es el del plan. */
	PLAN,
	/** Lo que suma contratar el segundo servicio. Sin codigo. */
	SEGUNDO_SERVICIO,
	/** Un adicional; hoy {@code IA}. */
	ADICIONAL
}
