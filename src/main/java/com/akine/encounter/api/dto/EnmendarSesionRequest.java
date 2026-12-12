package com.akine.encounter.api.dto;

import com.akine.encounter.domain.ContenidoDeSesion;
import com.akine.encounter.domain.Evolucion;
import com.akine.encounter.domain.Lateralidad;
import com.akine.encounter.domain.ActividadEnmendada;
import com.akine.encounter.domain.LateralidadMedicion;
import com.akine.encounter.domain.MedicionEnmendada;
import com.akine.encounter.domain.ProximaConducta;
import com.akine.encounter.domain.Tolerancia;
import com.akine.encounter.domain.TratamientoAplicado;
import com.akine.encounter.domain.TratamientoEnmendado;
import com.akine.encounter.domain.ValorMedido;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * La enmienda de una sesion cerrada (RF-M14-010).
 *
 * <h2>Lo que este record NO tiene es la mitad del diseño</h2>
 *
 * <p>No hay {@code asistencia}, no hay {@code numeroSesion}, no hay {@code numeroEnCaso} y no hay
 * {@code modo}. No se rechazan con una validacion: <b>no se pueden expresar</b>. Un servicio
 * disciplinado que valide "este campo no se toca" funciona hasta que alguien agrega un camino de
 * escritura; un tipo que no tiene el campo funciona siempre.
 *
 * <h2>El motivo es obligatorio, y se valida dos veces a proposito</h2>
 *
 * <p>Aca con {@code @NotBlank}, que da un 400 {@code validation-error} con el campo señalado, y
 * otra vez en el dominio, que da un 400 {@code enmienda-sin-motivo}. La de aca es comodidad para
 * el formulario; la del dominio es la que vale, porque ningun camino de escritura —ni uno futuro
 * que no pase por este endpoint— puede construir una enmienda sin motivo.
 *
 * <p>RN-M14-006 no prohibe corregir una sesion cerrada: prohibe corregirla <b>silenciosamente</b>.
 * Sin motivo, una enmienda es indistinguible de una correccion de tipeo.
 */
@Schema(
		name = "EnmendarSesion",
		description = "Correccion de una sesion cerrada. Escribe una version nueva; la anterior "
				+ "queda intacta y consultable. **No puede cambiar la asistencia ni los "
				+ "correlativos**: eso no es una enmienda clinica.")
