package com.akine.organization.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La asignacion base por rol, comparada fila por fila contra la tabla §6 de
 * {@code docs/seguridad/matriz-permisos-minima.md}.
 *
 * <h2>Por que la tabla esta escrita aca otra vez</h2>
 *
 * <p>La duplicacion es el punto. {@link RolePermissions} es la matriz hecha codigo; esta tabla
 * es la matriz hecha fixture. Si alguien toca el mapa sin tocar la matriz —o al reves— el build
 * falla, que es la unica forma de que un documento vinculante siga siendo vinculante seis meses
 * despues. Un test que leyera el mapa para compararlo consigo mismo no probaria nada.
 *
 * <h2>Que se prueba, ademas de las celdas que conceden</h2>
 *
 * <p>Las celdas que <b>deniegan</b> se prueban con el mismo cuidado. Que
 * {@code sesion:register} no habilite nada en Fase 1 documenta que falta por diseño y no por
 * descuido; el dia que alguien lo agregue sin su modulo, este test se lo va a decir.
 */
class RolePermissionsTest {

	// =================================================================================
	// La tabla §6, celda por celda
	// =================================================================================

	@ParameterizedTest(name = "{0} tiene {1} con alcance {2}")
	@CsvSource({
			// PLATFORM_ADMIN — "Global" en toda la columna salvo la auditoria clinica, que la
			// matriz marca "Restringido (grant + soporte)": el rol mas alto del sistema tiene el
			// acceso MAS restringido a datos clinicos de un tenant, no el mas amplio (§1.3).
			"PLATFORM_ADMIN,     TENANT_MANAGE,           GLOBAL",
			// SOPORTE y no GLOBAL: la matriz §7 exige que el acceso de un PLATFORM_ADMIN a los
			// datos de un tenant sea "solo por acceso de soporte justificado y auditado", y con
			// GLOBAL el soporte era opcional. La contradiccion con §6 esta explicada en
			// RolePermissions.
			"PLATFORM_ADMIN,     TENANT_READ,             SOPORTE",
			"PLATFORM_ADMIN,     CONSULTORIO_MANAGE,      GLOBAL",
			// espacio:read entra con SOPORTE por el mismo criterio de §9.7: leer el catalogo
			// fisico de un centro ajeno no deja por si mismo ninguna fila que lo registre.
			"PLATFORM_ADMIN,     ESPACIO_READ,            SOPORTE",
			"PLATFORM_ADMIN,     COLABORADOR_MANAGE,      GLOBAL",
			"PLATFORM_ADMIN,     COLABORADOR_READ,        SOPORTE",
			// Idem: leer el rastro de un tenant sin dejar rastro de haberlo leido era el peor
			// de los agujeros, porque la auditoria es el mapa de lo que hace un cliente.
			"PLATFORM_ADMIN,     AUDITORIA_READ,          SOPORTE",
			"PLATFORM_ADMIN,     AUDITORIA_READ_CLINICA,  RESTRINGIDO",

			// ORG_ADMIN — todo con alcance de organizacion.
			"ORG_ADMIN,          TENANT_READ,             ORGANIZACION",
			// tenant:update (DP-43, U-15): editar los datos de su organizacion es SOLO suyo.
			"ORG_ADMIN,          TENANT_UPDATE,           ORGANIZACION",
			"ORG_ADMIN,          CONSULTORIO_MANAGE,      ORGANIZACION",
			"ORG_ADMIN,          ESPACIO_READ,            ORGANIZACION",
			"ORG_ADMIN,          COLABORADOR_MANAGE,      ORGANIZACION",
			"ORG_ADMIN,          COLABORADOR_READ,        ORGANIZACION",
			"ORG_ADMIN,          AUDITORIA_READ,          ORGANIZACION",

			// CONSULTORIO_ADMIN — todo acotado a SU sede.
			"CONSULTORIO_ADMIN,  CONSULTORIO_MANAGE,      CONSULTORIO",
			"CONSULTORIO_ADMIN,  ESPACIO_READ,            CONSULTORIO",
			"CONSULTORIO_ADMIN,  COLABORADOR_MANAGE,      CONSULTORIO",
			"CONSULTORIO_ADMIN,  COLABORADOR_READ,        CONSULTORIO",
			"CONSULTORIO_ADMIN,  AUDITORIA_READ,          CONSULTORIO",

			// PROFESIONAL y ADMINISTRATIVO — la lista de colaboradores de su sede y, desde el
			// 25/08/2026, el catalogo fisico de esa misma sede: sin espacio:read un profesional
			// no puede ver en que box atiende.
			"PLATFORM_ADMIN,     HC_READ,                 RESTRINGIDO",
			"PROFESIONAL,        COLABORADOR_READ,        CONSULTORIO",
			"PROFESIONAL,        ESPACIO_READ,            CONSULTORIO",
			"PROFESIONAL,        HC_READ,                 CONSULTORIO",
			"PROFESIONAL,        HC_WRITE,                CONSULTORIO",
			"ADMINISTRATIVO,     COLABORADOR_READ,        CONSULTORIO",
			"ADMINISTRATIVO,     ESPACIO_READ,            CONSULTORIO",

			// Agenda de profesionales (decision del usuario del 03/11/2026, checklist §14).
			"ORG_ADMIN,          AGENDA_HORARIO,          ORGANIZACION",
			"ORG_ADMIN,          AGENDA_EXCEPCIONES,      ORGANIZACION",
			"ORG_ADMIN,          BIBLIOTECA_MANAGE,       ORGANIZACION",
			"ORG_ADMIN,          BIBLIOTECA_CONSULTAR,    ORGANIZACION",
			"CONSULTORIO_ADMIN,  BIBLIOTECA_CONSULTAR,    ORGANIZACION",
			"PROFESIONAL,        BIBLIOTECA_CONSULTAR,    ORGANIZACION",
			"ADMINISTRATIVO,     BIBLIOTECA_CONSULTAR,    ORGANIZACION",
			"ORG_ADMIN,          ASISTENTE_USE,           ORGANIZACION",
			"CONSULTORIO_ADMIN,  ASISTENTE_USE,           ORGANIZACION",
			"ORG_ADMIN,          ASISTENTE_SQL,           ORGANIZACION",
			"CONSULTORIO_ADMIN,  ASISTENTE_SQL,           ORGANIZACION",
			"PROFESIONAL,        ASISTENTE_USE,           ORGANIZACION",
			"ADMINISTRATIVO,     ASISTENTE_USE,           ORGANIZACION",
			// M31 fase 2: sugerencias de evolucion, solo el profesional.
			"PROFESIONAL,        EVOLUCION_SUGERIR,       ORGANIZACION",
			"CONSULTORIO_ADMIN,  AGENDA_HORARIO,          CONSULTORIO",
			"CONSULTORIO_ADMIN,  AGENDA_EXCEPCIONES,      CONSULTORIO",
			"ADMINISTRATIVO,     AGENDA_EXCEPCIONES,      CONSULTORIO",
			"ADMINISTRATIVO,     TURNO_MANAGE,            CONSULTORIO",
			"PROFESIONAL,        TURNO_MANAGE,            ACTIVIDAD_PROPIA",
			"PROFESIONAL,        AGENDA_HORARIO,          ACTIVIDAD_PROPIA",
			"PROFESIONAL,        AGENDA_EXCEPCIONES,      ACTIVIDAD_PROPIA",
			"PROFESIONAL,        TURNO_READ,              CONSULTORIO"})
	@DisplayName("Cada celda que concede lo hace con el alcance que dice la matriz")
	void las_celdas_que_conceden(RoleCode rol, PermissionCode permiso, PermissionScope alcance) {
		assertThat(RolePermissions.baseScope(rol, permiso)).contains(alcance);
	}

