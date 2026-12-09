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
 * especificacion y la plantilla por defecto. Desde el 04/12/2026 (decision del usuario: "absolutamente
 * todo") el catalogo cubre cada pantalla del menu, agrupado como el menu: seccion, pantalla y permisos.
 * Incluye la administracion del centro, la auditoria y la propia configuracion de permisos; el centro
 * asume que quien recibe {@code tenant:update} puede cambiar esta plantilla. Quedan afuera:
 * <ul>
 *   <li>{@code tenant:manage}: cambiar el plan o suspender el centro es de la plataforma.</li>
 * </ul>
 *
 * <p>Desde el 05/12/2026 (decision del usuario: "deja que yo como admin pueda dar permisos, me hago
 * cargo") los dos roles ven el catalogo entero, lo clinico incluido: {@code hc:read}, {@code hc:write},
 * {@code sesion:*}, {@code evolucion:sugerir} y {@code auditoria:read-clinica} se le pueden marcar
 * tambien a la secretaria. La plantilla por defecto no cambia: la secretaria arranca sin nada
 * clinico, como dice la matriz §2. Los permisos adicionales por persona siguen la tabla de
 * {@link RolePermissions#otorgableComoGrant}.
 *
 * <p>Lo que un permiso agregado concede hereda el alcance de la membership: la sede, o el centro
 * entero para las puertas de IA. Para el profesional, turnos, agenda y reportes que ya tenia por
 * base conservan su alcance angosto ({@code ACTIVIDAD_PROPIA}: solo lo suyo); ampliarlo a la sede
 * sigue siendo un grant por persona.
 */
public final class PlantillaDePermisos {

	/** Grupo del menu lateral, primer nivel del arbol de la pantalla (04/12/2026). */
	public enum Seccion {
		AGENDA("Agenda"),
		ATENCION("Atención"),
		IA("Inteligencia artificial"),
		PACIENTES("Pacientes"),
		ACTIVIDADES("Clases"),
		ECONOMIA("Economía"),
		PRACTICAS("Prácticas y clases"),
		COBERTURAS("Coberturas"),
		ESPACIOS("Espacios y horarios"),
		CONFIGURACION("Configuración");

		private final String nombre;

		Seccion(String nombre) {
			this.nombre = nombre;
		}

		public String nombre() {
			return nombre;
		}
	}

	/** Pantalla del menu en la que se agrupa un permiso, en el orden en que se muestra. */
	public enum Grupo {
		AGENDA(Seccion.AGENDA, "Agenda y turnos"),
		ATENCION(Seccion.ATENCION, "Historia clínica y atención"),
		ASISTENTE(Seccion.IA, "Asistente de datos"),
		DICTADO(Seccion.IA, "Dictado por voz"),
		CONSULTA(Seccion.IA, "Consultar bibliografía"),
		BIBLIOTECA(Seccion.IA, "Bibliografía de la IA"),
		PACIENTES(Seccion.PACIENTES, "Pacientes"),
		CLASES(Seccion.ACTIVIDADES, "Clases"),
		ASISTENCIA(Seccion.ACTIVIDADES, "Inscripciones y asistencia"),
		PASES(Seccion.ACTIVIDADES, "Packs, pases y abonos"),
		CAJA(Seccion.ECONOMIA, "Caja, egresos y honorarios"),
		COBROS(Seccion.ECONOMIA, "Cobros y presentaciones"),
		REPORTES(Seccion.ECONOMIA, "Reportes"),
		COBERTURAS(Seccion.COBERTURAS, "Obras sociales y aranceles"),
		ESPACIOS(Seccion.ESPACIOS, "Espacios y boxes"),
		HORARIOS(Seccion.ESPACIOS, "Horarios de profesionales"),
		ORGANIZACION(Seccion.CONFIGURACION, "Organización"),
		SEDES(Seccion.CONFIGURACION, "Sedes"),
		EQUIPO(Seccion.CONFIGURACION, "Colaboradores"),
		// El catálogo clínico se mudó a Configuración en el menú (08/12/2026).
		PRACTICAS(Seccion.CONFIGURACION, "Catálogo clínico"),
		AUDITORIA(Seccion.CONFIGURACION, "Auditoría");

		private final Seccion seccion;
		private final String nombre;

		Grupo(Seccion seccion, String nombre) {
			this.seccion = seccion;
			this.nombre = nombre;
		}

		public Seccion seccion() {
			return seccion;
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

	/**
	 * Permisos que valen para todo el centro y no para una sede: se conceden con alcance de
	 * organizacion. Los demas, con el de la sede de la membership.
	 */
	private static final Set<PermissionCode> DE_TODO_EL_CENTRO = Set.of(
			PermissionCode.TENANT_READ, PermissionCode.TENANT_UPDATE, PermissionCode.CONSULTORIO_MANAGE,
			PermissionCode.COLABORADOR_MANAGE, PermissionCode.CONVENIO_MANAGE, PermissionCode.CATALOGO_MANAGE,
			PermissionCode.PRODUCTO_MANAGE, PermissionCode.BIBLIOTECA_MANAGE, PermissionCode.AUDITORIA_READ,
			PermissionCode.AUDITORIA_READ_CLINICA, PermissionCode.ASISTENTE_SQL);

	private static final List<Item> CATALOGO = List.of(
			item(PermissionCode.TURNO_READ, Grupo.AGENDA, "Ver la agenda y los turnos",
					"La agenda de la sede, la recepción del día y el calendario.", AMBOS),
			item(PermissionCode.TURNO_MANAGE, Grupo.AGENDA, "Dar, mover y cancelar turnos",
					"En la agenda de cualquier profesional de la sede.", AMBOS,
					PermissionCode.TURNO_READ),
			item(PermissionCode.TURNO_SOBRETURNO, Grupo.AGENDA, "Dar sobreturnos",
					"Turnos por encima del cupo, dentro del tope de la sede.", AMBOS,
					PermissionCode.TURNO_MANAGE),
			item(PermissionCode.AGENDA_EXCEPCIONES, Grupo.AGENDA, "Cargar bloqueos y licencias",
					"En la agenda de cualquier profesional de la sede.", AMBOS, PermissionCode.TURNO_READ),

			item(PermissionCode.HC_READ, Grupo.ATENCION, "Ver la historia clínica",
					"Casos, evoluciones y atenciones anteriores.", AMBOS),
			item(PermissionCode.HC_WRITE, Grupo.ATENCION, "Escribir en la historia clínica y abrir casos", null,
					AMBOS, PermissionCode.HC_READ),
			item(PermissionCode.SESION_REGISTER, Grupo.ATENCION, "Registrar atenciones",
					"También «Atender sin turno».", AMBOS, PermissionCode.HC_READ),
			item(PermissionCode.SESION_AMEND, Grupo.ATENCION, "Corregir atenciones cerradas",
					"Enmiendas con motivo, dentro de la ventana que fija el centro.", AMBOS,
					PermissionCode.SESION_REGISTER),
			item(PermissionCode.SESION_REASSIGN, Grupo.ATENCION, "Pasar una atención a otro profesional",
					"Cuando quien la abrió no puede terminarla.", AMBOS, PermissionCode.SESION_REGISTER),
			item(PermissionCode.EVOLUCION_SUGERIR, Grupo.ATENCION, "Ver sugerencias de evolución",
					"Sugerencias de la inteligencia artificial con respaldo de la biblioteca.", AMBOS,
					PermissionCode.HC_READ),

			item(PermissionCode.ASISTENTE_USE, Grupo.ASISTENTE, "Usar el asistente",
					"Solo si el centro tiene el asistente prendido.", AMBOS),
			item(PermissionCode.ASISTENTE_ACCIONES, Grupo.ASISTENTE, "Pedirle acciones al asistente",
					"Siempre con confirmación antes de hacer algo.", AMBOS, PermissionCode.ASISTENTE_USE),
			item(PermissionCode.ASISTENTE_SQL, Grupo.ASISTENTE, "Consultas libres sobre los datos del centro",
					"El asistente arma la consulta sobre las vistas del centro, sin datos clínicos.", AMBOS,
					PermissionCode.ASISTENTE_USE),
			item(PermissionCode.DICTADO_USE, Grupo.DICTADO, "Dictar por voz",
					"El micrófono en los textos y en el asistente.", AMBOS),
			item(PermissionCode.BIBLIOTECA_CONSULTAR, Grupo.CONSULTA, "Consultar la biblioteca", null, AMBOS),
			item(PermissionCode.BIBLIOTECA_MANAGE, Grupo.BIBLIOTECA, "Subir, reemplazar y quitar libros", null,
					AMBOS, PermissionCode.BIBLIOTECA_CONSULTAR),

			item(PermissionCode.PACIENTE_READ, Grupo.PACIENTES, "Buscar pacientes y ver su ficha",
					"Datos personales, coberturas y Pagos y saldos.", AMBOS),
			item(PermissionCode.PACIENTE_MANAGE, Grupo.PACIENTES, "Dar de alta y editar pacientes",
					"Datos personales, coberturas y documentos.", AMBOS, PermissionCode.PACIENTE_READ),
			item(PermissionCode.HC_DECLARAR, Grupo.PACIENTES, "Cargar los datos declarados por el paciente",
					"La ficha de ingreso: lo que el paciente cuenta o trae. No da acceso a la historia clínica.",
					AMBOS, PermissionCode.PACIENTE_READ),

			item(PermissionCode.CLASE_READ, Grupo.CLASES, "Ver las clases", null, AMBOS),
			item(PermissionCode.CLASE_MANAGE, Grupo.CLASES, "Armar y modificar clases", null, AMBOS,
					PermissionCode.CLASE_READ),
			item(PermissionCode.INSCRIPCION_READ, Grupo.ASISTENCIA, "Ver los inscriptos", null, AMBOS,
					PermissionCode.CLASE_READ),
			item(PermissionCode.INSCRIPCION_MANAGE, Grupo.ASISTENCIA, "Inscribir y dar de baja", null, AMBOS,
					PermissionCode.INSCRIPCION_READ),
			item(PermissionCode.ASISTENCIA_MANAGE, Grupo.ASISTENCIA, "Tomar asistencia", null, AMBOS,
					PermissionCode.CLASE_READ),
			item(PermissionCode.PRODUCTO_READ, Grupo.PASES, "Ver los packs y abonos a la venta", null, AMBOS),
			item(PermissionCode.PRODUCTO_MANAGE, Grupo.PASES, "Crear y cambiar packs y abonos",
					"Qué se vende, a qué precio y con qué vencimiento.", AMBOS, PermissionCode.PRODUCTO_READ),
			item(PermissionCode.PASE_READ, Grupo.PASES, "Ver los pases y abonos de los pacientes", null, AMBOS),
			item(PermissionCode.PASE_MANAGE, Grupo.PASES, "Vender pases y abonos", null, AMBOS,
					PermissionCode.PASE_READ, PermissionCode.PRODUCTO_READ),
			item(PermissionCode.PASE_ADJUST, Grupo.PASES, "Ajustar el saldo de un pase",
					"Sumar o quitar clases con motivo.", AMBOS, PermissionCode.PASE_MANAGE),

			item(PermissionCode.CAJA_OPERATE, Grupo.CAJA, "Abrir, operar y cerrar la caja",
					"Movimientos, egresos, honorarios y arqueo.", AMBOS),
			item(PermissionCode.COBRO_REGISTER, Grupo.COBROS, "Registrar cobros y presentaciones",
					"Cobrar a un paciente, imputar el pago y armar las liquidaciones a las obras sociales.", AMBOS),
			item(PermissionCode.REPORTE_READ, Grupo.REPORTES, "Ver reportes",
					"Lo operativo y la caja, sin contenido clínico.", AMBOS),

			item(PermissionCode.CATALOGO_READ, Grupo.PRACTICAS, "Ver el catálogo de prácticas", null, AMBOS),
			item(PermissionCode.CATALOGO_MANAGE, Grupo.PRACTICAS, "Cargar y cambiar prácticas", null, AMBOS,
					PermissionCode.CATALOGO_READ),

			item(PermissionCode.CONVENIO_READ, Grupo.COBERTURAS, "Ver obras sociales, coberturas y aranceles", null,
					AMBOS),
			item(PermissionCode.CONVENIO_MANAGE, Grupo.COBERTURAS, "Cargar obras sociales, planes y aranceles",
					"También las reglas de cobertura y el coseguro.", AMBOS, PermissionCode.CONVENIO_READ),

			item(PermissionCode.ESPACIO_READ, Grupo.ESPACIOS, "Ver boxes y salas", null, AMBOS),
			item(PermissionCode.COLABORADOR_READ, Grupo.HORARIOS, "Ver el equipo y sus horarios", null, AMBOS),
			item(PermissionCode.AGENDA_HORARIO, Grupo.HORARIOS, "Cambiar el horario habitual de los profesionales",
					"Los días y horas en que atiende cada profesional.", AMBOS, PermissionCode.COLABORADOR_READ),

			item(PermissionCode.TENANT_READ, Grupo.ORGANIZACION, "Ver los datos y la suscripción del centro", null,
					AMBOS),
			item(PermissionCode.TENANT_UPDATE, Grupo.ORGANIZACION, "Cambiar la configuración del centro",
					"Datos, marca, recepción, inteligencia artificial, portal y estos mismos permisos.", AMBOS,
					PermissionCode.TENANT_READ),
			item(PermissionCode.CONSULTORIO_MANAGE, Grupo.SEDES, "Abrir, editar y cerrar sedes",
					"También su horario general y sus boxes.", AMBOS, PermissionCode.ESPACIO_READ),
			item(PermissionCode.COLABORADOR_MANAGE, Grupo.EQUIPO, "Invitar y desvincular colaboradores",
					"Y cambiarles el rol y los permisos adicionales.", AMBOS, PermissionCode.COLABORADOR_READ),
			item(PermissionCode.AUDITORIA_READ, Grupo.AUDITORIA, "Ver la auditoría del centro",
					"Quién hizo qué y cuándo, sin contenido clínico.", AMBOS),
			item(PermissionCode.AUDITORIA_READ_CLINICA, Grupo.AUDITORIA, "Ver los accesos a historias clínicas",
					"Quién abrió cada historia y con qué motivo.", AMBOS, PermissionCode.AUDITORIA_READ));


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

	/**
	 * Si el permiso, marcado en la plantilla, vale para todo el centro y no solo para la sede de la
	 * membership. Son los que la pantalla presenta como "de todo el centro" (datos y suscripcion,
	 * sedes, equipo, coberturas, catalogo, auditoria...).
	 */
	public static boolean esDeTodoElCentro(PermissionCode codigo) {
		return DE_TODO_EL_CENTRO.contains(codigo);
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
		PermissionScope alcance = grupo.seccion() == Seccion.IA || DE_TODO_EL_CENTRO.contains(codigo)
				? PermissionScope.ORGANIZACION
				: PermissionScope.CONSULTORIO;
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
