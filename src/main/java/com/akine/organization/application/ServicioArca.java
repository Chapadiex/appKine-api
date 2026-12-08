package com.akine.organization.application;

import java.time.Instant;

import com.akine.organization.spi.AmbienteArca;

/**
 * Lo que AKINE le pide a ARCA. Hay una implementacion por ambiente: la simulada no sale a la red y
 * la SOAP habla con WSAA y WSFEv1 (docs/diseno/AKINE-arca.md §4.1).
 */
public interface ServicioArca {

	boolean atiende(AmbienteArca ambiente);

	/** WSAA {@code LoginCms} para el servicio {@code wsfe}. */
	Ticket acceder(AmbienteArca ambiente, Credencial credencial);

	/** WSFEv1 {@code FEDummy}: los tres servidores de ARCA tienen que responder OK. */
	void verificarServicio(AmbienteArca ambiente);

	/** WSFEv1 {@code FECompUltimoAutorizado}: 0 si el punto de venta nunca emitio ese tipo. */
	long ultimoAutorizado(AmbienteArca ambiente, Ticket ticket, String cuit, int puntoVenta, int tipoComprobante);

	/** Certificado y clave en PEM, en claro: viven solo mientras dura la llamada. */
	record Credencial(String certificadoPem, String clavePrivadaPem) {
	}

	/** Ticket de acceso de WSAA. */
	record Ticket(String token, String sign, Instant vence) {
	}

	/**
	 * ARCA no respondio o rechazo el pedido. {@code etapa} dice en que paso (acceso, servicio,
	 * consulta) y el mensaje es el de ARCA o el de la red, apto para mostrar.
	 */
	class FallaDeArca extends RuntimeException {

		private final String etapa;

		public FallaDeArca(String etapa, String mensaje) {
			super(mensaje);
			this.etapa = etapa;
		}

		public FallaDeArca(String etapa, String mensaje, Throwable causa) {
			super(mensaje, causa);
			this.etapa = etapa;
		}

		public String getEtapa() {
			return etapa;
		}
	}
}