	@ParameterizedTest(name = "{0} NO tiene {1}")
	@CsvSource({
			// ORG_ADMIN no gestiona el tenant: la matriz §4 acota su "Limitado" a editar su
			// organizacion y ver su suscripcion, y deja el cambio de plan y la suspension para
			// PLATFORM_ADMIN.
			"ORG_ADMIN,          TENANT_MANAGE",
			// M31 fase 2: sugerir es de quien atiende, no de quien administra.
			"CONSULTORIO_ADMIN,  EVOLUCION_SUGERIR",
			"ADMINISTRATIVO,     EVOLUCION_SUGERIR",
			// "No por defecto (grant)": no es base para nadie. Ponerlo aca con algun alcance
			// convertiria en implicito justo lo que la matriz define como explicito.
			"ORG_ADMIN,          AUDITORIA_READ_CLINICA",
			"CONSULTORIO_ADMIN,  AUDITORIA_READ_CLINICA",
			// CONSULTORIO_ADMIN no lee los datos del tenant.
			"CONSULTORIO_ADMIN,  TENANT_READ",
			"CONSULTORIO_ADMIN,  TENANT_MANAGE",
			// U-15: nadie mas que el ORG_ADMIN edita la organizacion, tampoco la plataforma.
			"PLATFORM_ADMIN,     TENANT_UPDATE",
			"CONSULTORIO_ADMIN,  TENANT_UPDATE",
			"PROFESIONAL,        TENANT_UPDATE",
			"ADMINISTRATIVO,     TENANT_UPDATE",
			"PACIENTE,           TENANT_UPDATE",
			// PROFESIONAL y ADMINISTRATIVO no administran nada en F1.
			"PROFESIONAL,        COLABORADOR_MANAGE",
			"PROFESIONAL,        AUDITORIA_READ",
			"PROFESIONAL,        TENANT_READ",
			"ADMINISTRATIVO,     COLABORADOR_MANAGE",
			"ADMINISTRATIVO,     AUDITORIA_READ",
			"ADMINISTRATIVO,     CONSULTORIO_MANAGE",
			"ADMINISTRATIVO,     HC_READ",
			"ADMINISTRATIVO,     HC_WRITE",
			"CONSULTORIO_ADMIN,  HC_READ",
			// La secretaria no cambia el horario habitual ni autoriza sobreturnos por base: grant.
			"ADMINISTRATIVO,     AGENDA_HORARIO",
			"ADMINISTRATIVO,     TURNO_SOBRETURNO",
			"PROFESIONAL,        TURNO_SOBRETURNO",
			"PACIENTE,           AGENDA_HORARIO",
			"PACIENTE,           AGENDA_EXCEPCIONES"})
	@DisplayName("Cada celda que deniega devuelve vacio, y vacio significa denegado")
	void las_celdas_que_deniegan(RoleCode rol, PermissionCode permiso) {
		assertThat(RolePermissions.baseScope(rol, permiso)).isEmpty();
	}

