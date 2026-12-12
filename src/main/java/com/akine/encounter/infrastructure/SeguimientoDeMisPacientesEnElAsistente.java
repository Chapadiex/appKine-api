package com.akine.encounter.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.encounter.application.OperatingActor;
import com.akine.encounter.application.SeguimientoDeMisPacientesService;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.CasoEnSeguimiento;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.Seguimiento;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento.Marca;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * {@code seguimiento_de_mis_pacientes}: los casos ACTIVOS de la sede en cuyo equipo esta quien
 * pregunta, una fila por caso con alguna marca de {@link MarcasDeSeguimiento} y las cifras que la
 * explican. Lo calcula {@link SeguimientoDeMisPacientesService}, que exige {@code hc:read} y audita.
 * Describe, no aconseja: ni diagnostico ni conducta.
 */
@Component
class SeguimientoDeMisPacientesEnElAsistente implements HerramientaDelAgente {

	static final String NOMBRE = "seguimiento_de_mis_pacientes";

	private final SeguimientoDeMisPacientesService servicio;
	private final PermissionEvaluator evaluador;
	private final ConfiguracionDeEvolucion configuracion;

	SeguimientoDeMisPacientesEnElAsistente(
			SeguimientoDeMisPacientesService servicio,
			PermissionEvaluator evaluador,
			ConfiguracionDeEvolucion configuracion) {
		this.servicio = servicio;
		this.evaluador = evaluador;
		this.configuracion = configuracion;
	}

	@Override
	public String nombre() {
		return NOMBRE;
	}

	@Override
	public boolean diferida() {
		return true;
	}

	@Override
	public String descripcion() {
		return "Tus pacientes con casos activos en la sede que tienen alguna marca: sin mejora del dolor, "
				+ "frecuencia bajo el plan, baja adherencia, reevaluación pendiente, autorizaciones por agotarse "
				+ "o sin sesiones hace 14 días. Solo cifras, fechas y códigos: describe, no aconseja. Sin "
				+ "entrada obligatoria; criterio filtra por una marca.";
	}

	@Override
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
				+ "\"criterio\":{\"type\":\"string\",\"enum\":[" + Arrays.stream(Marca.values())
						.map(m -> "\"" + m.name() + "\"").collect(Collectors.joining(","))
				+ "],\"description\":\"Solo los pacientes con esta marca\"}}}";
	}

	@Override
	public boolean disponiblePara(ActorDelAsistente actor) {
		return configuracion.pacienteHabilitada() && actor.organizationId() != null
				&& actor.consultorioId() != null && concedido(actor);
	}

	@Override
	public ResultadoDeHerramienta ejecutar(
			ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		Marca criterio = criterio(EntradaDeHerramienta.texto(entrada, "criterio"));
		if (actor.organizationId() == null || actor.consultorioId() == null || !concedido(actor)) {
			return ResultadoDeHerramienta.denegado();
		}
		Seguimiento seguimiento;
		try {
			seguimiento = servicio.seguimiento(new OperatingActor(actor.accountId(), actor.platformAdmin(),
					actor.organizationId(), actor.consultorioId()), actor.consultorioId());
		} catch (AccessDeniedException e) {
			return ResultadoDeHerramienta.denegado();
		}
		List<Map<String, Object>> filas = seguimiento.casos().stream()
				.filter(c -> criterio == null ? !c.marcas().isEmpty() : c.marcas().contains(criterio))
				.map(c -> fila(c, seguimiento.hoy()))
				.toList();
		List<String> avisos = new ArrayList<>();
		avisos.add("Se revisaron " + seguimiento.casos().size() + " casos activos en los que estás en el equipo.");
		if (seguimiento.recortado()) {
			avisos.add("Hay más de " + SeguimientoDeMisPacientesService.TOPE_DE_CASOS
					+ " casos activos; se revisaron los abiertos más recientemente");
		}
		return new ResultadoDeHerramienta(filas, avisos, null, false,
				Map.of("casos_revisados", seguimiento.casos().size()));
	}

	private static Map<String, Object> fila(CasoEnSeguimiento caso, LocalDate hoy) {
		LecturaDelCaso lectura = caso.lectura();
		AnalisisDeEvolucion analisis = caso.analisis();
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("persona_id", caso.personaId());
		fila.put("persona", caso.persona());
		fila.put("caso_id", caso.casoId());
		fila.put("numero_caso", caso.numeroCaso());
		fila.put("marcas", caso.marcas().stream().map(Enum::name).collect(Collectors.joining(",")));
		LecturaDelCaso.CambioDelDolor dolor = lectura.cambioDelDolor();
		if (dolor != null) {
			fila.put("dolor_inicio", dolor.primero());
			fila.put("dolor_hoy", dolor.ultimo());
			fila.put("dolor_cambio", dolor.estado().name());
		}
		AnalisisDeEvolucion.Frecuencia frecuencia = analisis.indicadores().frecuencia();
		if (frecuencia != null) {
			fila.put("sesiones_por_semana", frecuencia.realPorSemana());
			fila.put("sesiones_por_semana_del_plan", frecuencia.planificadaPorSemana());
		}
		AnalisisDeEvolucion.Adherencia adherencia = analisis.indicadores().adherencia();
		if (adherencia != null) {
			fila.put("citas", adherencia.citas());
			fila.put("inasistencias", adherencia.inasistencias());
		}
		fila.put("autorizaciones_restantes", MarcasDeSeguimiento.autorizacionesRestantes(lectura));
		LocalDate ultima = MarcasDeSeguimiento.ultimaPresente(lectura);
		fila.put("ultima_sesion", ultima == null ? null : ultima.toString());
		fila.put("dias_sin_sesion", MarcasDeSeguimiento.diasSinSesiones(lectura, caso.abiertoEl(), hoy));
		return fila;
	}

	private static Marca criterio(String texto) {
		if (texto == null || texto.isBlank()) {
			return null;
		}
		try {
			return Marca.valueOf(texto.strip().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Criterio inválido: " + texto, e);
		}
	}

	private boolean concedido(ActorDelAsistente actor) {
		return evaluador.evaluate(new PermissionQuery(actor.accountId(), "hc:read", actor.organizationId(),
				actor.consultorioId(), null, Instant.now())).granted();
	}
}
