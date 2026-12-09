package com.akine.organization.domain;

import com.akine.platform.spi.listado.TextoDeBusqueda;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Textos que la consola de plataforma muestra en lugar del codigo guardado (estado, plan, sedes).
 * El buscador del servidor traduce lo que escribe la persona a los codigos que lo producen, para
 * que "Inicial" encuentre el plan BASE aunque en la base se llame de otra forma.
 */
public final class EtiquetasDeLaConsola {

	/** Centinela para las listas de un {@code in} que no deben coincidir con nada. */
	public static final String NINGUNO = "-";

	private static final Map<String, String> PLAN = Map.of(
			"BASE", "Inicial", "CRECIMIENTO", "Consultorio", "RED", "Centro",
			"BASICO", "Inicial", "PROFESIONAL", "Centro");
	private static final Map<String, String> SIGLA_DE_PLAN = Map.of(
			"BASE", "IN", "CRECIMIENTO", "CO", "RED", "CE", "BASICO", "IN", "PROFESIONAL", "CE");

	public static final Map<EstadoDeIntento, String> ESTADO_DE_INTENTO = Map.of(
			EstadoDeIntento.CREADO, "Creado", EstadoDeIntento.PENDIENTE, "Pendiente",
			EstadoDeIntento.APROBADO, "Aprobado", EstadoDeIntento.RECHAZADO, "Rechazado",
			EstadoDeIntento.VENCIDO, "Vencido", EstadoDeIntento.A_REVISAR, "A revisar",
			EstadoDeIntento.DEVUELTO, "Devuelto");

	public static final Map<PedidoDeCambioDePlan.Estado, String> ESTADO_DE_PEDIDO = Map.of(
			PedidoDeCambioDePlan.Estado.PENDIENTE, "Pendiente",
			PedidoDeCambioDePlan.Estado.APROBADO, "Aprobado",
			PedidoDeCambioDePlan.Estado.RECHAZADO, "Rechazado",
			PedidoDeCambioDePlan.Estado.CANCELADO, "Cancelado por el centro");

	public static final Map<SolicitudDePrueba.Estado, String> ESTADO_DE_SOLICITUD = Map.of(
			SolicitudDePrueba.Estado.PENDIENTE, "Pendiente",
			SolicitudDePrueba.Estado.APROBADA, "Aprobado",
			SolicitudDePrueba.Estado.DESCARTADA, "Descartado");

	public static final Map<SolicitudDePrueba.Sedes, String> SEDES = Map.of(
			SolicitudDePrueba.Sedes.UNA, "Una sede",
			SolicitudDePrueba.Sedes.HASTA_TRES, "Hasta tres sedes",
			SolicitudDePrueba.Sedes.MAS_DE_TRES, "Más de tres sedes");

	private EtiquetasDeLaConsola() {
	}

	/** Etiqueta que se ve para un plan (nombre comercial), o el codigo si no tiene. */
	public static String etiquetaDePlan(String codigo) {
		return codigo == null ? null : PLAN.getOrDefault(codigo, codigo);
	}

	/** Codigos de plan cuyo nombre comercial o sigla contiene lo buscado; {@code [NINGUNO]} si ninguno. */
	public static List<String> planesPorTexto(String q) {
		List<String> codigos = new ArrayList<>();
		if (TextoDeBusqueda.hay(q)) {
			PLAN.forEach((codigo, etiqueta) -> {
				if (TextoDeBusqueda.algunoContiene(q, etiqueta, SIGLA_DE_PLAN.get(codigo))) {
					codigos.add(codigo);
				}
			});
		}
		return codigos.isEmpty() ? List.of(NINGUNO) : codigos;
	}

	/** Valores del enum cuya etiqueta contiene lo buscado (lista vacia si ninguno). */
	public static <E extends Enum<E>> List<E> porTexto(Map<E, String> etiquetas, String q) {
		List<E> valores = new ArrayList<>();
		if (TextoDeBusqueda.hay(q)) {
			etiquetas.forEach((valor, etiqueta) -> {
				if (TextoDeBusqueda.contiene(etiqueta, q)) {
					valores.add(valor);
				}
			});
		}
		return valores;
	}

	/** Igual que {@link #porTexto} pero nunca vacia, para usar en un {@code in} de JPQL. */
	public static <E extends Enum<E>> List<E> porTextoOCentinela(Map<E, String> etiquetas, String q,
			E centinela) {
		List<E> valores = porTexto(etiquetas, q);
		return valores.isEmpty() ? List.of(centinela) : valores;
	}
}