	@Test
	@DisplayName("U-15: tenant:update no se otorga por grant a ningun rol, y solo ORG_ADMIN lo tiene")
	void tenant_update_es_solo_del_org_admin() {
		for (RoleCode rol : RoleCode.values()) {
			assertThat(RolePermissions.otorgableComoGrant(rol, PermissionCode.TENANT_UPDATE))
					.as("%s no recibe tenant:update por grant", rol)
					.isFalse();
			assertThat(RolePermissions.baseScope(rol, PermissionCode.TENANT_UPDATE).isPresent())
					.as("solo ORG_ADMIN edita su organizacion; %s no", rol)
					.isEqualTo(rol == RoleCode.ORG_ADMIN);
		}
	}

	@Test
	@DisplayName("PACIENTE no tiene ningun permiso en Fase 1")
	void paciente_no_tiene_nada_en_f1() {
		// Sus celdas de la matriz —"Propio", "Propia autorizada"— viven en acciones de F3 y F4.
		assertThat(RolePermissions.baseOf(RoleCode.PACIENTE)).isEmpty();
	}

	// =================================================================================
	// Los permisos de fases futuras: probar que DENIEGAN es la mitad importante
	// =================================================================================

	@Test
	@DisplayName("`sesion:register` lo tiene el PROFESIONAL y nadie mas")
	void sesion_register_solo_el_profesional() {
		// Salio de la lista de "fases futuras" en AKINE-06.01, la etapa que creo el modulo
		// `encounter`. La matriz §2 le dice "Si" al PROFESIONAL en la fila Registrar Sesion y
		// "Segun rol clinico" al CONSULTORIO_ADMIN, o sea NO por defecto. Al resto le dice "No".
		assertThat(RolePermissions.baseScope(RoleCode.PROFESIONAL, PermissionCode.SESION_REGISTER))
				.contains(PermissionScope.CONSULTORIO);

		for (RoleCode rol : RoleCode.values()) {
			// El ORG_ADMIN carga atenciones a nombre del profesional (08/12/2026).
			if (rol == RoleCode.PROFESIONAL || rol == RoleCode.ORG_ADMIN) {
				continue;
			}
			assertThat(RolePermissions.baseScope(rol, PermissionCode.SESION_REGISTER))
					.as("%s no registra atenciones: quien no atiende no las registra", rol)
					.isEmpty();
		}
	}

	@Test
	@DisplayName("U-25: `sesion:amend` tiene el reparto de Registrar Sesion y no es otorgable")
	void sesion_amend_como_sesion_register() {
		for (RoleCode rol : RoleCode.values()) {
			assertThat(RolePermissions.baseScope(rol, PermissionCode.SESION_AMEND))
					.as("%s: mismo alcance que sesion:register", rol)
					.isEqualTo(RolePermissions.baseScope(rol, PermissionCode.SESION_REGISTER));
		}
		assertThat(RolePermissions.otorgablesComoGrant()).doesNotContain(PermissionCode.SESION_AMEND);
	}

