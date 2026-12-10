package com.akine.assistant.application;

import com.akine.clinical.api.dto.FichaDeIngresoRequest;
import com.akine.clinical.domain.ActividadFisica;
import com.akine.clinical.domain.EnfermedadDeIngreso;
import com.akine.clinical.domain.TipoAntecedente;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code assistant} no puede importar {@code clinical}, asi que copia sus catalogos y limites. Este test
 * falla si se apartan de los de {@code clinical}.
 */
class CatalogoDeLaFichaTest {

	@Test
	void los_tipos_de_antecedente_son_los_de_clinical() {
		assertThat(CatalogoDeLaFicha.TIPOS_DE_ANTECEDENTE)
				.containsExactlyInAnyOrderElementsOf(Arrays.stream(TipoAntecedente.values()).map(Enum::name).toList());
	}

	@Test
	void las_actividades_son_las_de_clinical() {
		assertThat(CatalogoDeLaFicha.ACTIVIDADES)
				.containsExactlyInAnyOrderElementsOf(Arrays.stream(ActividadFisica.values()).map(Enum::name).toList());
	}

	@Test
	void los_codigos_de_condicion_son_los_de_clinical() {
		assertThat(CatalogoDeLaFicha.CONDICIONES_CON_CODIGO).containsExactlyInAnyOrderElementsOf(
				Arrays.stream(EnfermedadDeIngreso.values()).map(Enum::name).toList());
	}

	@Test
	void los_rangos_son_los_de_la_ficha_de_ingreso() throws Exception {
		var peso = FichaDeIngresoRequest.class.getRecordComponents()[1];
		var altura = FichaDeIngresoRequest.class.getRecordComponents()[2];
		var detalle = FichaDeIngresoRequest.class.getRecordComponents()[4];
		assertThat(peso.getName()).isEqualTo("pesoKg");
		assertThat(altura.getName()).isEqualTo("alturaCm");
		assertThat(detalle.getName()).isEqualTo("detalle");

		assertThat(peso.getAccessor().getAnnotation(DecimalMin.class).value())
				.isEqualTo(String.valueOf(CatalogoDeLaFicha.PESO_MIN));
		assertThat(peso.getAccessor().getAnnotation(DecimalMax.class).value())
				.isEqualTo(String.valueOf(CatalogoDeLaFicha.PESO_MAX));
		assertThat(peso.getAccessor().getAnnotation(Digits.class).fraction()).isEqualTo(CatalogoDeLaFicha.DECIMALES_MAX);
		assertThat(altura.getAccessor().getAnnotation(DecimalMin.class).value())
				.isEqualTo(String.valueOf(CatalogoDeLaFicha.ALTURA_MIN));
		assertThat(altura.getAccessor().getAnnotation(DecimalMax.class).value())
				.isEqualTo(String.valueOf(CatalogoDeLaFicha.ALTURA_MAX));
		assertThat(altura.getAccessor().getAnnotation(Digits.class).fraction()).isEqualTo(CatalogoDeLaFicha.DECIMALES_MAX);
		assertThat(detalle.getAccessor().getAnnotation(Size.class).max()).isEqualTo(CatalogoDeLaFicha.DETALLE_MAX);
	}

	@Test
	void los_sinonimos_cubren_cada_condicion_y_cada_raiz_esta_sin_tildes() {
		assertThat(CatalogoDeLaFicha.SINONIMOS_DE_CONDICION.keySet())
				.containsExactlyInAnyOrderElementsOf(CatalogoDeLaFicha.CONDICIONES_CON_CODIGO);
		assertThat(CatalogoDeLaFicha.RAICES_DE_TIPICAS.keySet())
				.containsExactlyInAnyOrderElementsOf(CatalogoDeLaFicha.CONDICIONES_TIPICAS);
		java.util.stream.Stream.concat(CatalogoDeLaFicha.SINONIMOS_DE_CONDICION.values().stream(),
				CatalogoDeLaFicha.RAICES_DE_TIPICAS.values().stream()).flatMap(List::stream)
				.forEach(raiz -> assertThat(raiz).isEqualTo(TextoDeDictado.sinTildes(raiz)).isNotBlank());
	}

	@Test
	void los_codigos_de_condicion_con_sinonimos_son_los_de_clinical() {
		assertThat(CatalogoDeLaFicha.SINONIMOS_DE_CONDICION.keySet()).containsExactlyInAnyOrderElementsOf(
				Arrays.stream(EnfermedadDeIngreso.values()).map(Enum::name).toList());
	}
}
