package com.akine.billing.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.EntradaDeHerramienta;
import com.akine.assistant.spi.HerramientaDelAgente;
import com.akine.assistant.spi.Periodo;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.billing.application.Cotizacion;
import com.akine.billing.application.CotizadorDeAtencion;
import com.akine.contracting.spi.ArancelDirectory;
import com.akine.contracting.spi.ArancelVigente;
import com.akine.contracting.spi.CoberturaCatalogoDirectory;
import com.akine.contracting.spi.ConvenioDeLaSede;
import com.akine.contracting.spi.PlanCoberturaSnapshot;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.offering.spi.PrecioDeOferta;
import com.akine.organization.spi.PermissionGuard;
import com.akine.person.spi.PacienteDirectory;
import com.akine.resource.spi.CatalogoDirectory;
import com.akine.resource.spi.CatalogoSnapshot;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * {@code arancel_vigente}: cuanto sale una actividad y como esta cargado. Sin persona, el precio
 * particular y lo que paga cada plan con convenio en la sede; con persona, la {@link Cotizacion} de
 * {@link CotizadorDeAtencion}, que es la misma regla con la que el cierre devenga.
 *
 * <p>Con una sola actividad consultada el precio particular es la cifra de toda la consulta y va en el
 * {@code resumen}; con varias, cada una es una fila. Declara {@code Datos vigentes al AAAA-MM-DD.} con el dia
 * con el que cotizo, que puede no ser el pedido. No es un {@code Período consultado:} porque no hay rango.
 *
 * <p>Exige {@code convenio:read} (la lectura del catalogo economico, la de
 * {@code contracting.ArancelService}) y, con persona, {@code paciente:read}. Los dos se evaluan con
 * la sede del contexto, igual que en la pantalla.
 */
@Component
class ArancelEnElAsistente implements HerramientaDelAgente {

	static final int TOPE = 30;
	private static final String CONVENIO_READ = "convenio:read";
	private static final String PACIENTE_READ = "paciente:read";

	private final CotizadorDeAtencion cotizador;
	private final OfertaDirectory ofertas;
	private final ArancelDirectory aranceles;
	private final CoberturaCatalogoDirectory catalogo;
	private final PacienteDirectory pacientes;
	private final CatalogoDirectory conceptos;
	private final PermissionGuard permisos;
	private final PermissionEvaluator evaluador;

	@SuppressWarnings("java:S107")
	ArancelEnElAsistente(
			CotizadorDeAtencion cotizador, OfertaDirectory ofertas,
			ArancelDirectory aranceles,
			CoberturaCatalogoDirectory catalogo, PacienteDirectory pacientes, PermissionGuard permisos, PermissionEvaluator evaluador, CatalogoDirectory conceptos) {

		this.conceptos = conceptos;
		this.cotizador = cotizador;
		this.ofertas = ofertas;
		this.aranceles = aranceles;
		this.catalogo = catalogo;
		this.pacientes = pacientes;
		this.permisos = permisos;
		this.evaluador = evaluador;
	}

	@Override
	public String nombre() {
		return "arancel_vigente";
	}

	@Override
	public String descripcion() {
		return "Precios, aranceles, coseguro y topes mensuales por actividad, práctica y plan u obra social: "
				+ "cuánto se cobra, cómo se compone (cuánto cubre la obra social y cuánto paga el paciente); "
				+ "con persona cotiza su cobertura. No consulta deudas ni cobros.";
	}

	@Override
	public String esquemaEntrada() {
		return """
				{"type":"object","additionalProperties":false,
				 "properties":{
				  "oferta":{"type":"string","description":"Nombre de la actividad"},
				  "practica":{"type":"string","description":"Nombre o código de la práctica"},
				  "plan":{"type":"string","description":"Nombre del plan o de la obra social"},
				  "oferta_id":{"type":"integer","description":"Id de la actividad, si ya se conoce"},
				  "persona_id":{"type":"integer","description":"Id de la persona para calcular su caso con su cobertura"},
				  "cobertura_id":{"type":"integer","description":"Cobertura elegida de la persona; si falta, la principal"},
				  "fecha":{"type":"string","description":"Fecha a cotizar; por defecto hoy"}
				 }}""";
	}