	@Test
	@DisplayName("U-24: `sesion:reassign` lo tiene solo el CONSULTORIO_ADMIN y no es otorgable")
	void sesion_reassign_solo_el_consultorio_admin() {
		for (RoleCode rol : RoleCode.values()) {
			assertThat(RolePermissions.baseScope(rol, PermissionCode.SESION_REASSIGN))
					.as("%s", rol)
					.isEqualTo(rol == RoleCode.CONSULTORIO_ADMIN
							? java.util.Optional.of(PermissionScope.CONSULTORIO)
							: java.util.Optional.empty());
		}
		assertThat(RolePermissions.otorgablesComoGrant()).doesNotContain(PermissionCode.SESION_REASSIGN);
		// Reemplazar no es atender: el administrador no gana sesion:register por esto.
		assertThat(RolePermissions.baseScope(RoleCode.CONSULTORIO_ADMIN, PermissionCode.SESION_REGISTER))
				.isEmpty();
	}

	@Test
	@DisplayName("`caja:operate` lo tienen los tres roles administrativos, y el PROFESIONAL no")
	void caja_operate_los_tres_administrativos() {
		// Salio de la lista de "fases futuras" en AKINE-07.03, la etapa que crea la caja. La
		// matriz §2, fila Operar Caja, dice `No | Si | Si | No | Si | No`: ORG_ADMIN sobre su
		// ORGANIZACION, CONSULTORIO_ADMIN y ADMINISTRATIVO sobre SU sede.
		//
		// El PROFESIONAL queda afuera a proposito, y es la celda que mas se presta a confundir con
		// `cobro:register`: cobrar es un acto comercial; abrir, arquear y cerrar una caja es
		// responsabilidad sobre dinero fisico. Colapsarlos haria que cualquiera que pueda cobrar
		// pudiera declarar un arqueo, que es justo el control que M20 existe para tener. El
		// PLATFORM_ADMIN tampoco lo tiene: soporte mira, no opera.
		assertThat(RolePermissions.baseScope(RoleCode.ORG_ADMIN, PermissionCode.CAJA_OPERATE))
				.contains(PermissionScope.ORGANIZACION);
		assertThat(RolePermissions.baseScope(RoleCode.CONSULTORIO_ADMIN,
				PermissionCode.CAJA_OPERATE)).contains(PermissionScope.CONSULTORIO);
		assertThat(RolePermissions.baseScope(RoleCode.ADMINISTRATIVO, PermissionCode.CAJA_OPERATE))
				.contains(PermissionScope.CONSULTORIO);

		for (RoleCode rol : new RoleCode[] {RoleCode.PROFESIONAL, RoleCode.PACIENTE,
				RoleCode.PLATFORM_ADMIN}) {
			assertThat(RolePermissions.baseScope(rol, PermissionCode.CAJA_OPERATE))
					.as("%s no opera la caja: la matriz §2 le dice No en esa fila", rol)
					.isEmpty();
		}
	}

	@Test
	@DisplayName("U-04: caso:create ya no es un codigo del catalogo, se absorbio en hc:write")
	void caso_create_se_absorbio_en_hc_write() {
		// Era el ultimo permiso "de fase futura" que no tenia ningun rol. Abrir un caso siempre se
		// autorizo con hc:write, y desde G-5 eso da exactamente la fila "Crear Caso Clinico":
		// PROFESIONAL por base y CONSULTORIO_ADMIN por grant. Matriz §18.3.
		assertThat(PermissionCode.desde("caso:create")).isEmpty();
		assertThat(RolePermissions.baseScope(RoleCode.PROFESIONAL, PermissionCode.HC_WRITE))
				.contains(PermissionScope.CONSULTORIO);
		assertThat(RolePermissions.otorgableComoGrant(RoleCode.CONSULTORIO_ADMIN,
				PermissionCode.HC_WRITE)).isTrue();
	}

	@ParameterizedTest(name = "{0}: {1}")
	@DisplayName("U-07 y U-08: convenio:read, catalogo:read y catalogo:manage, celda por celda")
	@CsvSource({
			"CONVENIO_READ,   PLATFORM_ADMIN,    ",
			"CONVENIO_READ,   ORG_ADMIN,         ORGANIZACION",
			"CONVENIO_READ,   CONSULTORIO_ADMIN, CONSULTORIO",
			"CONVENIO_READ,   PROFESIONAL,       CONSULTORIO",
			"CONVENIO_READ,   ADMINISTRATIVO,    CONSULTORIO",
			"CONVENIO_READ,   PACIENTE,          ",
			"CATALOGO_READ,   PLATFORM_ADMIN,    GLOBAL",
			"CATALOGO_READ,   ORG_ADMIN,         ORGANIZACION",
			"CATALOGO_READ,   CONSULTORIO_ADMIN, CONSULTORIO",
			"CATALOGO_READ,   PROFESIONAL,       CONSULTORIO",
			"CATALOGO_READ,   ADMINISTRATIVO,    CONSULTORIO",
			"CATALOGO_READ,   PACIENTE,          ",
			"CATALOGO_MANAGE, PLATFORM_ADMIN,    GLOBAL",
			"CATALOGO_MANAGE, ORG_ADMIN,         ORGANIZACION",
			"CATALOGO_MANAGE, CONSULTORIO_ADMIN, CONSULTORIO",
			"CATALOGO_MANAGE, PROFESIONAL,       ",
			"CATALOGO_MANAGE, ADMINISTRATIVO,    ",
			"CATALOGO_MANAGE, PACIENTE,          "})
	void los_permisos_de_la_propuesta_recomendada(
			PermissionCode permiso, RoleCode rol, PermissionScope alcance) {
		if (alcance == null) {
			assertThat(RolePermissions.baseScope(rol, permiso)).isEmpty();
		} else {
			assertThat(RolePermissions.baseScope(rol, permiso)).contains(alcance);
		}
		assertThat(RolePermissions.otorgablesComoGrant())
				.as("ninguno es otorgable por grant")
				.doesNotContain(permiso);
	}

