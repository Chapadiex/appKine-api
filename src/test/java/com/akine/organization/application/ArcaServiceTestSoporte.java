package com.akine.organization.application;

import java.time.Instant;

/** Puente para que otros paquetes de test emitan un certificado de prueba desde un CSR. */
public final class ArcaServiceTestSoporte {

	private ArcaServiceTestSoporte() {
	}

	public static String emitir(String csrPem, Instant vence) throws Exception {
		return ArcaServiceTest.emitir(csrPem, vence);
	}
}
