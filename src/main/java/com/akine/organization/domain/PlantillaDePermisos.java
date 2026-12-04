package com.akine.organization.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Plantilla de permisos por rol que cada centro puede ajustar (04/12/2026, pedido del usuario).
 *
 * <h2>Que se puede configurar y que no</h2>
 *
 * <p>Solo dos roles: la secretaria ({@link RoleCode#ADMINISTRATIVO}) y el
 * {@link RoleCode#PROFESIONAL}. La asignacion base de {@link RolePermissions} sigue siendo la
 * especificacion y la plantilla por defecto; el centro marca o desmarca permisos de esta lista,
 * y solo de esta lista. Fuera de ella, y por lo tanto nunca configurables:
 * <ul>
 *   <li>Administrar el centro: {@code tenant:*}, {@code consultorio:manage},
 *       {@code colaborador:manage}, {@code convenio:manage}, {@code catalogo:manage},
 *       {@code producto:manage}, {@code pase:adjust}, {@code biblioteca:manage},
 *       {@code sesion:reassign}, {@code asistente:sql}. Son decisiones del ORG_ADMIN o del
 *       administrador de sede.</li>
 *   <li>La auditoria ({@code auditoria:read}, {@code auditoria:read-clinica}).</li>
 *   <li>Lo clinico para la secretaria: {@code hc:read}, {@code hc:write}, {@code sesion:*} y
 *       {@code evolucion:sugerir}. La matriz §2 le dice "No" (Ley 26.529: la historia clinica la
 *       leen quienes atienden), y la plantilla no la reabre.</li>
 * </ul>
 *
 * <p>Lo que un permiso agregado concede hereda el alcance de la membership: la sede, o el centro
 * entero para las puertas de IA. Para el profesional, turnos, agenda y reportes que ya tenia por
 * base conservan su alcance angosto ({@code ACTIVIDAD_PROPIA}: solo lo suyo); ampliarlo a la sede
 * sigue siendo un grant por persona.
 */
public final class PlantillaDePermisos {

	/** Pantalla del menu en la que se agrupa un permiso, en el orden en que se muestra. */
	public enum Grupo {
		AGENDA("Agenda y turnos"),
		PACIENTES("Pacientes"),
		ATENCION("Historia clínica y atención"),
		CAJA("Cobros y caja"),
		COBERTURAS("Obras sociales y prácticas"),
		CLASES("Clases, pases y abonos"),
		REPORTES("Reportes"),
		EQUIPO("Equipo y sedes"),
		IA("Inteligencia artificial");

		private final String nombre;

		Grupo(String nombre) {
			this.nombre = nombre;
		}

		public String nombre() {
			return nombre;
		}
	}

	/**
	 * Un permiso configurable.
	 *
	 * @param requiere permisos que tienen que estar marcados para marcar este (dar turnos sin ver
	 *                 la agenda no tiene sentido)
	 * @param roles    roles para los que se puede marcar
	 * @param alcance  alcance con el que se concede al marcarlo, si el rol no lo tiene por base
	 */
	public record Item(
			PermissionCode codigo, Grupo grupo, String nombre, String descripcion,
			Set<PermissionCode> requiere, Set<RoleCode> roles, PermissionScope alcance) {
	}

	private static final Set<RoleCode> AMBOS = Set.of(RoleCode.ADMINISTRATIVO, RoleCode.PROFESIONAL);
	private static final Set<RoleCode> SECRETARIA = Set.of(RoleCode.ADMINISTRATIVO);
	private static final Set<RoleCode> PROFESIONAL = Set.of(RoleCode.PROFESIONAL);

	private static final List<Item> CATALOGO = List.of(
			item(PermissionCode.TURNO_READ, Grupo.AGENDA, "Ver la agenda y los turnos",
					"La agenda de la sede, la recepción del día y el calendario.", AMBOS),
			item(PermissionCode.TURNO_MANAGE, Grupo.AGENDA, "Dar, mover y cancelar turnos",
					"En la agenda de cualquier profesional de la sede.", AMBOS,
					PermissionCode.TURNO_READ),
			item(PermissionCode.TURNO_SOBRETURNO, Grupo.AGENDA, "Dar sobreturnos",
					"Turnos por encima del cupo, dentro del tope de la sede.", SECRETARIA,
					PermissionCode.TURNO_MANAGE),
			item(PermissionCode.AGENDA_EXCEPCIONES, Grupo.AGENDA, "Cargar bloqueos y licencias",
					"En la agenda de cualquier profesional de la sede.", AMBOS, PermissionCode.TURNO_READ),
			item(PermissionCode.AGENDA_HORARIO, Grupo.AGENDA, "Cambiar el horario habitual de los profesionales",
					"Los días y horas en que atiende cada profesional.", SECRETARIA, PermissionCode.TURNO_READ),

			item(PermissionCode.PACIENTE_READ, Grupo.PACIENTES, "Buscar pacientes y ver su ficha",
					"Datos personales, coberturas y Pagos y saldos.", AMBOS),
			item(PermissionCode.PACIENTE_MANAGE, Grupo.PACIENTES, "Dar de alta y editar pacientes",
					"Datos personales, coberturas y documentos.", AMBOS, PermissionCode.PACIENTE_READ),
			item(PermissionCode.HC_DECLARAR, Grupo.PACIENTES, "Cargar los datos declarados por el paciente",
					"La ficha de ingreso: lo que el paciente cuenta o trae. No da acceso a la historia clínica.",
					AMBOS, PermissionCode.PACIENTE_READ),

			item(PermissionCode.HC_READ, Grupo.ATENCION, "Ver la historia clínica",
					"Casos, evoluciones y atenciones anteriores.", PROFESIONAL),
			item(PermissionCode.HC_WRITE, Grupo.ATENCION, "Escribir en la historia clínica y abrir casos", null,
					PROFESIONAL, PermissionCode.HC_READ),
			item(PermissionCode.SESION_REGISTER, Grupo.ATENCION, "Registrar atenciones", null,
					PROFESIONAL, PermissionCode.HC_READ),
			item(PermissionCode.SESION_AMEND, Grupo.ATENCION, "Corregir atenciones cerradas",
					"Enmiendas con motivo, dentro de la ventana que fija el centro.", PROFESIONAL,
					PermissionCode.SESION_REGISTER),
			item(PermissionCode.EVOLUCION_SUGERIR, Grupo.ATENCION, "Ver sugerencias de evolución",
					"Sugerencias de la inteligencia artificial con respaldo de la biblioteca.", PROFESIONAL,
					PermissionCode.HC_READ),

			item(PermissionCode.COBRO_REGISTER, Grupo.CAJA, "Registrar cobros",
					"Cobrar a un paciente e imputar el pago a lo pendiente.", AMBOS),
			item(PermissionCode.CAJA_OPERATE, Grupo.CAJA, "Abrir, operar y cerrar la caja",
					"Movimientos, egresos y arqueo.", AMBOS),

			item(PermissionCode.CONVENIO_READ, Grupo.COBERTURAS, "Ver obras sociales, coberturas y aranceles", null,
					AMBOS),
			item(PermissionCode.CATALOGO_READ, Grupo.COBERTURAS, "Ver el catálogo de prácticas", null, AMBOS),

			item(PermissionCode.CLASE_READ, Grupo.CLASES, "Ver las clases", null, AMBOS),
			item(PermissionCode.CLASE_MANAGE, Grupo.CLASES, "Armar y modificar clases", null, AMBOS,
					PermissionCode.CLASE_READ),
			item(PermissionCode.INSCRIPCION_READ, Grupo.CLASES, "Ver los inscriptos", null, AMBOS,
					PermissionCode.CLASE_READ),
			item(PermissionCode.INSCRIPCION_MANAGE, Grupo.CLASES, "Inscribir y dar de baja", null, AMBOS,
					PermissionCode.INSCRIPCION_READ),
			item(PermissionCode.ASISTENCIA_MANAGE, Grupo.CLASES, "Tomar asistencia", null, AMBOS,
					PermissionCode.CLASE_READ),
			item(PermissionCode.PRODUCTO_READ, Grupo.CLASES, "Ver los packs y abonos a la venta", null, AMBOS),
			item(PermissionCode.PASE_READ, Grupo.CLASES, "Ver los pases y abonos de los pacientes", null, AMBOS),
			item(PermissionCode.PASE_MANAGE, Grupo.CLASES, "Vender pases y abonos", null, AMBOS,
					PermissionCode.PASE_READ, PermissionCode.PRODUCTO_READ),

			item(PermissionCode.REPORTE_READ, Grupo.REPORTES, "Ver reportes",
					"Lo operativo y la caja, sin contenido clínico.", AMBOS),

			item(PermissionCode.COLABORADOR_READ, Grupo.EQUIPO, "Ver el equipo del centro", null, AMBOS),
			item(PermissionCode.ESPACIO_READ, Grupo.EQUIPO, "Ver boxes y salas", null, AMBOS),

			item(PermissionCode.ASISTENTE_USE, Grupo.IA, "Usar el asistente",
					"Solo si el centro tiene el asistente prendido.", AMBOS),
			item(PermissionCode.ASISTENTE_ACCIONES, Grupo.IA, "Pedirle acciones al asistente",
					"Siempre con confirmación antes de hacer algo.", AMBOS, PermissionCode.ASISTENTE_USE),
			item(PermissionCode.DICTADO_USE, Grupo.IA, "Dictar por voz", null, AMBOS),
			item(PermissionCode.BIBLIOTECA_CONSULTAR, Grupo.IA, "Consultar la biblioteca", null, AMBOS));

	private static final Map<PermissionCode, Item> POR_CODIGO = porCodigo();

	/** Donde el profesional recibe el permiso con alcance propio, la ayuda lo dice así. */
	private static final Map<PermissionCode, String> DESCRIPCION_DEL_PROFESIONAL = Map.of(
			PermissionCode.TURNO_MANAGE, "Solo los de su propia agenda.",
			PermissionCode.AGENDA_EXCEPCIONES, "Solo en su propia agenda.",
			PermissionCode.REPORTE_READ, "Solo su propia actividad.");

	private PlantillaDePermisos() {
		// Catalogo estatico.
	}

	/** Si el rol tiene plantilla configurable. */
	public static boolean configurable(RoleCode rol) {
		return rol == RoleCode.ADMINISTRATIVO || rol == RoleCode.PROFESIONAL;
	}

	/** Los permisos que se pueden marcar para el rol, en el orden en que se muestran. */
	public static List<Item> itemsDe(RoleCode rol) {
		return CATALOGO.stream().filter(i -> i.roles().contains(rol)).toList();
	}

	/** La ayuda del permiso tal como la lee quien configura ese rol. */
	public static String descripcion(RoleCode rol, Item item) {
		return rol == RoleCode.PROFESIONAL
				? DESCRIPCION_DEL_PROFESIONAL.getOrDefault(item.codigo(), item.descripcion())
				: item.descripcion();
	}

	public static Optional<Item> item(RoleCode rol, PermissionCode codigo) {
		return Optional.ofNullable(POR_CODIGO.get(codigo)).filter(i -> i.roles().contains(rol));
	}

	/**
	 * Los permisos que rigen para el rol en un centro.
	 *
	 * <p>Parte de la base, quita todos los configurables y vuelve a poner los marcados. Lo que no es
	 * configurable queda exactamente como en la base, haya o no plantilla.
	 *
	 * @param marcados lo que el centro guardo, o vacio si nunca la edito (rige la base)
	 */
	public static Map<PermissionCode, PermissionScope> aplicar(RoleCode rol, Optional<Set<PermissionCode>> marcados) {
		Map<PermissionCode, PermissionScope> base = RolePermissions.baseOf(rol);
		if (marcados.isEmpty() || !configurable(rol)) {
			return base;
		}
		Map<PermissionCode, PermissionScope> rige = base.isEmpty()
				? new EnumMap<>(PermissionCode.class)
				: new EnumMap<>(base);
		for (Item item : itemsDe(rol)) {
			rige.remove(item.codigo());
		}
		for (PermissionCode codigo : marcados.get()) {
			item(rol, codigo).ifPresent(i -> rige.put(codigo, base.getOrDefault(codigo, i.alcance())));
		}
		return Collections.unmodifiableMap(rige);
	}

	/** Los configurables que el rol tiene por base: la plantilla por defecto. */
	public static Set<PermissionCode> porDefecto(RoleCode rol) {
		Set<PermissionCode> codigos = java.util.EnumSet.noneOf(PermissionCode.class);
		itemsDe(rol).stream()
				.map(Item::codigo)
				.filter(c -> RolePermissions.baseOf(rol).containsKey(c))
				.forEach(codigos::add);
		return codigos;
	}

	/**
	 * Lo que impide guardar una seleccion, en palabras de la pantalla. Vacio si se puede guardar.
	 */
	public static List<String> problemas(RoleCode rol, Set<PermissionCode> marcados) {
		List<String> problemas = new ArrayList<>();
		for (PermissionCode codigo : marcados) {
			Optional<Item> item = item(rol, codigo);
			if (item.isEmpty()) {
				problemas.add("El permiso " + codigo.code() + " no se puede configurar para este rol");
				continue;
			}
			for (PermissionCode requerido : item.get().requiere()) {
				if (!marcados.contains(requerido)) {
					problemas.add("\"" + item.get().nombre() + "\" necesita \""
							+ item(rol, requerido).map(Item::nombre).orElse(requerido.code()) + "\"");
				}
			}
		}
		return problemas;
	}

	private static Item item(
			PermissionCode codigo, Grupo grupo, String nombre, String descripcion, Set<RoleCode> roles,
			PermissionCode... requiere) {
		PermissionScope alcance = grupo == Grupo.IA ? PermissionScope.ORGANIZACION : PermissionScope.CONSULTORIO;
		return new Item(codigo, grupo, nombre, descripcion, Set.of(requiere), roles, alcance);
	}

	private static Map<PermissionCode, Item> porCodigo() {
		Map<PermissionCode, Item> mapa = new EnumMap<>(PermissionCode.class);
		CATALOGO.forEach(i -> {
			if (mapa.put(i.codigo(), i) != null) {
				throw new IllegalStateException("Permiso repetido en la plantilla: " + i.codigo());
			}
		});
		return Collections.unmodifiableMap(mapa);
	}
}