	// =================================================================================
	// Grants
	// =================================================================================

	@Test
	@DisplayName("Los permisos otorgables como grant son los cuatro que la matriz declara")
	void los_grants_declarados() {
		// Cualquier otro codigo se rechaza con 400 en vez de escribir una fila que el evaluador
		// nunca va a mirar.
		//
		// `auditoria:read-clinica` es el "No por defecto (grant)" de la matriz §6 y fue el unico
		// hasta AKINE-03.01. `paciente:manage` entra ahi porque la matriz §4 le dice al
		// PROFESIONAL "Segun permiso": no lo tiene por base y se le concede por grant explicito.
		// Sin esa entrada, esa celda de la matriz no tendria ninguna forma de cumplirse.
		//
		// `hc:read` y `hc:write` entran en AKINE-04.01, por las celdas "No por defecto" del
		// ORG_ADMIN y "Segun rol clinico" del CONSULTORIO_ADMIN en las dos filas de Historia
		// Clinica. La habilitacion profesional vigente que "Segun rol clinico" pide ademas no se
		// evalua todavia: el grant es la mitad implementable.
		assertThat(RolePermissions.otorgablesComoGrant())
				.containsExactlyInAnyOrder(
						PermissionCode.AUDITORIA_READ_CLINICA,
						PermissionCode.PACIENTE_MANAGE,
						PermissionCode.HC_READ,
						PermissionCode.HC_WRITE,
						// Agenda de profesionales (03/11/2026): ampliar al profesional, y horario y
						// sobreturno para la secretaria.
						PermissionCode.AGENDA_HORARIO,
						PermissionCode.AGENDA_EXCEPCIONES,
						PermissionCode.TURNO_MANAGE,
						PermissionCode.TURNO_SOBRETURNO);
	}

	@Test
	@DisplayName("hc:read y hc:write quedaron cableados como la matriz seccion 2 los da")
	void los_permisos_clinicos_quedaron_cableados_en_04_01() {
		assertThat(RolePermissions.baseScope(RoleCode.PROFESIONAL, PermissionCode.HC_READ))
				.as("la matriz le dice 'Si': es quien atiende")
				.contains(PermissionScope.CONSULTORIO);
		assertThat(RolePermissions.baseScope(RoleCode.PROFESIONAL, PermissionCode.HC_WRITE))
				.contains(PermissionScope.CONSULTORIO);
		assertThat(RolePermissions.baseScope(RoleCode.PLATFORM_ADMIN, PermissionCode.HC_READ))
				.as("'Restringido': el evaluador lo deniega siempre, y esta declarado igual")
				.contains(PermissionScope.RESTRINGIDO);
		assertThat(RolePermissions.baseScope(RoleCode.ADMINISTRATIVO, PermissionCode.HC_READ))
				.as("su celda es 'Limitado' y no hay codigo de permiso que exprese ese recorte: "
						+ "cerrado hasta que exista")
				.isEmpty();
		assertThat(RolePermissions.baseScope(RoleCode.PACIENTE, PermissionCode.HC_READ))
				.as("'Propia autorizada': alcance OWN mas flag de organizacion, ninguno de los dos "
						+ "implementado")
				.isEmpty();
	}

