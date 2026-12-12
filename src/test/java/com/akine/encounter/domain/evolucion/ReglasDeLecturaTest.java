package com.akine.encounter.domain.evolucion;

import static org.assertj.core.api.Assertions.assertThat;

import com.akine.encounter.domain.Evolucion;
import com.akine.encounter.domain.ProximaConducta;
import com.akine.encounter.domain.Tolerancia;
import com.akine.encounter.domain.evolucion.DatosDeLectura.Actividad;
import com.akine.encounter.domain.evolucion.DatosDeLectura.Adjunto;
import com.akine.encounter.domain.evolucion.DatosDeLectura.Autorizacion;
import com.akine.encounter.domain.evolucion.DatosDeLectura.Meta;
import com.akine.encounter.domain.evolucion.DatosDeLectura.SesionAmpliada;
import com.akine.encounter.domain.evolucion.DatosDeLectura.TurnoAgendado;
import com.akine.encounter.domain.evolucion.DatosDeLectura.VersionDelPlan;
import com.akine.encounter.domain.evolucion.DatosDeLectura.ZonaDelCaso;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Definicion;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Medicion;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Plan;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Sesion;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Tratamiento;
import com.akine.encounter.domain.evolucion.DatosDelCaso.Turno;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.CambioDelDolor;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.Estado;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ItemParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.LecturaDeMedida;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Las reglas de la pestana Evolucion del paciente: D5, huecos, plan, medidas, "Para hoy" y repaso. */
class ReglasDeLecturaTest {

	private static final LocalDate HOY = LocalDate.of(2026, 12, 10);
	private static final UmbralesDeEvolucion UMBRALES = UmbralesDeEvolucion.porDefecto();
	private static final long ROM = 50L;
	private static final long PEREZ = 1L;
	private static final long GOMEZ = 2L;

	// =================================================================================
	// Cambio del dolor (D5)
	// =================================================================================

	@Nested
	@DisplayName("cambio del dolor (D5)")
	class CambioDelDolorTest {

		@Test
		void conMenosDeCuatroSesionesSonPocosDatos() {
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(7, 6, 5), UMBRALES);

			assertThat(cambio.estado()).isEqualTo(Estado.POCOS_DATOS);
			assertThat(cambio.texto()).isEqualTo("Pocos datos todavía (3 sesiones)");
			assertThat(cambio.promedioInicial()).isEqualByComparingTo("6.5");
			assertThat(cambio.promedioFinal()).isNull();
			assertThat(cambio.referencia()).isEqualByComparingTo("4.5");
		}

		@Test
		void unaSolaSesionSeNombraEnSingular() {
			assertThat(ReglasDeLectura.cambioDelDolor(List.of(7), UMBRALES).texto())
					.isEqualTo("Pocos datos todavía (1 sesión)");
		}

		@Test
		void basalDeDosOMenosEmpezoBajo() {
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(2, 2, 1, 1, 0), UMBRALES);

