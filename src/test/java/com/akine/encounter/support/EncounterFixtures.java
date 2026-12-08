package com.akine.encounter.support;

import com.akine.testsupport.InsertarConId;
import com.akine.encounter.application.OperatingActor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

/**
 * Datos sinteticos para los ITs de {@code encounter} que corren contra MySQL real.
 *
 * <p>Cada {@link Mundo} es un tenant completo y aislado —organizacion, sede, profesional con su
 * membership, historia clinica, oferta, practica, espacio y una medida del catalogo— con sufijos
 * aleatorios, asi que los tests no se pisan entre si ni dependen del orden de ejecucion.
 *
 * <p>Se inserta directo y no por los servicios, por el mismo motivo que {@code CierreConcurrenteIT}:
 * abrir una sesion por el camino normal exige turno, slot y toda la cadena de M12, que ya tiene su
 * propio test. Lo que estos ITs miden esta del lado de la sesion para adelante.
 */
public final class EncounterFixtures {

	private static final String ZONA = "America/Argentina/Cordoba";

	private final JdbcTemplate jdbc;

	public EncounterFixtures(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** Un tenant completo, con un profesional que ya puede registrar atenciones. */
	public Mundo crearMundo() {
		String sufijo = UUID.randomUUID().toString().substring(0, 8);

		long organizationId = insertar("""
				INSERT INTO organization (name, slug, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM organization WHERE slug = ?",
				new Object[]{"Centro " + sufijo, "enc-it-" + sufijo, ZONA},
				new Object[]{"enc-it-" + sufijo});

		long consultorioId = crearConsultorio(organizationId, "Sede " + sufijo);

		Miembro profesional = crearMiembro(organizationId, consultorioId, "PROFESIONAL", "prof-" + sufijo);

		String apellido = "Paciente" + sufijo;
		long personaId = insertar("""
				INSERT INTO persona (organization_id, apellido, nombre, apellido_clave, nombre_clave,
				                     active, version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', ?, 'SINTETICO', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM persona WHERE organization_id = ? AND apellido = ?",
				new Object[]{organizationId, apellido, apellido.toUpperCase()},
				new Object[]{organizationId, apellido});

		jdbc.update("""
				INSERT INTO perfil_paciente (organization_id, persona_id, activado_en, activado_por,
				                             active, version, created_at, updated_at)
				VALUES (?, ?, CURRENT_TIMESTAMP, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, personaId, profesional.cuentaId());

		long historiaClinicaId = insertar("""
				INSERT INTO historia_clinica (organization_id, persona_id, abierta_en, abierta_por,
				                              active, version, created_at, updated_at)
				VALUES (?, ?, CURRENT_TIMESTAMP, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM historia_clinica WHERE organization_id = ? AND persona_id = ?",
				new Object[]{organizationId, personaId, profesional.cuentaId()},
				new Object[]{organizationId, personaId});

		long especialidadId = insertar("""
				INSERT INTO especialidad (organization_id, codigo, name, valid_from, active, version,
				                          created_at, updated_at)
				VALUES (?, ?, ?, (CURRENT_TIMESTAMP - INTERVAL '5 years'), true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM especialidad WHERE organization_id = ? AND codigo = ?",
				new Object[]{organizationId, "ESP-" + sufijo, "Especialidad " + sufijo},
				new Object[]{organizationId, "ESP-" + sufijo});

		long practicaId = crearPractica(organizationId, especialidadId, "PR-" + sufijo, "Practica " + sufijo);

		// V83: la oferta INDIVIDUAL es la practica de la sede (tipo PRACTICA, sin servicio). La
		// tecnica de arriba es lo que se registra como tratamiento; esta es la que se cobra.
		long practicaDeOfertaId = insertar("""
				INSERT INTO practica (organization_id, especialidad_id, codigo, name, valid_from, active, tipo,
				                      version, created_at, updated_at)
				VALUES (?, ?, ?, ?, (CURRENT_TIMESTAMP - INTERVAL '5 years'), true, 'PRACTICA', 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM practica WHERE organization_id = ? AND codigo = ?",
				new Object[]{organizationId, especialidadId, "PS-" + sufijo, "Practica de sede " + sufijo},
				new Object[]{organizationId, "PS-" + sufijo});

		// El cierre cobra el arancel de la practica (V83): el mismo importe que antes salia del
		// precio de la oferta.
		jdbc.update("""
				INSERT INTO practica_arancel (organization_id, practica_id, importe, moneda, version,
				                              created_at, updated_at)
				VALUES (?, ?, 8500.00, 'ARS', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", organizationId, practicaDeOfertaId);

		long ofertaId = insertar("""
				INSERT INTO oferta_servicio_consultorio
				       (organization_id, consultorio_id, practica_id, nombre_comercial, modalidad,
				        duracion_minutos, capacidad, precio_base, moneda, admite_obra_social,
				        requiere_caso_clinico, genera_registro_clinico, requiere_profesional,
				        requiere_espacio, vigencia_desde, active, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, 'INDIVIDUAL', 60, 1, 8500.00, 'ARS', false, false, false, true, false,
				        CAST(CURRENT_DATE - INTERVAL '5 years' AS date), true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", """
				SELECT id FROM oferta_servicio_consultorio
				 WHERE organization_id = ? AND nombre_comercial = ?
				""", new Object[]{organizationId, consultorioId, practicaDeOfertaId, "Oferta " + sufijo},
				new Object[]{organizationId, "Oferta " + sufijo});

		long espacioId = crearEspacio(organizationId, consultorioId, "Box " + sufijo);

		long medicionId = insertar("""
				INSERT INTO medicion_definicion (organization_id, codigo, name, tipo, unidad, minimo,
				                                 maximo, active, version, created_at, updated_at)
				VALUES (?, ?, ?, 'NUMERICO', 'grados', 0, 180, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM medicion_definicion WHERE organization_id = ? AND codigo = ?",
				new Object[]{organizationId, "ROM-" + sufijo, "Rango articular " + sufijo},
				new Object[]{organizationId, "ROM-" + sufijo});

		return new Mundo(organizationId, consultorioId, historiaClinicaId, ofertaId, especialidadId,
				practicaId, espacioId, medicionId, profesional, sufijo, practicaDeOfertaId);
	}

	public long crearConsultorio(long organizationId, String nombre) {
		return insertar("""
				INSERT INTO consultorio (organization_id, name, timezone, active, version, created_at, updated_at)
				VALUES (?, ?, ?, true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM consultorio WHERE organization_id = ? AND name = ?",
				new Object[]{organizationId, nombre, ZONA},
				new Object[]{organizationId, nombre});
	}

	/** Una cuenta con membership vigente en la sede, con el rol indicado. */
	public Miembro crearMiembro(long organizationId, long consultorioId, String rol, String alias) {
		String email = alias + "@ejemplo.test";
		long cuentaId = insertar("""
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado, active,
				                    version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', 'DePrueba', 'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM cuenta WHERE email_normalizado = ?",
				new Object[]{email, email}, new Object[]{email});

		long membershipId = insertar("""
				INSERT INTO membership (organization_id, consultorio_id, account_id, role_code,
				                        is_founder, valid_from, estado, active, version,
				                        created_at, updated_at)
				VALUES (?, ?, ?, ?, false, (CURRENT_TIMESTAMP - INTERVAL '5 years'),
				        'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM membership WHERE organization_id = ? AND account_id = ?",
				new Object[]{organizationId, consultorioId, cuentaId, rol},
				new Object[]{organizationId, cuentaId});

		return new Miembro(cuentaId, membershipId,
				new OperatingActor(cuentaId, false, organizationId, consultorioId));
	}

	/** Una cuenta con membership vigente de alcance ORGANIZACION (sin sede), p. ej. un ORG_ADMIN. */
	public Miembro crearMiembroDeOrganizacion(long organizationId, String rol, String alias) {
		String email = alias + "@ejemplo.test";
		long cuentaId = insertar("""
				INSERT INTO cuenta (email, email_normalizado, nombre, apellido, estado, active,
				                    version, created_at, updated_at)
				VALUES (?, ?, 'Sintetico', 'DePrueba', 'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM cuenta WHERE email_normalizado = ?",
				new Object[]{email, email}, new Object[]{email});

		long membershipId = insertar("""
				INSERT INTO membership (organization_id, consultorio_id, account_id, role_code,
				                        is_founder, valid_from, estado, active, version,
				                        created_at, updated_at)
				VALUES (?, NULL, ?, ?, false, (CURRENT_TIMESTAMP - INTERVAL '5 years'),
				        'ACTIVA', true, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM membership WHERE organization_id = ? AND account_id = ?",
				new Object[]{organizationId, cuentaId, rol},
				new Object[]{organizationId, cuentaId});

		return new Miembro(cuentaId, membershipId,
				new OperatingActor(cuentaId, false, organizationId, null));
	}

	/** Una tecnica: lo que se registra como tratamiento en la atencion (turno por practica, V83). */
	public long crearPractica(long organizationId, long especialidadId, String codigo, String nombre) {
		return insertar("""
				INSERT INTO practica (organization_id, especialidad_id, codigo, name, valid_from, active, tipo,
				                      version, created_at, updated_at)
				VALUES (?, ?, ?, ?, (CURRENT_TIMESTAMP - INTERVAL '5 years'), true, 'TECNICA', 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM practica WHERE organization_id = ? AND codigo = ?",
				new Object[]{organizationId, especialidadId, codigo, nombre},
				new Object[]{organizationId, codigo});
	}

	public long crearEspacio(long organizationId, long consultorioId, String nombre) {
		return insertar("""
				INSERT INTO espacio (organization_id, consultorio_id, name, tipo, capacidad, valid_from,
				                     active, version, created_at, updated_at)
				VALUES (?, ?, ?, 'BOX', 1, (CURRENT_TIMESTAMP - INTERVAL '5 years'), true, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", "SELECT id FROM espacio WHERE organization_id = ? AND consultorio_id = ? AND name = ?",
				new Object[]{organizationId, consultorioId, nombre},
				new Object[]{organizationId, consultorioId, nombre});
	}

	/** Una sesion BORRADOR del profesional del mundo, lista para registrar o cerrar. */
	public long crearSesion(Mundo mundo) {
		return crearSesion(mundo, mundo.profesional());
	}

	/** Una sesion BORRADOR cuyo dueño es {@code duenio}, que tiene que ser miembro de la sede. */
	public long crearSesion(Mundo mundo, Miembro duenio) {
		return InsertarConId.insertar(jdbc, """
				INSERT INTO sesion (organization_id, consultorio_id, historia_clinica_id, oferta_id,
				                    profesional_membership_id, estado, iniciada_en,
				                    iniciada_por_cuenta_id, version, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, 'BORRADOR', CURRENT_TIMESTAMP, ?, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", mundo.organizationId(), mundo.consultorioId(), mundo.historiaClinicaId(),
				mundo.ofertaId(), duenio.membershipId(), duenio.cuentaId());
	}

	/** Un Caso Clinico ACTIVO en la historia del mundo, con el numero dado dentro de ella. */
	public long crearCaso(Mundo mundo, int numero) {
		return insertar("""
				INSERT INTO caso_clinico (organization_id, historia_clinica_id, numero_caso,
				                          oferta_id, oferta_consultorio_id, diagnostico_presuntivo,
				                          estado, abierto_en, abierto_por, version,
				                          created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, 'Diagnostico sintetico', 'ACTIVO', CURRENT_TIMESTAMP, ?, 0,
				        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
				""", """
				SELECT id FROM caso_clinico WHERE historia_clinica_id = ? AND numero_caso = ?
				""", new Object[]{mundo.organizationId(), mundo.historiaClinicaId(), numero,
						mundo.ofertaId(), mundo.consultorioId(), mundo.profesional().cuentaId()},
				new Object[]{mundo.historiaClinicaId(), numero});
	}

	private long insertar(String insert, String select, Object[] insertArgs, Object[] selectArgs) {
		jdbc.update(insert, insertArgs);
		return jdbc.queryForObject(select, Long.class, selectArgs);
	}

	/** Un miembro de una sede: la cuenta, su membership y el actor con el que opera. */
	public record Miembro(long cuentaId, long membershipId, OperatingActor actor) {
	}

	/** Un tenant sintetico completo. */
	public record Mundo(
			long organizationId,
			long consultorioId,
			long historiaClinicaId,
			long ofertaId,
			long especialidadId,
			long practicaId,
			long espacioId,
			long medicionDefinicionId,
			Miembro profesional,
			String sufijo,
			long practicaDeOfertaId) {

		public OperatingActor actor() {
			return profesional.actor();
		}
	}
}