	@Test
	@DisplayName("paciente:manage tiene la asignacion base que la matriz seccion 4 le da")
	void paciente_manage_quedo_cableado_en_03_01() {
		// Hasta AKINE-03.01 este codigo existia y no lo tenia nadie: no habia modulo que lo
		// evaluara. Ahora existe `person`, y estas cuatro celdas son la fila "Gestionar paciente"
		// de la matriz §4 leida literalmente.
		assertThat(RolePermissions.baseScope(RoleCode.PLATFORM_ADMIN, PermissionCode.PACIENTE_MANAGE))
				.as("la matriz le da 'Soporte': puede intervenir, y queda auditado como tal")
				.contains(PermissionScope.SOPORTE);
		assertThat(RolePermissions.baseScope(RoleCode.ORG_ADMIN, PermissionCode.PACIENTE_MANAGE))
				.contains(PermissionScope.ORGANIZACION);
		assertThat(RolePermissions.baseScope(
						RoleCode.CONSULTORIO_ADMIN, PermissionCode.PACIENTE_MANAGE))
				.contains(PermissionScope.CONSULTORIO);
		assertThat(RolePermissions.baseScope(
						RoleCode.ADMINISTRATIVO, PermissionCode.PACIENTE_MANAGE))
				.as("dar de alta y editar fichas es literalmente el trabajo del recepcionista")
				.contains(PermissionScope.CONSULTORIO);

		assertThat(RolePermissions.baseScope(RoleCode.PROFESIONAL, PermissionCode.PACIENTE_MANAGE))
				.as("la matriz le dice 'Segun permiso': por grant, nunca por base")
				.isEmpty();
		assertThat(RolePermissions.baseScope(RoleCode.PACIENTE, PermissionCode.PACIENTE_MANAGE))
				.as("su celda es 'Propio', y el alcance OWN no existe todavia en el evaluador")
				.isEmpty();
	}

	@Test
	@DisplayName("convenio:manage tiene la asignacion base que la matriz seccion 2 le da")
	void convenio_manage_quedo_cableado_en_03_03() {
		// Hasta AKINE-03.03 este codigo existia y no lo tenia nadie: no habia modulo que lo
		// evaluara. Ahora existe `contracting` (M15) y estas celdas son la fila "Administrar
		// Convenios" de la matriz §2 leida literalmente.
		assertThat(RolePermissions.baseScope(RoleCode.ORG_ADMIN, PermissionCode.CONVENIO_MANAGE))
				.contains(PermissionScope.ORGANIZACION);
		assertThat(RolePermissions.baseScope(
						RoleCode.CONSULTORIO_ADMIN, PermissionCode.CONVENIO_MANAGE))
				.contains(PermissionScope.CONSULTORIO);

		// PLATFORM_ADMIN NO lo tiene, y esa ausencia es el punto del test. Su celda dice "Catalogo
		// global", que la §3 acota a "financiadores/planes GLOBALES, nunca convenios de un
		// tenant". Ese catalogo global no existe en 03.03: darselo lo dejaria administrar los
		// financiadores de un tenant, que es exactamente lo que su celda excluye.
		assertThat(RolePermissions.baseScope(RoleCode.PLATFORM_ADMIN, PermissionCode.CONVENIO_MANAGE))
				.as("su celda es 'Catalogo global' y ese catalogo todavia no existe")
				.isEmpty();

		for (RoleCode rol : List.of(RoleCode.PROFESIONAL, RoleCode.ADMINISTRATIVO, RoleCode.PACIENTE)) {
			assertThat(RolePermissions.baseScope(rol, PermissionCode.CONVENIO_MANAGE))
					.as("la matriz le dice 'No' a %s en Administrar Convenios", rol)
					.isEmpty();
		}
	}

	@Test
	@DisplayName("reporte:read sigue la fila Ver Reportes de la matriz (G-1, DP-15)")
	void reporte_read_quedo_cableado_en_g_1() {
		// "Si" al ORG_ADMIN y al CONSULTORIO_ADMIN, con el alcance de su membership.
		assertThat(RolePermissions.baseScope(RoleCode.ORG_ADMIN, PermissionCode.REPORTE_READ))
				.contains(PermissionScope.ORGANIZACION);
		assertThat(RolePermissions.baseScope(RoleCode.CONSULTORIO_ADMIN, PermissionCode.REPORTE_READ))
				.contains(PermissionScope.CONSULTORIO);

		// "Limitado" al PROFESIONAL: solo su propia actividad (§4). No es CONSULTORIO —veria la
		// agenda de todo el equipo— ni OWN, que es el "Propio" del paciente.
		assertThat(RolePermissions.baseScope(RoleCode.PROFESIONAL, PermissionCode.REPORTE_READ))
				.contains(PermissionScope.ACTIVIDAD_PROPIA);

		// "Limitado" al ADMINISTRATIVO: operativos y caja sin contenido clinico. Lo clinico se lo
		// quita el permiso de cada seccion, no el alcance: con ACTIVIDAD_PROPIA veria cero turnos.
		assertThat(RolePermissions.baseScope(RoleCode.ADMINISTRATIVO, PermissionCode.REPORTE_READ))
				.contains(PermissionScope.CONSULTORIO);

		// "Global" al PLATFORM_ADMIN, leido con el criterio de §9.7: es lectura de datos de un
		// tenant, asi que SOPORTE.
		assertThat(RolePermissions.baseScope(RoleCode.PLATFORM_ADMIN, PermissionCode.REPORTE_READ))
				.contains(PermissionScope.SOPORTE);

		assertThat(RolePermissions.baseScope(RoleCode.PACIENTE, PermissionCode.REPORTE_READ))
				.as("la matriz le dice 'No' al PACIENTE en Ver Reportes")
				.isEmpty();
		assertThat(RolePermissions.otorgablesComoGrant())
				.as("no es otorgable: un grant ignoraria el recorte por actividad propia")
				.doesNotContain(PermissionCode.REPORTE_READ);
	}