	@Override
	public ResultadoDeHerramienta ejecutar(
			ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {

		if (actor.organizationId() == null || actor.consultorioId() == null) {
			throw new AccessDeniedException("La consulta requiere una sede activa");
		}
		long org = actor.organizationId();
		long sede = actor.consultorioId();
		Long personaId = EntradaDeHerramienta.id(entrada, "persona_id");
		Long coberturaId = EntradaDeHerramienta.id(entrada, "cobertura_id");
		Periodo pedido = Periodo.resolver(entrada.get("fecha"), null, ctx, Periodo.delDia(ctx.hoy()));
		// "este_mes": lo que se cobraría ahora, no el día 1 (que puede ser anterior a la cobertura vigente).
		LocalDate fecha = !ctx.hoy().isBefore(pedido.desde()) && !ctx.hoy().isAfter(pedido.hasta()) ? ctx.hoy() : pedido.desde();

		if (!concedido(actor, CONVENIO_READ) || (personaId != null && !concedido(actor, PACIENTE_READ)))
			return ResultadoDeHerramienta.denegado();
		exigir(actor, CONVENIO_READ);
		if (personaId != null) {
			exigir(actor, PACIENTE_READ);
		}
		String practicaTexto = EntradaDeHerramienta.texto(entrada, "practica");
		String plan = EntradaDeHerramienta.texto(entrada, "plan");
		if (personaId != null && plan != null)
			throw new IllegalArgumentException("Para una persona elegí cobertura_id en vez de plan");
		if (personaId == null && coberturaId != null)
			throw new IllegalArgumentException("cobertura_id requiere persona_id; para consultar un plan usá plan");
		String personaNombre = null;
		if (personaId != null) {
			var encontrada = pacientes.find(org, personaId);
			if (encontrada.isEmpty())
				return new ResultadoDeHerramienta(List.of(), List.of("No encontré esa persona"), null, false);
			// El nombre viaja en la fila para que el modelo tenga marcador: sin el, el verificador le
			// prohibe escribirlo y la respuesta no puede decir de quien es la cotizacion.
			personaNombre = encontrada.get().apellido() + ", " + encontrada.get().nombre();
		}
		if (entrada.get("oferta_id") == null && ofertas.activasDeLaSede(org, sede).stream().noneMatch(o -> o.vigenteEl(fecha)))
			// Una sede sin actividades es un dato, no una entrada mal escrita: sin esto el modelo recibía un error.
			return new ResultadoDeHerramienta(List.of(), List.of("La sede no tiene actividades activas cargadas: "
					+ "no hay precios ni aranceles para mostrar."), null, false);
		CatalogoSnapshot practicaPedida = practicaTexto == null ? null : practicaSiExiste(org, practicaTexto, fecha, ctx);
		if (practicaTexto != null && practicaPedida == null)
			// Que no esté entre las vigentes es un dato (inactiva o inexistente), no una entrada mal escrita.
			return new ResultadoDeHerramienta(List.of(), List.of("No hay una práctica activa llamada '" + practicaTexto
					+ "' en el centro: no tiene arancel ni cobertura para mostrar."), null, false);
		List<String> avisos = new ArrayList<>();
		String ofertaTexto = EntradaDeHerramienta.texto(entrada, "oferta");
		boolean sinOferta = ofertaTexto == null && entrada.get("oferta_id") == null;
		if (practicaPedida == null && ofertaTexto != null && entrada.get("oferta_id") == null && ningunaActividad(org, sede, ofertaTexto, fecha)) {
			// "oferta": "TENS": no es una actividad sino una práctica; se la busca como tal.
			practicaPedida = practicaSiExiste(org, ofertaTexto, fecha, ctx);
			if (practicaPedida != null) {
				sinOferta = true;
				avisos.add("'" + ofertaTexto + "' es una práctica, no una actividad: se buscó como práctica.");
			}
		}
		final CatalogoSnapshot practica = practicaPedida;
		// Sin actividad pero con práctica o plan: se recorren las actividades vigentes de la sede.
		// Con la persona sola ("¿llegó al tope?"): se cotiza en cada actividad y se muestran las que usa su cobertura.
		boolean soloPersona = personaId != null && practica == null && plan == null && sinOferta;
		boolean todas = (practica != null || plan != null || soloPersona) && sinOferta;
		List<Map<String, Object>> sinCobertura = new ArrayList<>();
		List<OfertaSnapshot> seleccionadas = todas
				? ofertas.activasDeLaSede(org, sede).stream().filter(o -> o.vigenteEl(fecha)).toList()
				: List.of(oferta(org, sede, entrada, fecha));
		if (practica != null && !todas) {
			OfertaSnapshot elegida = seleccionadas.getFirst();
			if (!esDeLaPractica(elegida, practica)) {
				// La práctica no es de la actividad indicada: se muestran las actividades de la sede que la tienen.
				seleccionadas = ofertas.activasDeLaSede(org, sede).stream().filter(o -> o.vigenteEl(fecha)).toList();
				avisos.add(practica.name() + " no está habilitada en " + elegida.nombreComercial()
						+ ": se muestran las actividades de la sede que la tienen.");
			}
		}
		List<Map<String, Object>> filas = new ArrayList<>();
		int total = 0;
		boolean practicaHabilitada = false;
		List<PlanCoberturaSnapshot> planes = plan == null ? List.of() : catalogo.planes(org).stream()
				.filter(p -> clave(p.nombre()).contains(clave(plan)) || clave(p.financiadorNombre()).contains(clave(plan))
						|| (clave(plan).contains(clave(p.nombre())) && clave(plan).contains(clave(p.financiadorNombre()))))
				.toList();
		String enlace = null;
		Map<String, Object> resumen = new LinkedHashMap<>();
		for (OfertaSnapshot o : seleccionadas) {
			if (practica != null && !esDeLaPractica(o, practica)) continue;
			practicaHabilitada = true;
			if (plan != null && planes.isEmpty()) continue;
			String precios = "/servicios/ofertas/" + o.id() + "/precios";
			ResultadoDeHerramienta resultado;
			if (personaId != null) {
				Cotizacion c = practica == null ? cotizador.cotizar(org, sede, personaId, o.id(), coberturaId, fecha)
						: cotizador.cotizarPractica(org, sede, personaId, o.id(), coberturaId, fecha, practica.id());
				Map<String, Object> f = fila(c, personaId, personaNombre, fecha, precios);
				if (soloPersona && !Cotizacion.COBERTURA.equals(c.condicion())) { sinCobertura.add(f); continue; }
				resultado = new ResultadoDeHerramienta(List.of(f), List.of(), precios, false);
			} else resultado = sinPersona(org, sede, o, fecha, precios, practica, plan, planes);
			for (Map<String, Object> f : resultado.filas()) {
				if (todas && plan != null && "PARTICULAR".equals(f.get("fila"))) continue;
				if (seleccionadas.size() == 1 && "PARTICULAR".equals(f.get("fila"))) {
					for (String cifra : List.of("precio_particular", "moneda", "admite_obra_social"))
						resumen.put(cifra, f.get(cifra));
					continue;
				}
				if (practica != null) f.put("practica", practica.name());
				if (++total <= TOPE) filas.add(f);
			}
			avisos.addAll(resultado.advertencias());
			enlace = precios;
		}
		if (soloPersona) {
			boolean conCobertura = !filas.isEmpty();
			if (!conCobertura) for (Map<String, Object> f : sinCobertura) if (++total <= TOPE) filas.add(f);
			avisos.add(conCobertura ? "No se indicó la actividad: se muestran las que esta persona usa con su cobertura."
					: "No se indicó la actividad: en ninguna se le aplica su cobertura; se muestra lo que se le cobraría.");
		}
		else if (todas && practica == null) {
			// Recorridas todas, los avisos de cada actividad sin convenio con el plan no aportan: se dice el resultado.
			avisos.removeIf(a -> a.startsWith("Sin arancel vigente para ") || a.startsWith("La actividad no "));
			avisos.add(filas.isEmpty() && resumen.isEmpty() ? "Ninguna actividad de la sede tiene arancel o tope vigente para ese plan."
					: "No se indicó la actividad: se muestran las de la sede con ese plan.");
		}
		if (total > TOPE) avisos.add("Hay " + total + " resultados; muestro los primeros " + TOPE);
		if (practica != null && !practicaHabilitada) {
			avisos.removeIf(a -> a.endsWith(": se muestran las actividades de la sede que la tienen."));
			avisos.add("La práctica no está habilitada en las ofertas seleccionadas de la sede.");
		}
		else if (plan != null && planes.isEmpty()) avisos.add("No encontré un plan para '" + plan + "'.");
		avisos.add("Datos vigentes al " + fecha + ".");
		return new ResultadoDeHerramienta(filas, avisos, seleccionadas.size() == 1 ? enlace : null, false, resumen);
	}

	private boolean ningunaActividad(long org, long sede, String texto, LocalDate fecha) {
		String buscado = clave(texto);
		return ofertas.activasDeLaSede(org, sede).stream().filter(o -> o.vigenteEl(fecha))
				.noneMatch(o -> clave(o.nombreComercial()).contains(buscado));
	}

	/** La práctica de la sede (V83) es la de la oferta individual; una grupal no tiene ninguna. */
	private static boolean esDeLaPractica(OfertaSnapshot oferta, CatalogoSnapshot practica) {
		return oferta.practicaId() != null && oferta.practicaId() == practica.id();
	}

	private CatalogoSnapshot practicaSiExiste(long org, String texto, LocalDate fecha, ContextoDeConsulta ctx) {
		try { return practica(org, texto, fecha, ctx); }
		catch (IllegalArgumentException e) {
			if (e.getMessage() != null && e.getMessage().startsWith("Hay varias prácticas")) throw e;
			return null;
		}
	}

	private CatalogoSnapshot practica(long org, String texto, LocalDate fecha, ContextoDeConsulta ctx) {
		String buscado = clave(texto);
		List<CatalogoSnapshot> coincidencias = conceptos.practicasVigentes(org, fecha.atStartOfDay(ctx.zona()).toInstant())
				.stream().filter(p -> clave(p.name()).equals(buscado) || clave(p.codigo()).equals(buscado)
						|| clave(p.name()).contains(buscado)).toList();
		if (coincidencias.size() != 1) throw new IllegalArgumentException(coincidencias.isEmpty()
				? "No encontré la práctica '" + texto + "'" : "Hay varias prácticas que coinciden con '" + texto + "'");
		return coincidencias.getFirst();
	}

	private ResultadoDeHerramienta sinPersona(
			long org, long sede, OfertaSnapshot oferta, LocalDate fecha, String precios, CatalogoSnapshot practicaElegida, String planBuscado, List<PlanCoberturaSnapshot> planes) {

		Optional<PrecioDeOferta> precioDeOferta = ofertas.precioVigenteEl(org, sede, oferta.id(), fecha);
		BigDecimal precio = practicaElegida == null ? precioDeOferta.map(PrecioDeOferta::precioBase).orElse(null)
				: cotizador.arancelParticular(org, sede, practicaElegida.id(), fecha)
						.orElse(precioDeOferta.map(PrecioDeOferta::precioBase).orElse(null));
		boolean admite = precioDeOferta.map(PrecioDeOferta::admiteObraSocial).orElse(false);

		List<Map<String, Object>> filas = new ArrayList<>();
		List<String> advertencias = new ArrayList<>();
		Map<String, Object> particular = new LinkedHashMap<>();
		particular.put("fila", "PARTICULAR");
		particular.put("oferta_id", oferta.id());
		particular.put("oferta", oferta.nombreComercial());
		particular.put("fecha", fecha.toString());
		particular.put("dia", Periodo.dia(fecha));
		particular.put("precio_particular", precio);
		particular.put("moneda", precioDeOferta.map(PrecioDeOferta::moneda).orElse("ARS"));
		particular.put("admite_obra_social", admite);
		particular.put("donde_se_carga", precios);
		if (planBuscado == null) filas.add(particular);
		if (precio == null || precio.signum() <= 0) {
			advertencias.add("La actividad no tiene precio particular ese día: sin cobertura, la sesión no "
					+ "se puede cerrar hasta cargarlo.");
		}
		if (!admite) {
			// El cobro real es particular (CotizadorDeAtencion): una fila de plan aquí contradiría lo que se cobra.
			advertencias.add("La actividad no admite obra social: se cobra siempre como particular.");
			if (planBuscado != null) filas.add(particular);
			return new ResultadoDeHerramienta(filas, advertencias, precios, false);
		}
		// V83: la práctica que se cobra es la de la práctica de la sede; una grupal no tiene.
		Long practicaDeLaSede = practicaElegida != null ? Long.valueOf(practicaElegida.id()) : oferta.practicaId();
		if (practicaDeLaSede == null) {
			advertencias.add("La actividad no tiene una práctica: no se le puede facturar a una obra social.");
			return new ResultadoDeHerramienta(filas, advertencias, precios, false);
		}
		long practica = practicaDeLaSede;

		List<ConvenioDeLaSede> convenios = aranceles.conveniosActivos(org, sede);
		Set<String> vistos = new HashSet<>();
		int sinPrecio = 0;
		for (ConvenioDeLaSede convenio : convenios) {
			if (planBuscado != null && planes.stream().noneMatch(p -> p.id() == convenio.planId())) continue;
			// El de la sede viene primero y manda sobre el del plan: un plan, una fila.
			if (!vistos.add(convenio.financiadorId() + ":" + convenio.planId())) {
				continue;
			}
			Optional<ArancelVigente> vigente = aranceles.resolver(org, sede, convenio.financiadorId(),
					convenio.planId(), practica, oferta.id(), fecha).valor();
			if (vigente.isEmpty()) {
				sinPrecio++;
				if (convenio.limiteSesionesMensual() != null) {
					Map<String, Object> fila = new LinkedHashMap<>();
					fila.put("fila", "PLAN");
					fila.put("oferta_id", oferta.id());
					fila.put("oferta", oferta.nombreComercial());
					fila.put("plan_id", convenio.planId());
					fila.put("plan", catalogo.findPlan(org, convenio.planId()).map(PlanCoberturaSnapshot::nombre).orElse(null));
					fila.put("tope_mensual", convenio.limiteSesionesMensual());
					fila.put("mes", fecha.toString().substring(0, 7));
					fila.put("tope_origen", "CONFIGURACION_ACTUAL");
					advertencias.add("El tope de " + oferta.nombreComercial() + " es la configuración actual del convenio; no confirma vigencia histórica.");
					filas.add(fila);
				}
				continue;
			}
			filas.add(filaDePlan(org, oferta, vigente.get(), convenios, precio, fecha));
		}
		if (planBuscado != null && (sinPrecio > 0 || vistos.isEmpty()))
			advertencias.add("Sin arancel vigente para " + oferta.nombreComercial() + " en la fecha consultada.");
		else if (sinPrecio > 0)
			advertencias.add(sinPrecio + " plan(es) con convenio no tienen precio vigente para esta actividad ese día.");
		return new ResultadoDeHerramienta(filas, advertencias, precios, false);
	}

	private Map<String, Object> filaDePlan(
			long org, OfertaSnapshot oferta, ArancelVigente a, List<ConvenioDeLaSede> convenios,
			BigDecimal precio, LocalDate fecha) {

		Optional<PlanCoberturaSnapshot> plan = catalogo.findPlan(org, a.planId());
		boolean delPlan = convenios.stream()
				.anyMatch(c -> Long.valueOf(c.convenioId()).equals(a.convenioId()) && c.delPlan());
		ArancelVigente calculado = a.conPrecio(precio);
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("fila", "PLAN");
		fila.put("oferta_id", oferta.id());
		fila.put("oferta", oferta.nombreComercial());
		fila.put("mes", fecha.toString().substring(0, 7));
		fila.put("financiador_id", a.financiadorId());
		fila.put("financiador", plan.map(PlanCoberturaSnapshot::financiadorNombre).orElse(null));
		fila.put("plan_id", a.planId());
		fila.put("plan", plan.map(PlanCoberturaSnapshot::nombre).orElse(null));
		fila.put("convenio", a.convenioNombre());
		fila.put("alcance_convenio", delPlan ? "PLAN" : "SEDE");
		fila.put("paga_la_obra_social", a.importeFinanciador());
		fila.put("arancel_total", calculado.importeTotal());
		fila.put("coseguro", calculado.coseguro());
		fila.put("moneda", a.moneda());
		fila.put("tope_mensual", a.limiteSesionesMensual());
		fila.put("vigente_desde", a.arancelVigenciaDesde() == null ? null : a.arancelVigenciaDesde().toString());
		fila.put("vigente_hasta", a.arancelVigenciaHasta() == null ? null : a.arancelVigenciaHasta().toString());
		if (a.arancelVigenciaDesde() != null) fila.put("dia_vigente_desde", Periodo.dia(a.arancelVigenciaDesde()));
		if (a.arancelVigenciaHasta() != null) fila.put("dia_vigente_hasta", Periodo.dia(a.arancelVigenciaHasta()));
		fila.put("donde_se_carga", "/contratacion/financiadores/" + a.financiadorId() + "/planes");
		return fila;
	}

	private static Map<String, Object> fila(Cotizacion c, long personaId, String personaNombre, LocalDate fecha,
			String precios) {
		Map<String, Object> fila = new LinkedHashMap<>();
		fila.put("fila", "COTIZACION");
		fila.put("persona_id", personaId);
		fila.put("persona", personaNombre);
		fila.put("oferta_id", c.ofertaId());
		fila.put("oferta", c.ofertaNombre());
		fila.put("fecha", fecha.toString());
		fila.put("dia", Periodo.dia(fecha));
		fila.put("condicion", c.condicion());
		fila.put("motivo_particular", c.motivoParticular());
		fila.put("precio_particular", c.precioParticular());
		fila.put("moneda", c.moneda());
		fila.put("cobertura_id", c.coberturaId());
		fila.put("financiador", c.financiador());
		fila.put("plan", c.plan());
		fila.put("convenio", c.convenio());
		fila.put("alcance_convenio", c.alcanceConvenio());
		fila.put("paga_la_obra_social", c.importeFinanciador());
		fila.put("coseguro", c.coseguro());
		fila.put("a_cobrar_al_paciente", c.aCobrarAlPaciente());
		fila.put("tope_mensual", c.topeMensual());
		fila.put("sesiones_cubiertas_en_el_mes", c.sesionesCubiertasEnElMes());
		fila.put("mes", fecha.toString().substring(0, 7));
		fila.put("vigente_desde", c.vigenteDesde() == null ? null : c.vigenteDesde().toString());
		fila.put("vigente_hasta", c.vigenteHasta() == null ? null : c.vigenteHasta().toString());
		if (c.vigenteDesde() != null) fila.put("dia_vigente_desde", Periodo.dia(c.vigenteDesde()));
		if (c.vigenteHasta() != null) fila.put("dia_vigente_hasta", Periodo.dia(c.vigenteHasta()));
		fila.put("pasos", c.pasos());
		List<String> donde = new ArrayList<>();
		donde.add(precios);
		// La ruta del plan necesita el financiador; la cotizacion trae el nombre, asi que se indica
		// la pantalla de financiadores.
		if (c.financiador() != null) {
			donde.add("/contratacion/financiadores");
		}
		fila.put("donde_se_carga", donde);
		return fila;
	}

	/** Por id, o por nombre entre las activas y vigentes de la sede. */
	private OfertaSnapshot oferta(long org, long sede, Map<String, Object> entrada, LocalDate fecha) {
		Long ofertaId = EntradaDeHerramienta.id(entrada, "oferta_id");
		if (ofertaId != null) {
			return ofertas.find(org, sede, ofertaId)
					.orElseThrow(() -> new IllegalArgumentException("No encontré la actividad " + ofertaId
							+ " en la sede"));
		}
		String texto = EntradaDeHerramienta.texto(entrada, "oferta");
		if (texto == null) {
			throw new IllegalArgumentException("Falta la actividad: pasá 'oferta' (nombre) u 'oferta_id'");
		}
		List<OfertaSnapshot> activas = ofertas.activasDeLaSede(org, sede).stream()
				.filter(o -> o.vigenteEl(fecha))
				.toList();
		String buscado = clave(texto);
		List<OfertaSnapshot> exactas = activas.stream()
				.filter(o -> clave(o.nombreComercial()).equals(buscado)).toList();
		if (exactas.size() == 1) {
			return exactas.getFirst();
		}
		List<OfertaSnapshot> parecidas = activas.stream()
				.filter(o -> clave(o.nombreComercial()).contains(buscado)).toList();
		if (parecidas.size() == 1) {
			return parecidas.getFirst();
		}
		List<String> nombres = (parecidas.isEmpty() ? activas : parecidas).stream()
				.map(o -> o.nombreComercial() + " (oferta_id " + o.id() + ")")
				.limit(20)
				.toList();
		throw new IllegalArgumentException((parecidas.isEmpty()
				? "No encontré la actividad '" + texto + "'. Las activas son: "
				: "Hay varias actividades que coinciden con '" + texto + "': ")
				+ String.join(", ", nombres) + ". Pasá oferta_id.");
	}

	private static String clave(String texto) {
		return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
				.toLowerCase(Locale.ROOT).strip();
	}

	private void exigir(ActorDelAsistente actor, String permiso) {
		permisos.requirePermission(new PermissionQuery(actor.accountId(), permiso, actor.organizationId(),
				actor.consultorioId(), null, Instant.now()));
	}
	private boolean concedido(ActorDelAsistente actor, String permiso) {
		return evaluador.evaluate(new PermissionQuery(actor.accountId(), permiso, actor.organizationId(),
				actor.consultorioId(), null, java.time.Instant.now())).granted();
	}

}
