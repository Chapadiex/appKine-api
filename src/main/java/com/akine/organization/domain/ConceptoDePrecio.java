package com.akine.organization.domain;

/** Lo que tiene precio mensual en la suscripcion (28/11/2026, docs/diseno/AKINE-pago-mercadopago.md §16). */
public enum ConceptoDePrecio {
	/** El plan con una combinacion de servicios. El codigo es el del plan. */
	PLAN,
	/** Un adicional; hoy {@code IA}, mismo precio en todos los planes. */
	ADICIONAL
}