	@ParameterizedTest(name = "{1} a {0}: otorgable = {2}")
	@DisplayName("G-5: una celda 'No' de la matriz no es otorgable por grant, aunque el codigo lo sea")
	@CsvSource({
			// Ver y editar HC: el ORG_ADMIN los tiene por base desde el 08/12/2026, y un permiso de base
			// con grant previsto sigue siendo otorgable. CONSULTORIO_ADMIN "Segun rol clinico".
			"ORG_ADMIN,         HC_READ,                true",
			"CONSULTORIO_ADMIN, HC_READ,                true",
			// ADMINISTRATIVO "Limitado" = solo metadatos; PACIENTE "Propia autorizada" = OWN.
			"ADMINISTRATIVO,    HC_READ,                false",
			"PACIENTE,          HC_READ,                false",
			// Editar HC: CONSULTORIO_ADMIN "No por defecto"; ADMINISTRATIVO y
			// PACIENTE son "No".
			"CONSULTORIO_ADMIN, HC_WRITE,               true",
			"ORG_ADMIN,         HC_WRITE,               true",
			"ADMINISTRATIVO,    HC_WRITE,               false",
			"PACIENTE,          HC_WRITE,               false",
			// Gestionar paciente: PROFESIONAL "Segun permiso"; PACIENTE "Propio" (OWN).
			"PROFESIONAL,       PACIENTE_MANAGE,        true",
			"PACIENTE,          PACIENTE_MANAGE,        false",
			// auditoria:read-clinica: §6 solo a los dos administradores.
			"ORG_ADMIN,         AUDITORIA_READ_CLINICA, true",
			"CONSULTORIO_ADMIN, AUDITORIA_READ_CLINICA, true",
			"PROFESIONAL,       AUDITORIA_READ_CLINICA, false",
			"ADMINISTRATIVO,    AUDITORIA_READ_CLINICA, false",
			"PACIENTE,          AUDITORIA_READ_CLINICA, false",
			// Redundante con la base: inocuo, se acepta.
			"PROFESIONAL,       HC_WRITE,               true",
			"ADMINISTRATIVO,    PACIENTE_MANAGE,        true",
			// Fuera del catalogo de grants: nunca, aunque el rol lo tenga por base.
			// Agenda de profesionales: horario y sobreturno a la secretaria y al profesional; ampliar
			// turno:manage y agenda:excepciones al profesional. Al paciente, nada.
			"ADMINISTRATIVO,    AGENDA_HORARIO,         true",
			"ADMINISTRATIVO,    TURNO_SOBRETURNO,       true",
			"PROFESIONAL,       AGENDA_HORARIO,         true",
			"PROFESIONAL,       TURNO_SOBRETURNO,       true",
			"PROFESIONAL,       TURNO_MANAGE,           true",
			"PROFESIONAL,       AGENDA_EXCEPCIONES,     true",
			// biblioteca:manage: solo ORG_ADMIN por la tabla base; nunca por grant.
			"PROFESIONAL,       BIBLIOTECA_MANAGE,      false",
			"ORG_ADMIN,         BIBLIOTECA_MANAGE,      false",
			"PACIENTE,          AGENDA_HORARIO,         false",
			"PACIENTE,          TURNO_SOBRETURNO,       false",
			"ORG_ADMIN,         CAJA_OPERATE,           false",
			"PLATFORM_ADMIN,    AUDITORIA_READ_CLINICA, false"
	})
	void la_celda_no_no_es_otorgable(RoleCode rol, PermissionCode permiso, boolean otorgable) {
		assertThat(RolePermissions.otorgableComoGrant(rol, permiso)).isEqualTo(otorgable);
	}

	@Test
	@DisplayName("El nombre de ACTIVIDAD_PROPIA es el que el spi publica")
	void el_nombre_de_actividad_propia_es_el_del_spi() {
		// `reporting` no puede importar este enum y compara contra la constante del spi. Si alguien
		// renombra el valor, el recorte del profesional dejaria de aplicarse en silencio.
		assertThat(PermissionScope.ACTIVIDAD_PROPIA.name())
				.isEqualTo(com.akine.organization.spi.PermissionDecision.ALCANCE_ACTIVIDAD_PROPIA);
		assertThat(PermissionScope.ACTIVIDAD_PROPIA.cubreLaOrganizacion()).isFalse();
	}