public record EnmendarSesionRequest(

		@Schema(description = "Lo que trae al paciente, en palabras del profesional. No es un diagnostico",
				example = "Dolor lumbar al agacharse, desde hace dos semanas")
		@Size(max = 500, message = "El motivo clinico no puede superar los 500 caracteres") String motivoClinico,

		@Schema(description = "Escala visual analogica, 0 a 10", example = "4")
		@Min(value = 0, message = "El dolor (EVA) no puede ser menor que 0")
		@Max(value = 10, message = "El dolor (EVA) no puede superar 10") Integer dolorEva,

		@Schema(description = "Zona corporal referida", example = "Lumbar")
		@Size(max = 120, message = "La zona del dolor no puede superar los 120 caracteres") String dolorZona,

		@Schema(description = "De que lado. **Exige zona**: \"derecha\" de que",
				allowableValues = {"IZQUIERDA", "DERECHA", "BILATERAL", "NO_APLICA"},
				example = "DERECHA")
		Lateralidad dolorLateralidad,

		@Schema(description = "Como venia respecto de la sesion anterior",
				allowableValues = {"MEJOR", "IGUAL", "PEOR", "SIN_REFERENCIA"},
				example = "MEJOR")
		Evolucion evolucion,

		@Schema(description = "Que se buscaba en esa sesion", example = "Reducir dolor en flexion")
		@Size(max = 500, message = "El objetivo de la sesion no puede superar los 500 caracteres") String objetivoSesion,

		@Schema(description = "Que no podia hacer el paciente", example = "No podia atarse los cordones")
		@Size(max = 500, message = "La limitacion funcional no puede superar los 500 caracteres") String limitacionFuncional,

		@Schema(
				description = "Que se hizo. **Sigue siendo obligatorio si el paciente asistio**: "
						+ "una enmienda no puede vaciar la nota de cierre de una prestacion que "
						+ "ocurrio, porque dejaria el registro sin nada que diga que se hizo.",
				example = "Terapia manual lumbar, ejercicios de estabilizacion, 30 minutos")
		@Size(max = 2000, message = "La nota de cierre no puede superar los 2000 caracteres") String notaDeCierre,

		@Schema(description = "Como respondio a lo realizado", example = "Alivio inmediato del dolor")
		@Size(max = 500, message = "La respuesta al tratamiento no puede superar los 500 caracteres")
		String respuestaTratamiento,

		@Schema(description = "Como tolero lo que se le hizo",
				allowableValues = {"BUENA", "REGULAR", "MALA"}, example = "BUENA")
		Tolerancia tolerancia,

		@Schema(description = "Lo que el paciente se llevo", example = "Repetir el ejercicio 2 veces por dia")
		@Size(max = 1000, message = "Las indicaciones no pueden superar los 1000 caracteres") String indicaciones,

		@Schema(description = "Que seguia",
				allowableValues = {"CONTINUA", "ALTA", "DERIVA", "REEVALUA"}, example = "CONTINUA")
		ProximaConducta proximaConducta,

		@Schema(
				description = "Los tratamientos realizados como tienen que quedar (C-6). **Lista "
						+ "completa**: un item con `tratamientoId` corrige ese tratamiento, uno sin "
						+ "`tratamientoId` agrega uno, y un tratamiento vigente que no aparece se da de "
						+ "baja con el motivo de la enmienda. **Ausente significa \"no se tocan\"**; "
						+ "lista vacia significa \"no queda ninguno\". Cada tratamiento es una "
						+ "tecnica (400 `practica-no-es-tecnica`): no se cobra ni consume "
						+ "autorizaciones. La version anterior conserva lo que habia.")
		@Valid List<TratamientoEnmiendaRequest> tratamientos,

		@Schema(
				description = "Las mediciones como tienen que quedar (C-6), identificadas por "
						+ "`definicionId` + `lateralidad`. **Lista completa**: lo que no aparece se "
						+ "quita. **Ausente significa \"no se tocan\"**. Una medicion nueva exige "
						+ "definicion activa; una existente se corrige aunque la definicion se haya "
						+ "dado de baja. La version anterior conserva los valores de antes.")
		@Valid List<MedicionEnmiendaRequest> mediciones,

		@Schema(
				description = "Los valores de las actividades del caso como tienen que quedar "
						+ "(0.239.0). **Lista completa**: la actividad que no aparece pierde su "
						+ "valor. **Ausente significa \"no se tocan\"**. Solo actividades del caso "
						+ "de la sesion")
		@Valid List<ValorDeActividadRequest> actividades,

		@Schema(
				description = "**Por que se corrige. Obligatorio.** Sin esto una enmienda es "
						+ "indistinguible de una correccion de tipeo y el historial deja de servir "
						+ "para lo unico que sirve, que es entender por que cambio el registro "
						+ "(RN-M14-006).",
				example = "Se corrigio la lateralidad: el dolor era del lado derecho",
				requiredMode = Schema.RequiredMode.REQUIRED)
		@NotBlank(message = "El motivo de la enmienda es obligatorio")
		@Size(max = 280, message = "El motivo no puede superar los 280 caracteres")
		String motivo,

		@Schema(
				description = "Version de la SESION que el cliente leyo, para el bloqueo optimista. "
						+ "Si alguien la enmendo en el medio, esto responde 409 en vez de apilar "
						+ "una version sobre un contenido que el autor nunca vio. **No es "
						+ "`ultimoNumeroVersion`.**",
				example = "5", requiredMode = Schema.RequiredMode.REQUIRED)
		@NotNull(message = "La version es obligatoria")
		@PositiveOrZero(message = "La version no puede ser negativa") Long version) {

	/**
	 * El contenido enmendado, sin la asistencia ni el modo: los pone la sesion.
	 *
	 * <p>Es <b>reemplazo completo, no parche</b>. Un campo ausente significa "queda vacio", no
	 * "dejalo como estaba": distinguir las dos cosas sobre campos que son legitimamente nulos
	 * —toda la evaluacion base lo es— no se puede expresar en JSON sin inventar un centinela. La
	 * pantalla manda el formulario completo, que es lo que ya hace al evaluar.
	 */
	@Schema(
			name = "TratamientoEnmendado",
			description = "Un tratamiento como tiene que quedar en la enmienda. Mismos campos y "
					+ "reglas que al registrarlo, mas el id del tratamiento que se corrige")
	public record TratamientoEnmiendaRequest(

			@Schema(description = "Tratamiento vigente que se corrige. **Ausente si es uno nuevo**. "
					+ "Uno que no es de esta sesion o ya estaba dado de baja es 404", example = "301")
			@Positive(message = "El tratamiento no es valido") Long tratamientoId,

			@Schema(description = "Practica realizada. Si cambia, el conjunto de practicas de la "
					+ "sesion tiene que seguir siendo el mismo", example = "41")
			@NotNull(message = "La practica es obligatoria")
			@Positive(message = "La practica no es valida") Long practicaId,

			@Schema(example = "TENS convencional")
			@Size(max = 160, message = "La tecnica no puede superar los 160 caracteres") String tecnica,

			@Schema(example = "Lumbar")
			@Size(max = 120, message = "La zona no puede superar los 120 caracteres") String zona,

			@Schema(description = "**Exige zona**",
					allowableValues = {"IZQUIERDA", "DERECHA", "BILATERAL", "NO_APLICA"},
					example = "BILATERAL")
			Lateralidad lateralidad,

			@Schema(example = "20")
			@Min(value = 1, message = "La duracion en minutos no puede ser menor que 1")
			@Max(value = 1440, message = "La duracion en minutos no puede superar 1440") Integer duracionMinutos,

			@Schema(description = "Co-atencion. Si no cambia se conserva aunque hoy no tenga "
					+ "membership vigente; si cambia, tiene que tenerla", example = "88")
			@Positive(message = "El profesional no es valido") Long profesionalMembershipId,

			@Schema(description = "Espacio realmente utilizado. Si no cambia se conserva aunque "
					+ "hoy este dado de baja", example = "12")
			@Positive(message = "El espacio no es valido") Long espacioId,

			@Schema(example = "Tolero bien")
			@Size(max = 500, message = "La observacion no puede superar los 500 caracteres") String observacion,

			@Schema(description = "Parametros tipados. Reemplazan a los anteriores")
			@Valid List<RegistrarTratamientoRequest.ParametroRequest> parametros) {

		TratamientoEnmendado aDominio() {
			return new TratamientoEnmendado(tratamientoId, new TratamientoAplicado(
					practicaId,
					tecnica,
					zona,
					lateralidad,
					duracionMinutos,
					profesionalMembershipId,
					espacioId,
					observacion,
					parametros == null
							? List.of()
							: parametros.stream()
									.map(RegistrarTratamientoRequest.ParametroRequest::aDominio)
									.toList()));
		}
	}

	@Schema(
			name = "MedicionEnmendada",
			description = "Una medicion como tiene que quedar en la enmienda. Exactamente uno de "
					+ "los tres valores, segun el tipo de la definicion")
	public record MedicionEnmiendaRequest(

			@Schema(description = "Medida del catalogo", example = "7")
			@NotNull(message = "La definicion es obligatoria")
			@Positive(message = "La definicion no es valida") Long definicionId,

			@Schema(description = "Lado. Ausente es `NO_APLICA`",
					allowableValues = {"IZQUIERDA", "DERECHA", "NO_APLICA"}, example = "DERECHA")
			LateralidadMedicion lateralidad,

			@Schema(example = "92.5") BigDecimal valorNumerico,

			@Schema(example = "Marcha antalgica")
			@Size(max = 500, message = "El valor de texto no puede superar los 500 caracteres") String valorTexto,

			@Schema(example = "true") Boolean valorBooleano,

			@Schema(example = "Con dolor al final del rango")
			@Size(max = 280, message = "La nota no puede superar los 280 caracteres") String nota) {

		MedicionEnmendada aDominio() {
			return new MedicionEnmendada(definicionId, lateralidad,
					new ValorMedido(valorNumerico, valorTexto, valorBooleano), nota);
		}
	}

	/** Los tratamientos de la enmienda, o {@code null} si no se tocan. */
	public List<TratamientoEnmendado> tratamientosADominio() {
		return tratamientos == null
				? null
				: tratamientos.stream().map(TratamientoEnmiendaRequest::aDominio).toList();
	}

	/** Las mediciones de la enmienda, o {@code null} si no se tocan. */
	public List<MedicionEnmendada> medicionesADominio() {
		return mediciones == null
				? null
				: mediciones.stream().map(MedicionEnmiendaRequest::aDominio).toList();
	}

	/** Las actividades de la enmienda, o {@code null} si no se tocan (V96). */
	public List<ActividadEnmendada> actividadesADominio() {
		return actividades == null
				? null
				: actividades.stream().map(ValorDeActividadRequest::aDominio).toList();
	}

	public ContenidoDeSesion aDominio() {
		return new ContenidoDeSesion(
				motivoClinico, dolorEva, dolorZona, dolorLateralidad, evolucion, objetivoSesion,
				limitacionFuncional, notaDeCierre, respuestaTratamiento, tolerancia, indicaciones,
				proximaConducta);
	}
}
