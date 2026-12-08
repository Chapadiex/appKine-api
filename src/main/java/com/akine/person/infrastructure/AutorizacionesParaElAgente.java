package com.akine.person.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.person.application.*;
import com.akine.person.domain.exception.PersonaNotAccessibleException;
import com.akine.resource.spi.CatalogoDirectory;
import com.akine.resource.spi.CatalogoSnapshot;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * {@code autorizaciones}: ordenes y sesiones autorizadas de una persona, con su estado actual.
 *
 * <p>No declara "Periodo consultado" a proposito: informa el estado de hoy y no un rango, y el agente descarta
 * un resultado cuyo periodo declarado no cubra el de la pregunta ("viene manana, tiene autorizacion?"). Declara en
 * cambio "Datos vigentes al", con la fecha contra la que se evalua la vigencia.
 */
@Component
class AutorizacionesParaElAgente implements HerramientaDelAgente {
	private static final int MAXIMO = 30;
	private final PermissionEvaluator permisos;
	private final AutorizacionService autorizaciones;
	private final OrdenMedicaService ordenes;
	private final CoberturaPacienteService coberturas;
	private final CatalogoDirectory catalogo;

	AutorizacionesParaElAgente(PermissionEvaluator permisos, AutorizacionService autorizaciones,
			OrdenMedicaService ordenes, CoberturaPacienteService coberturas, CatalogoDirectory catalogo) {
		this.permisos = permisos;
		this.autorizaciones = autorizaciones;
		this.ordenes = ordenes;
		this.coberturas = coberturas;
		this.catalogo = catalogo;
	}

	/** La pregunta es por el tope mensual del plan o por un cobro particular: lo responde arancel_vigente. */
	private static final java.util.regex.Pattern PIDE_TOPE = java.util.regex.Pattern.compile(
			"\\b(tope|topes|limite mensual|limite de sesiones|sesiones del mes|cobro particular|cobraron particular|cobro como particular)\\b");

	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "autorizaciones"; }
	public String descripcion() {
		return "Consulta órdenes y sesiones autorizadas, consumidas y restantes de una persona. No consulta el tope mensual del plan: usa arancel_vigente.";
	}
	public String esquemaEntrada() {
		return """
				{"type":"object","additionalProperties":false,"properties":{"persona_id":{"type":"integer"},"tipo":{"type":"string","enum":["autorizacion","orden"]},"vigentes":{"type":"boolean"}},"required":["persona_id"]}""";
	}

	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null) return ResultadoDeHerramienta.denegado();
		var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), "paciente:read", actor.organizationId(),
				actor.consultorioId(), null, Instant.now()));
		if (!decision.granted() || decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope()))
			return ResultadoDeHerramienta.denegado();
		Long personaId = EntradaDeHerramienta.id(entrada, "persona_id");
		if (personaId == null) throw new IllegalArgumentException("Falta 'persona_id'");
		String tipo = EntradaDeHerramienta.texto(entrada, "tipo");
		if (tipo != null && !tipo.equals("autorizacion") && !tipo.equals("orden"))
			throw new IllegalArgumentException("'tipo' debe ser autorizacion u orden");
		Object valor = entrada.getOrDefault("vigentes", true);
		if (!(valor instanceof Boolean)) throw new IllegalArgumentException("'vigentes' debe ser booleano");
		boolean vigentes = (Boolean) valor;
		var operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId());
		try {
			List<AutorizacionView> aa = tipo == null || tipo.equals("autorizacion")
					? autorizaciones.listar(operador, personaId, DocumentoEstadoFiltro.TODAS, ctx.hoy()) : List.of();
			List<OrdenView> oo = tipo == null || tipo.equals("orden")
					? ordenes.listar(operador, personaId, DocumentoEstadoFiltro.TODAS, ctx.hoy()) : List.of();
			Map<Long, CoberturaView> cobertura = coberturas.listar(operador, personaId, CoberturaEstadoFiltro.TODAS, ctx.hoy())
					.stream().collect(Collectors.toMap(CoberturaView::id, c -> c));
			List<Map<String, Object>> filas = new ArrayList<>();
			int ocultos = 0;
			for (var a : aa) {
				if (vigentes && (!a.vigente() || !"ACTIVA".equals(a.estado()))) { ocultos++; continue; }
				Map<String, Object> f = base("autorizacion", cobertura.get(a.coberturaId()), a.vigenciaDesde(), a.vigenciaHasta(), a.vencida(), a.estadoAutorizacion());
				f.put("persona_id", personaId);
				f.put("practica", catalogo.findPractica(actor.organizationId(), a.practicaId(), Instant.now()).map(CatalogoSnapshot::name).orElse("Práctica " + a.practicaId()));
				f.put("cantidad_autorizada", a.cantidadAutorizada());
				f.put("cantidad_consumida", a.cantidadConsumida());
				f.put("saldo", a.saldo());
				filas.add(f);
			}
			for (var o : oo) {
				if (vigentes && (!o.vigente() || !"ACTIVA".equals(o.estado()))) { ocultos++; continue; }
				Map<String, Object> f = base("orden", cobertura.get(o.coberturaId()), o.vigenciaDesde(), o.vigenciaHasta(), o.vencida(), o.situacion());
				f.put("persona_id", personaId);
				f.put("sesiones_prescriptas", o.sesionesPrescriptas());
				if (o.sesionesPrescriptas() != null) f.put("saldo", Math.max(0, o.sesionesPrescriptas() - o.sesionesConsumidas()));
				f.put("cantidad_consumida", o.sesionesConsumidas());
				filas.add(f);
			}
			int total = filas.size();
			List<String> avisos = new ArrayList<>();
			if (total > MAXIMO) avisos.add("Hay " + total + " resultados; se muestran los primeros " + MAXIMO + ".");
			if (ctx.pregunta() != null && PIDE_TOPE.matcher(com.akine.platform.spi.listado.TextoDeBusqueda.plegar(ctx.pregunta())).find())
				avisos.add(ResultadoDeHerramienta.REDIRIGE + "arancel_vigente.");
			if (ocultos > 0) { avisos.add("Hay " + ocultos + " documentos no vigentes o inactivos que no se muestran."); avisos.add("Para verlos, consultá autorizaciones con vigentes=false."); }
			avisos.add("Datos vigentes al " + ctx.hoy() + ".");
			return new ResultadoDeHerramienta(filas.subList(0, Math.min(total, MAXIMO)), avisos,
					"/pacientes/" + personaId + "/autorizaciones", false);
		} catch (AccessDeniedException e) {
			return ResultadoDeHerramienta.denegado();
		} catch (PersonaNotAccessibleException e) {
			return new ResultadoDeHerramienta(List.of(), List.of("No encontré esa persona"), null, false);
		}
	}

	private static Map<String, Object> base(String tipo, CoberturaView c, LocalDate desde, LocalDate hasta, boolean vencida, String estado) {
		Map<String, Object> f = new LinkedHashMap<>();
		f.put("tipo", tipo);
		f.put("financiador", c == null ? null : c.financiadorNombre());
		f.put("plan", c == null ? null : c.planNombre());
		f.put("vigencia_desde", desde == null ? null : desde.toString());
		if (desde != null) f.put("dia_vigencia_desde", Periodo.dia(desde));
		f.put("vigencia_hasta", hasta == null ? null : hasta.toString());
		if (hasta != null) f.put("dia_vigencia_hasta", Periodo.dia(hasta));
		f.put("vencida", vencida);
		f.put("estado", estado);
		return f;
	}
}