	// =================================================================================
	// Contrato de la clase
	// =================================================================================

	@Test
	@DisplayName("Un rol o un permiso nulos devuelven vacio en vez de explotar")
	void los_nulos_deniegan() {
		// Fail-closed: un evaluador que explota ante un dato faltante convierte un error de
		// programacion en un 500; uno que ante la duda concede es un agujero.
		assertThat(RolePermissions.baseScope(null, PermissionCode.TENANT_READ)).isEmpty();
		assertThat(RolePermissions.baseScope(RoleCode.ORG_ADMIN, null)).isEmpty();
		assertThat(RolePermissions.baseOf(null)).isEmpty();
	}

	@Test
	@DisplayName("La tabla es inmutable: nadie puede otorgarse un permiso en runtime")
	void la_tabla_es_inmutable() {
		var permisos = RolePermissions.baseOf(RoleCode.PROFESIONAL);
		assertThat(permisos).isNotEmpty();

		Optional<PermissionScope> antes =
				RolePermissions.baseScope(RoleCode.PROFESIONAL, PermissionCode.TENANT_MANAGE);
		assertThat(antes).isEmpty();

		org.assertj.core.api.Assertions
				.assertThatThrownBy(() -> permisos.put(
						PermissionCode.TENANT_MANAGE, PermissionScope.GLOBAL))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("El codigo textual es el contrato hacia afuera, y no cambia de forma")
	void los_codigos_textuales_son_estables() {
		// El frontend y el spi trabajan con estos textos. Renombrarlos es un cambio de contrato,
		// no un refactor.
		assertThat(PermissionCode.COLABORADOR_MANAGE.code()).isEqualTo("colaborador:manage");
		assertThat(PermissionCode.AUDITORIA_READ_CLINICA.code()).isEqualTo("auditoria:read-clinica");
		assertThat(PermissionCode.desde("tenant:read")).contains(PermissionCode.TENANT_READ);
	}

	@Test
	@DisplayName("Un codigo desconocido devuelve vacio: es un 400 del cliente, no un 500")
	void un_codigo_desconocido_no_explota() {
		assertThat(PermissionCode.desde("no:existe")).isEmpty();
		assertThat(PermissionCode.desde("")).isEmpty();
		assertThat(PermissionCode.desde(null)).isEmpty();
	}

	@Test
	@DisplayName("Solo GLOBAL y ORGANIZACION cubren la organizacion entera")
	void que_alcances_cubren_la_organizacion() {
		assertThat(PermissionScope.GLOBAL.cubreLaOrganizacion()).isTrue();
		assertThat(PermissionScope.ORGANIZACION.cubreLaOrganizacion()).isTrue();
		assertThat(PermissionScope.CONSULTORIO.cubreLaOrganizacion()).isFalse();
		assertThat(PermissionScope.OWN.cubreLaOrganizacion()).isFalse();
		assertThat(PermissionScope.CATALOGO.cubreLaOrganizacion()).isFalse();
		assertThat(PermissionScope.SOPORTE.cubreLaOrganizacion()).isFalse();
		assertThat(PermissionScope.RESTRINGIDO.cubreLaOrganizacion()).isFalse();
	}

	@Test
	@DisplayName("DP-47: hc:declarar es de base para el mostrador, el profesional y el dueño, sin dar hc:read")
	void hcDeclarar() {
		for (RoleCode rol : List.of(RoleCode.ADMINISTRATIVO, RoleCode.PROFESIONAL, RoleCode.CONSULTORIO_ADMIN)) {
			assertThat(RolePermissions.baseOf(rol))
					.containsEntry(PermissionCode.HC_DECLARAR, PermissionScope.CONSULTORIO);
		}
		assertThat(RolePermissions.baseOf(RoleCode.ORG_ADMIN))
				.containsEntry(PermissionCode.HC_DECLARAR, PermissionScope.ORGANIZACION)
				.containsEntry(PermissionCode.HC_READ, PermissionScope.ORGANIZACION)
				.containsEntry(PermissionCode.HC_WRITE, PermissionScope.ORGANIZACION);
		assertThat(RolePermissions.baseOf(RoleCode.ADMINISTRATIVO)).doesNotContainKey(PermissionCode.HC_READ);
		assertThat(RolePermissions.otorgableComoGrant(RoleCode.PACIENTE, PermissionCode.HC_DECLARAR)).isFalse();
	}
}
