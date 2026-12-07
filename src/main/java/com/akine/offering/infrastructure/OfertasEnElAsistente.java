package com.akine.offering.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.offering.spi.PrecioDeOferta;
import com.akine.offering.spi.PracticasDeOfertaDirectory;
import com.akine.resource.spi.CatalogoDirectory;
import com.akine.resource.spi.CatalogoSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code buscar_oferta}: las ofertas activas de la sede por nombre, con su precio particular vigente.
 *
 * <p>La lectura de ofertas del modulo ({@code OfertaService}) exige {@code consultorio:manage}, que es de
 * quien configura la sede; aca se pide {@code turno:read}, el permiso de quien busca un turno contra la
 * oferta.
 *
 * <p>No declara "Periodo consultado" a proposito: informa lo vigente hoy y no un rango, y el agente descarta un
 * resultado cuyo periodo declarado no cubra el de la pregunta ("que ofertas hay esta semana?"). Declara en cambio
 * "Datos vigentes al", con la fecha contra la que se evaluan el precio y las practicas.
 */
@Component
class OfertasEnElAsistente implements HerramientaDelAgente {

	private static final String PERMISO = "turno:read";
	private static final int TOPE = 50;

	private final OfertaDirectory ofertas;
	private final PracticasDeOfertaDirectory practicas;
	private final CatalogoDirectory catalogo;
	private final PermissionGuard permissionGuard;
	private final PermissionEvaluator evaluador;

	OfertasEnElAsistente(OfertaDirectory ofertas, PermissionGuard permissionGuard, PermissionEvaluator evaluador,
			PracticasDeOfertaDirectory practicas, CatalogoDirectory catalogo) {
		this.practicas = practicas;
		this.catalogo = catalogo;
		this.ofertas = ofertas;
		this.permissionGuard = permissionGuard;
		this.evaluador = evaluador;
	}

	@Override
	public boolean diferida() {
		return true;
	}

	@Override
	public String nombre() {
		return "buscar_oferta";
	}

	@Override
	public String descripcion() {
		return "Busca ofertas por nombre o práctica y devuelve el precio particular. No sirve para saber "
				+ "qué paga un afiliado, coseguro o desglose con obra social: usá arancel_vigente.";
	}

	@Override
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
				+ "\"texto\":{\"type\":\"string\",\"description\":\"Nombre de la oferta o nombre o código de práctica; opcional\"}}}";
	}

	@Override
	public ResultadoDeHerramienta ejecutar(
			ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null || actor.consultorioId() == null) {
			return ResultadoDeHerramienta.denegado();
		}
		long org = actor.organizationId();
		long sede = actor.consultorioId();
		PermissionQuery consulta = new PermissionQuery(actor.accountId(), PERMISO, org, sede, null, Instant.now());
		if (!evaluador.evaluate(consulta).granted()) return ResultadoDeHerramienta.denegado();
		permissionGuard.requirePermission(consulta);

		String texto = EntradaDeHerramienta.texto(entrada, "texto");
		String buscado = texto == null ? null : TextoDeBusqueda.plegar(texto);
		Map<Long, String> coincidencias = new LinkedHashMap<>();
		if (buscado != null) {
			List<CatalogoSnapshot> catalogadas = catalogo.practicasVigentes(org, ctx.hoy().atStartOfDay(ctx.zona()).toInstant())
					.stream().filter(p -> TextoDeBusqueda.plegar(p.name()).contains(buscado)
							|| TextoDeBusqueda.plegar(p.codigo()).contains(buscado)).toList();
			for (OfertaSnapshot o : ofertas.activasDeLaSede(org, sede)) {
				var ids = practicas.practicasHabilitadas(org, sede, o.id()).stream().map(p -> p.practicaId()).toList();
				String nombres = catalogadas.stream().filter(p -> ids.contains(p.id())).map(CatalogoSnapshot::name)
						.collect(java.util.stream.Collectors.joining(", "));
				if (!nombres.isEmpty()) coincidencias.put(o.id(), nombres);
			}
		}
		List<OfertaSnapshot> encontradas = ofertas.activasDeLaSede(org, sede).stream()
				.filter(o -> buscado == null || TextoDeBusqueda.plegar(o.nombreComercial()).contains(buscado)
						|| coincidencias.containsKey(o.id()))
				.sorted(Comparator.comparing(OfertaSnapshot::nombreComercial, String.CASE_INSENSITIVE_ORDER))
				.toList();
		List<String> avisos = new java.util.ArrayList<>();
		if (encontradas.size() > TOPE) avisos.add("Hay " + encontradas.size() + " resultados; muestro los primeros " + TOPE);
		if (!coincidencias.isEmpty()) avisos.add("La práctica puede tener arancel propio; consultá arancel_vigente con practica.");
		List<Map<String, Object>> filas = encontradas.stream().limit(TOPE).map(o -> {
			PrecioDeOferta precio = ofertas.precioVigenteEl(org, sede, o.id(), ctx.hoy()).orElse(null);
			Map<String, Object> fila = new LinkedHashMap<>();
			fila.put("oferta_id", o.id());
			fila.put("nombre", o.nombreComercial());
			if (coincidencias.containsKey(o.id())) fila.put("incluye_practica", coincidencias.get(o.id()));
			fila.put("precio_particular", precio == null ? null : precio.precioBase());
			fila.put("moneda", precio == null ? null : precio.moneda());
			fila.put("admite_obra_social", precio != null && precio.admiteObraSocial());
			return fila;
		}).toList();
		avisos.add("Datos vigentes al " + ctx.hoy() + ".");
		return new ResultadoDeHerramienta(filas, avisos, "/servicios/ofertas", false);
	}
}