			assertThat(cambio.estado()).isEqualTo(Estado.EMPEZO_BAJO);
			assertThat(cambio.promedioInicial()).isEqualByComparingTo("2");
		}

		@Test
		void bajaDeDosPuntosYTreintaPorCientoEsMejoraImportante() {
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(7, 7, 6, 5, 3, 3, 3), UMBRALES);

			assertThat(cambio.estado()).isEqualTo(Estado.MEJORA_IMPORTANTE);
			assertThat(cambio.promedioInicial()).isEqualByComparingTo("7");
			assertThat(cambio.promedioFinal()).isEqualByComparingTo("3");
			assertThat(cambio.primero()).isEqualTo(7);
			assertThat(cambio.ultimo()).isEqualTo(3);
			assertThat(cambio.referencia()).isEqualByComparingTo("5");
			assertThat(cambio.texto()).isEqualTo("Mejora importante (de 7 a 3)");
		}

		@Test
		void bajaDeDosPuntosSinElTreintaPorCientoEsMejora() {
			// 9 → 7: baja 2 puntos pero solo 22 %.
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(9, 9, 7, 7, 7), UMBRALES);

			assertThat(cambio.estado()).isEqualTo(Estado.MEJORA);
			assertThat(cambio.texto()).startsWith("Mejora, sin llegar a la referencia");
		}

		@Test
		void sinBajaEsSinCambio() {
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(5, 5, 6, 5, 6), UMBRALES);

			assertThat(cambio.estado()).isEqualTo(Estado.SIN_CAMBIO);
			assertThat(cambio.texto()).startsWith("Sin cambio importante");
		}

		@Test
		void subaDeDosPuntosYTreintaPorCientoEmpeora() {
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(4, 4, 5, 6, 6, 6), UMBRALES);

			assertThat(cambio.estado()).isEqualTo(Estado.EMPEORA);
			assertThat(cambio.texto()).isEqualTo("Empeora (de 4 a 6)");
		}

		@Test
		void conCuatroSesionesLasVentanasNoSeSolapan() {
			// Las 2 primeras (8, 8) contra las 2 que quedan (4, 2): sin contar dos veces ninguna.
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(8, 8, 4, 2), UMBRALES);

			assertThat(cambio.promedioInicial()).isEqualByComparingTo("8");
			assertThat(cambio.promedioFinal()).isEqualByComparingTo("3");
			assertThat(cambio.estado()).isEqualTo(Estado.MEJORA_IMPORTANTE);
		}

		@Test
		void elPromedioSeRedondeaAUnDecimalYSeEscribeConComa() {
			CambioDelDolor cambio = ReglasDeLectura.cambioDelDolor(List.of(7, 6, 5, 4, 4, 5), UMBRALES);

			assertThat(cambio.promedioInicial()).isEqualByComparingTo("6.5");
			assertThat(cambio.promedioFinal()).isEqualByComparingTo("4.3");
			assertThat(cambio.texto()).contains("de 6,5 a 4,3");
		}
	}

	// =================================================================================
	// Problema, huecos y plan
	// =================================================================================

	@Nested
	@DisplayName("problema, huecos y eventos del plan")
	class ProblemaHuecosYPlan {

		@Test
		void elProblemaEsLaZonaYElLadoMasFrecuentes() {
			assertThat(ReglasDeLectura.problema(List.of(
					new ReglasDeLectura.ZonaYLado("rodilla", "DERECHA"),
					new ReglasDeLectura.ZonaYLado("tobillo", "IZQUIERDA"),
					new ReglasDeLectura.ZonaYLado(" Rodilla ", "DERECHA"))))
					.isEqualTo("Rodilla derecha");
		}

		@Test
		void siLaZonaYaNombraElLadoNoSeRepite() {
			assertThat(ReglasDeLectura.rotulo("rodilla derecha", "DERECHA")).isEqualTo("Rodilla derecha");
			assertThat(ReglasDeLectura.rotulo("lumbar", "NO_APLICA")).isEqualTo("Lumbar");
			assertThat(ReglasDeLectura.rotulo("  ", "DERECHA")).isNull();
		}

		@Test
		void enEmpateGanaElMasReciente() {
			assertThat(ReglasDeLectura.problema(List.of(
					new ReglasDeLectura.ZonaYLado("rodilla", "DERECHA"),
					new ReglasDeLectura.ZonaYLado("hombro", "IZQUIERDA"))))
					.isEqualTo("Hombro izquierda");
		}

		@Test
		void huecosDeCatorceDiasOMasEntreSesionesPresentes() {
			List<Sesion> presentes = List.of(
					sesion(1, HOY.minusDays(60)), sesion(2, HOY.minusDays(53)),
					sesion(3, HOY.minusDays(33)), sesion(4, HOY.minusDays(20)), sesion(5, HOY.minusDays(4)));

			List<LecturaDelCaso.Hueco> huecos = ReglasDeLectura.huecos(presentes);

			assertThat(huecos).extracting(LecturaDelCaso.Hueco::dias).containsExactly(20, 16);
			assertThat(huecos).extracting(LecturaDelCaso.Hueco::texto)
					.containsExactly("Sin sesiones: 3 semanas", "Sin sesiones: 16 días");
			assertThat(huecos.getFirst().desde()).isEqualTo(HOY.minusDays(53));
			assertThat(huecos.getFirst().hasta()).isEqualTo(HOY.minusDays(33));
		}

		@Test
		void treceDiasNoEsHueco() {
			assertThat(ReglasDeLectura.huecos(List.of(sesion(1, HOY.minusDays(13)), sesion(2, HOY)))).isEmpty();
			assertThat(ReglasDeLectura.duracion(14)).isEqualTo("2 semanas");
		}

		@Test
		void eventosDelPlanUsanFrecuenciaYDuracionOElMotivo() {
			String largo = "Se suma magnetoterapia porque el paciente refiere dolor al bajar escaleras todos los dias";
			List<LecturaDelCaso.EventoDelPlan> eventos = ReglasDeLectura.eventosDelPlan(List.of(
					new VersionDelPlan(1, HOY.minusDays(60), 2, 8, null),
					new VersionDelPlan(2, HOY.minusDays(30), 2, 8, "Se suma magnetoterapia"),
					new VersionDelPlan(3, HOY.minusDays(10), 3, null, largo)));

			assertThat(eventos).extracting(LecturaDelCaso.EventoDelPlan::texto).containsExactly(
					"Plan v1: 2 por semana, 8 semanas",
					"Plan v2: Se suma magnetoterapia",
					"Plan v3: " + largo.substring(0, 59).stripTrailing() + "…");
			assertThat(eventos.get(2).texto().length()).isLessThanOrEqualTo("Plan v3: ".length() + 60);
		}
	}

	// =================================================================================
	// Medidas
	// =================================================================================

	@Nested
	@DisplayName("lectura de cada medida")
	class Medidas {

		@Test
		void unaSolaTomaSonPocosDatos() {
			LecturaDeMedida medida = leerMedida("SUBE", 90);

			assertThat(medida.estado()).isEqualTo(Estado.POCOS_DATOS);
		}

		@Test
		void subeYMejoraCuandoSube() {
			LecturaDeMedida medida = leerMedida("SUBE", 95, 100, 118);

			assertThat(medida.estado()).isEqualTo(Estado.MEJORA);
			assertThat(medida.texto()).isEqualTo("Mejora (95 → 118 grados)");
			assertThat(medida.minimo()).isEqualByComparingTo("0");
			assertThat(medida.maximo()).isEqualByComparingTo("150");
		}

		@Test
		void bajaCuandoMejoraSubiendoEmpeora() {
			assertThat(leerMedida("SUBE", 100, 90).estado()).isEqualTo(Estado.EMPEORA);
			assertThat(leerMedida("BAJA", 100, 90).estado()).isEqualTo(Estado.MEJORA);
		}

		@Test
		void sinDiferenciaEsSinCambioYSinSentidoSoloDiceQueCambio() {
			assertThat(leerMedida("SUBE", 90, 90).estado()).isEqualTo(Estado.SIN_CAMBIO);
			LecturaDeMedida sinSentido = leerMedida(null, 90, 95);
			assertThat(sinSentido.estado()).isEqualTo(Estado.SIN_CAMBIO);
			assertThat(sinSentido.texto()).startsWith("Cambió");
		}

		@Test
		void cuentaLasSesionesPresentesDespuesDeLaUltimaToma() {
			List<Sesion> sesiones = new ArrayList<>();
			sesiones.add(conRom(sesion(1, HOY.minusDays(30)), 90));
			sesiones.add(conRom(sesion(2, HOY.minusDays(20)), 95));
			sesiones.add(sesion(3, HOY.minusDays(10)));
			sesiones.add(sesion(4, HOY.minusDays(3)));

			LecturaDeMedida medida = leer(datos(sesiones, null), extra()).medidas().getFirst();

			assertThat(medida.sesionesDesdeUltima()).isEqualTo(2);
			assertThat(medida.primeraFecha()).isEqualTo(HOY.minusDays(30));
			assertThat(medida.ultimaFecha()).isEqualTo(HOY.minusDays(20));
		}
	}

	// =================================================================================
	// Para hoy
	// =================================================================================

	@Nested
	@DisplayName("para hoy")
	class ParaHoy {

		@Test
		void dolorDeLasUltimasTresSesiones() {
			List<Sesion> sesiones = conDolor(7, 6, 5, 4, 3);

			assertThat(item(leer(datos(sesiones, planActivo()), extra()), "DOLOR").texto())
					.isEqualTo("Dolor ↓ en 3 sesiones (5 → 3)");
			assertThat(item(leer(datos(conDolor(3, 5), planActivo()), extra()), "DOLOR").texto())
					.isEqualTo("Dolor ↑ en 2 sesiones (3 → 5)");
			assertThat(item(leer(datos(conDolor(5, 5), planActivo()), extra()), "DOLOR").texto())
					.isEqualTo("Dolor igual en 2 sesiones (5)");
		}

		@Test
		void conMenosDeDosEvaNoHayItemDeDolor() {
			assertThat(claves(leer(datos(conDolor(5), planActivo()), extra()))).doesNotContain("DOLOR");
		}

		@Test
		void sesionDelPlanCuentaLasPresentesDesdeLaActivacion() {
			List<Sesion> sesiones = conDolor(5, 5, 5);
			Plan plan = new Plan("ACTIVO", HOY.minusDays(7), instante(HOY.minusDays(7)), 2, 8, false);

			ItemParaHoy item = item(leer(datos(sesiones, plan), extra(16)), "SESION_DEL_PLAN");

			assertThat(item.texto()).isEqualTo("Sesión 2 de 16 del plan");
			assertThat(item.requiereAccion()).isFalse();
		}

		@Test
		void sinPlanActivoPideAccion() {
			ItemParaHoy item = item(leer(datos(conDolor(5), null), extra()), "SESION_DEL_PLAN");

			assertThat(item.texto()).isEqualTo("Sin plan activo");
			assertThat(item.requiereAccion()).isTrue();
		}

		@Test
		void autorizacionesConPocasRestantesPidenAccion() {
			DatosDeLectura extra = new DatosDeLectura(null, null, null, 16, List.of(
					new Autorizacion("OSDE", 2), new Autorizacion(null, 0), new Autorizacion(null, 8),
					new Autorizacion(null, null)), null, null);

			List<ItemParaHoy> items = leer(datos(conDolor(5), planActivo()), extra).paraHoy().stream()
					.filter(i -> i.clave().equals("AUTORIZACIONES")).toList();

			assertThat(items).extracting(ItemParaHoy::texto).containsExactly(
					"OSDE: quedan 2 autorizadas", "Sin sesiones autorizadas restantes",
					"Quedan 8 sesiones autorizadas");
			assertThat(items).extracting(ItemParaHoy::requiereAccion).containsExactly(true, true, false);
		}

		@Test
		void sinNombreDeCoberturaLaAutorizacionSeCuentaEnSesiones() {
			assertThat(ReglasDeLectura.textoDeAutorizacion(null, 1)).isEqualTo("Queda 1 sesión autorizada");
			assertThat(ReglasDeLectura.textoDeAutorizacion(" ", 2)).isEqualTo("Quedan 2 sesiones autorizadas");
			assertThat(ReglasDeLectura.textoDeAutorizacion("OSDE", 1)).isEqualTo("OSDE: queda 1 autorizada");
			assertThat(ReglasDeLectura.textoDeAutorizacion("OSDE", 0)).isEqualTo("OSDE: sin autorizaciones restantes");
		}

		@Test
		void reevaluarPorLaUltimaConducta() {
			List<Sesion> sesiones = new ArrayList<>(conDolor(5, 5));
			Sesion ultima = sesiones.removeLast();
			sesiones.add(new Sesion(ultima.sesionId(), ultima.fecha(), ultima.cerradaEn(), true, null, 5, null,
					null, null, ProximaConducta.REEVALUA, List.of(), List.of()));

			assertThat(claves(leer(datos(sesiones, planActivo()), extra()))).contains("REEVALUAR");
		}

		@Test
		void reevaluarPorPlanCumplidoEnSesionesOEnTiempo() {
			Plan plan = new Plan("ACTIVO", HOY.minusDays(30), instante(HOY.minusDays(30)), 2, 8, false);
			assertThat(claves(leer(datos(conDolor(5, 5, 5), plan), extra(3)))).contains("REEVALUAR");
			assertThat(claves(leer(datos(conDolor(5, 5, 5), plan), extra(10)))).doesNotContain("REEVALUAR");

			Plan vencido = new Plan("ACTIVO", HOY.minusWeeks(9), instante(HOY.minusWeeks(9)), 2, 8, false);
			assertThat(claves(leer(datos(conDolor(5, 5, 5), vencido), extra(30)))).contains("REEVALUAR");
		}

		@Test
		void reevaluarPorUnaMedidaSinTomarHaceMasDeCincoSesiones() {
			List<Sesion> sesiones = new ArrayList<>();
			sesiones.add(conRom(sesion(0, HOY.minusDays(40)), 90));
			for (int i = 1; i <= 6; i++) {
				sesiones.add(sesion(i, HOY.minusDays(40 - 5L * i)));
			}

			LecturaDelCaso lectura = leer(datos(sesiones, planActivo()), extra(30));

			assertThat(claves(lectura)).contains("REEVALUAR");
			assertThat(claves(leer(datos(sesiones.subList(0, 6), planActivo()), extra(30))))
					.doesNotContain("REEVALUAR");
		}

		@Test
		void turnoDeHoyConVosOConOtroProfesional() {
			DatosDeLectura conmigo = new DatosDeLectura(null, null, null, 16, null, null, List.of(
					new TurnoAgendado(HOY.minusDays(1), LocalTime.of(10, 0), "CONFIRMADO", "Ana Perez", true),
					new TurnoAgendado(HOY, LocalTime.of(9, 0), "CANCELADO", "Ana Perez", true),
					new TurnoAgendado(HOY, LocalTime.of(18, 0), "RESERVADO", "Ana Perez", true)));
			DatosDeLectura conOtro = new DatosDeLectura(null, null, null, 16, null, null, List.of(
					new TurnoAgendado(HOY, LocalTime.of(18, 0), "CONFIRMADO", "Lic. Pérez", false)));

			assertThat(item(leer(datos(conDolor(5), planActivo()), conmigo), "TURNO_HOY").texto())
					.isEqualTo("Turno hoy 18:00 con vos");
			assertThat(item(leer(datos(conDolor(5), planActivo()), conOtro), "TURNO_HOY").texto())
					.isEqualTo("Turno hoy 18:00 con Lic. Pérez");
		}

		@Test
		void losItemsVanEnElOrdenDelContrato() {
			DatosDeLectura extra = new DatosDeLectura(null, null, null, 2, List.of(new Autorizacion("OSDE", 2)),
					null, List.of(new TurnoAgendado(HOY, LocalTime.NOON, "CONFIRMADO", null, true)));

			assertThat(claves(leer(datos(conDolor(5, 4, 3), planActivo()), extra))).containsExactly(
					"DOLOR", "SESION_DEL_PLAN", "AUTORIZACIONES", "REEVALUAR", "TURNO_HOY");
		}

		@Test
		void unCasoCerradoNoTieneParaHoy() {
			DatosDelCaso cerrado = new DatosDelCaso(false, conDolor(5, 4, 3), List.of(), null, Map.of());

			assertThat(leer(cerrado, extra()).paraHoy()).isEmpty();
		}
	}

	// =================================================================================
	// Desde la ultima sesion
	// =================================================================================

	@Nested
	@DisplayName("desde la ultima sesion")
	class DesdeLaUltima {

		@Test
		void sinSesionesNoHayRepaso() {
			assertThat(leer(datos(List.of(), null), extra()).desdeLaUltimaSesion()).isNull();
		}

		@Test
		void quedoDichoQuienAtendioCambiosYMedidasAtrasadas() {
			List<Sesion> sesiones = new ArrayList<>();
			sesiones.add(conRom(sesion(1, HOY.minusDays(20)), 90));
			sesiones.add(sesion(2, HOY.minusDays(13)));
			Sesion ultima = new Sesion(3, HOY.minusDays(3), instante(HOY.minusDays(3)), true, null, 4, "rodilla",
					Evolucion.MEJOR, Tolerancia.BUENA, ProximaConducta.CONTINUA, List.of(), List.of());
			sesiones.add(ultima);
			Map<Long, SesionAmpliada> porSesion = new HashMap<>();
			porSesion.put(1L, new SesionAmpliada(1, PEREZ, "DERECHA", null, null));
			porSesion.put(2L, new SesionAmpliada(2, PEREZ, "DERECHA", null, null));
			porSesion.put(3L, new SesionAmpliada(3, GOMEZ, "DERECHA", "Hielo 15 minutos", "Tolera bien"));
			List<Turno> turnos = List.of(new Turno(70L, HOY.minusDays(1), "AUSENTE", null),
					new Turno(71L, HOY.minusDays(5), "AUSENTE", null));
			DatosDeLectura extra = new DatosDeLectura(porSesion, Map.of(PEREZ, "Ana Perez", GOMEZ, "Luis Gomez"),
					null, 10, null, List.of(
							new Adjunto(HOY.minusDays(2), instante(HOY.minusDays(2)), "Resonancia", true),
							new Adjunto(HOY.minusDays(5), instante(HOY.minusDays(5)), "Viejo", false)), null);

			LecturaDelCaso lectura = leer(new DatosDelCaso(true, sesiones, turnos, planActivo(),
					Map.of(ROM, new Definicion(BigDecimal.ZERO, new BigDecimal("150"), "SUBE"))), extra);
			LecturaDelCaso.DesdeLaUltimaSesion repaso = lectura.desdeLaUltimaSesion();

			assertThat(repaso.sesionId()).isEqualTo(3L);
			assertThat(repaso.profesionalNombre()).isEqualTo("Luis Gomez");
			assertThat(repaso.fueReemplazo()).isTrue();
			assertThat(repaso.profesionalHabitual()).isEqualTo("Ana Perez");
			assertThat(repaso.quedoDicho()).containsExactly(
					"Próxima conducta: continúa", "Indicaciones: Hielo 15 minutos", "Nota: Tolera bien");
			assertThat(repaso.cambios()).containsExactly(
					HOY.minusDays(2).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM"))
							+ " · Adjunto nuevo: Resonancia, declarado por el paciente",
					"1 inasistencia desde la última sesión");
			assertThat(repaso.medidasAtrasadas()).singleElement().satisfies(m -> {
				assertThat(m.nombre()).isEqualTo("ROM derecha");
				assertThat(m.sesionesDesde()).isEqualTo(2);
			});
			assertThat(repaso.medidasAlDia()).isZero();
			assertThat(lectura.sesiones()).extracting(LecturaDelCaso.SesionLeida::reemplazo)
					.containsExactly(false, false, true);
			assertThat(lectura.problema()).isEqualTo("Rodilla derecha");
		}

		@Test
		void sinInasistenciasNiReemplazo() {
			LecturaDelCaso.DesdeLaUltimaSesion repaso = leer(datos(conDolor(5, 4), planActivo()), extra())
					.desdeLaUltimaSesion();

			assertThat(repaso.fueReemplazo()).isFalse();
			assertThat(repaso.profesionalHabitual()).isNull();
			assertThat(repaso.cambios()).containsExactly("Sin inasistencias desde la última sesión");
		}
	}

	@Test
	void losTratamientosVanPorLaPrimeraSesionEnQueAparecen() {
		List<Sesion> sesiones = List.of(
				conPracticas(sesion(1, HOY.minusDays(20)), 9L),
				conPracticas(sesion(2, HOY.minusDays(10)), 4L, 9L),
				conPracticas(sesion(3, HOY.minusDays(3)), 4L));

		AnalisisDeEvolucion analisis = ReglasDeEvolucion.analizar(datos(sesiones, null), UMBRALES, HOY);
		LecturaDelCaso lectura = ReglasDeLectura.leer(datos(sesiones, null), extra(), analisis, UMBRALES, HOY);

		assertThat(analisis.indicadores().tratamientos())
				.extracting(AnalisisDeEvolucion.TratamientoResumido::practicaId).containsExactly(9L, 4L);
		assertThat(analisis.indicadores().tratamientos().get(1).primera()).isEqualTo(HOY.minusDays(10));
		assertThat(lectura.sesiones().get(1).practicas()).containsExactly(4L, 9L);
	}

	// =================================================================================
	// Zona, metas y actividades del caso (V93-V96)
	// =================================================================================

	@Nested
	@DisplayName("zona, metas y actividades del caso")
	class SeguimientoDelCasoTest {

		@Test
		void conZonaDelCasoElProblemaSaleDelCasoYNoDeLasSesiones() {
			Sesion s = new Sesion(1L, HOY.minusDays(3), instante(HOY.minusDays(3)), true, null, 5, "hombro", null,
					null, null, List.of(), List.of());
			DatosDeLectura extra = DatosDeLectura.vacios()
					.conSeguimiento(new ZonaDelCaso("RODILLA", "DERECHA"), null, null);

			LecturaDelCaso lectura = leer(datos(List.of(s), planActivo()), extra);

			assertThat(lectura.problema()).isEqualTo("Rodilla derecha");
			assertThat(lectura.zona()).isEqualTo("RODILLA");
			assertThat(lectura.lateralidad()).isEqualTo("DERECHA");
		}

		@Test
		void sinZonaDelCasoSeMantieneElProblemaDeLasSesiones() {
			Sesion s = new Sesion(1L, HOY.minusDays(3), instante(HOY.minusDays(3)), true, null, 5, "rodilla", null,
					null, null, List.of(), List.of());
			DatosDeLectura extra = new DatosDeLectura(
					Map.of(1L, new SesionAmpliada(1, PEREZ, "IZQUIERDA", null, null)), null, null, null, null, null,
					null);

			LecturaDelCaso lectura = leer(datos(List.of(s), planActivo()), extra);

			assertThat(lectura.problema()).isEqualTo("Rodilla izquierda");
			assertThat(lectura.zona()).isNull();
			assertThat(lectura.lateralidad()).isEqualTo("IZQUIERDA");
		}

		@Test
		void laZonaSeNombraConcordandoElLadoYSinLadoEnLasAxiales() {
			assertThat(ReglasDeLectura.rotuloDeZona("RODILLA", "DERECHA")).isEqualTo("Rodilla derecha");
			assertThat(ReglasDeLectura.rotuloDeZona("HOMBRO", "IZQUIERDA")).isEqualTo("Hombro izquierdo");
			assertThat(ReglasDeLectura.rotuloDeZona("TOBILLO_PIE", "DERECHA")).isEqualTo("Tobillo y pie derecho");
			assertThat(ReglasDeLectura.rotuloDeZona("CADERA", "BILATERAL")).isEqualTo("Cadera bilateral");
			assertThat(ReglasDeLectura.rotuloDeZona("LUMBAR", "DERECHA")).isEqualTo("Columna lumbar");
			assertThat(ReglasDeLectura.rotuloDeZona("CERVICAL", "NO_APLICA")).isEqualTo("Columna cervical");
			assertThat(ReglasDeLectura.rotuloDeZona("RODILLA", "NO_APLICA")).isEqualTo("Rodilla");
			assertThat(ReglasDeLectura.rotuloDeZona("MUNECA_MANO", null)).isEqualTo("Muñeca y mano");
			assertThat(ReglasDeLectura.rotuloDeZona(null, "DERECHA")).isNull();
		}

		@Test
		void conCambioImportanteDeclaradoUnaMejoraQueLoAlcanzaEsImportante() {
			LecturaDeMedida importante = leerConReferencia(new BigDecimal("10"), 95, 110);
			LecturaDeMedida chica = leerConReferencia(new BigDecimal("10"), 95, 100);
			LecturaDeMedida empeora = leerConReferencia(new BigDecimal("10"), 110, 95);

			assertThat(importante.estado()).isEqualTo(Estado.MEJORA_IMPORTANTE);
			assertThat(importante.texto()).isEqualTo("Mejora importante (95 → 110 grados)");
			assertThat(importante.cambioImportante()).isEqualByComparingTo("10");
			assertThat(importante.grupo()).isEqualTo("MOVILIDAD");
			assertThat(chica.estado()).isEqualTo(Estado.MEJORA);
			assertThat(empeora.estado()).isEqualTo(Estado.EMPEORA);
		}

		@Test
		void laMetaDelCasoSeLeePorDefinicionYLado() {
			List<Sesion> sesiones = List.of(conRom(sesion(1, HOY.minusDays(10)), 95),
					conRom(sesion(2, HOY.minusDays(5)), 105));
			LocalDate objetivo = HOY.plusWeeks(6);
			DatosDeLectura conMeta = DatosDeLectura.vacios().conSeguimiento(null, List.of(
					new Meta(ROM, "IZQUIERDA", new BigDecimal("130"), null),
					new Meta(ROM, "DERECHA", new BigDecimal("120"), objetivo)), null);

			LecturaDeMedida medida = leer(datos(sesiones, planActivo()), conMeta).medidas().getFirst();

			assertThat(medida.meta()).isNotNull();
			assertThat(medida.meta().valor()).isEqualByComparingTo("120");
			assertThat(medida.meta().fechaObjetivo()).isEqualTo(objetivo);
			assertThat(leer(datos(sesiones, planActivo()), extra()).medidas().getFirst().meta()).isNull();
		}

		@Test
		void lasActividadesSeLeenComoMedidasDeFuncionDeCeroADiez() {
			List<Sesion> sesiones = List.of(sesion(1, HOY.minusDays(10)), sesion(2, HOY.minusDays(7)),
					sesion(3, HOY.minusDays(3)));
			DatosDeLectura extra = DatosDeLectura.vacios().conSeguimiento(null, null, List.of(
					new Actividad(302L, "Caminar 20 cuadras", 2, Map.of(1L, 6)),
					new Actividad(303L, "Correr", 3, Map.of()),
					new Actividad(301L, "Subir escaleras", 1, Map.of(1L, 3, 3L, 7))));

			LecturaDelCaso lectura = leer(datos(sesiones, planActivo()), extra);

			assertThat(lectura.actividades()).extracting(LecturaDelCaso.ActividadLeida::nombre)
					.containsExactly("Subir escaleras", "Caminar 20 cuadras");
			LecturaDelCaso.ActividadLeida escaleras = lectura.actividades().getFirst();
			assertThat(escaleras.serie().puntos()).extracting(p -> p.sesionId()).containsExactly(1L, 3L);
			assertThat(escaleras.serie().diferencia()).isEqualByComparingTo("4");
			assertThat(escaleras.lectura().estado()).isEqualTo(Estado.MEJORA);
			assertThat(escaleras.lectura().texto()).isEqualTo("Mejora (3 → 7/10)");
			assertThat(escaleras.lectura().grupo()).isEqualTo("FUNCION");
			assertThat(escaleras.lectura().minimo()).isEqualByComparingTo("0");
			assertThat(escaleras.lectura().maximo()).isEqualByComparingTo("10");
			assertThat(escaleras.lectura().sesionesDesdeUltima()).isZero();
			LecturaDelCaso.ActividadLeida caminar = lectura.actividades().get(1);
			assertThat(caminar.lectura().estado()).isEqualTo(Estado.POCOS_DATOS);
			assertThat(caminar.lectura().sesionesDesdeUltima()).isEqualTo(2);
			// Las actividades no son medidas del catalogo: no cuentan como atrasadas.
			assertThat(lectura.desdeLaUltimaSesion().medidasAtrasadas()).isEmpty();
		}

		private LecturaDeMedida leerConReferencia(BigDecimal cambioImportante, double desde, double hasta) {
			List<Sesion> sesiones = List.of(conRom(sesion(1, HOY.minusDays(10)), desde),
					conRom(sesion(2, HOY.minusDays(5)), hasta));
			DatosDelCaso datos = new DatosDelCaso(true, sesiones, List.of(), planActivo(), Map.of(ROM,
					new Definicion(BigDecimal.ZERO, new BigDecimal("150"), "SUBE", "MOVILIDAD", cambioImportante)));
			return leer(datos, extra()).medidas().getFirst();
		}
	}

	// =================================================================================
	// Armado
	// =================================================================================

	private static LecturaDelCaso leer(DatosDelCaso datos, DatosDeLectura extra) {
		AnalisisDeEvolucion analisis = ReglasDeEvolucion.analizar(datos, UMBRALES, HOY);
		return ReglasDeLectura.leer(datos, extra, analisis, UMBRALES, HOY);
	}

	private static LecturaDeMedida leerMedida(String mejoraCuando, double... valores) {
		List<Sesion> sesiones = new ArrayList<>();
		for (int i = 0; i < valores.length; i++) {
			sesiones.add(conRom(sesion(i, HOY.minusDays(30 - i)), valores[i]));
		}
		DatosDelCaso datos = new DatosDelCaso(true, sesiones, List.of(), planActivo(),
				Map.of(ROM, new Definicion(BigDecimal.ZERO, new BigDecimal("150"), mejoraCuando)));
		return leer(datos, extra()).medidas().getFirst();
	}

	private static ItemParaHoy item(LecturaDelCaso lectura, String clave) {
		return lectura.paraHoy().stream().filter(i -> i.clave().equals(clave)).findFirst().orElseThrow();
	}

	private static List<String> claves(LecturaDelCaso lectura) {
		return lectura.paraHoy().stream().map(ItemParaHoy::clave).toList();
	}

	private static DatosDelCaso datos(List<Sesion> sesiones, Plan plan) {
		return new DatosDelCaso(true, sesiones, List.of(), plan,
				Map.of(ROM, new Definicion(BigDecimal.ZERO, new BigDecimal("150"), "SUBE")));
	}

	private static DatosDeLectura extra() {
		return DatosDeLectura.vacios();
	}

	private static DatosDeLectura extra(int planificadas) {
		return new DatosDeLectura(null, null, null, planificadas, null, null, null);
	}

	private static Plan planActivo() {
		return new Plan("ACTIVO", HOY.minusDays(60), instante(HOY.minusDays(60)), 2, 16, false);
	}

	private static Sesion sesion(long id, LocalDate fecha) {
		return new Sesion(id, fecha, instante(fecha), true, null, null, null, null, null, null, List.of(), List.of());
	}

	private static List<Sesion> conDolor(int... evas) {
		List<Sesion> sesiones = new ArrayList<>();
		for (int i = 0; i < evas.length; i++) {
			LocalDate fecha = HOY.minusDays(3L * (evas.length - i));
			sesiones.add(new Sesion(i + 1L, fecha, instante(fecha), true, null, evas[i], null, null, null, null,
					List.of(), List.of()));
		}
		return sesiones;
	}

	private static Sesion conRom(Sesion s, double valor) {
		return new Sesion(s.sesionId(), s.fecha(), s.cerradaEn(), s.presente(), s.turnoId(), s.dolorEva(),
				s.dolorZona(), s.evolucion(), s.tolerancia(), s.proximaConducta(),
				List.of(new Medicion(ROM, "ROM", "ROM", "grados", "DERECHA", BigDecimal.valueOf(valor))),
				s.tratamientos());
	}

	private static Sesion conPracticas(Sesion s, Long... practicas) {
		return new Sesion(s.sesionId(), s.fecha(), s.cerradaEn(), s.presente(), s.turnoId(), s.dolorEva(),
				s.dolorZona(), s.evolucion(), s.tolerancia(), s.proximaConducta(), s.mediciones(),
				java.util.Arrays.stream(practicas).map(p -> new Tratamiento(p, "Practica " + p)).toList());
	}

	private static Instant instante(LocalDate fecha) {
		return fecha.atTime(12, 0).toInstant(ZoneOffset.UTC);
	}
}
