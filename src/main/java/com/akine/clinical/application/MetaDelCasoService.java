package com.akine.clinical.application;

import com.akine.clinical.application.AccesoAlCaso.CasoAutorizado;
import com.akine.clinical.domain.MetaDelCaso;
import com.akine.clinical.domain.PermissionCodes;
import com.akine.clinical.domain.exception.MedidaDeLaMetaInactivaException;
import com.akine.clinical.domain.exception.MedidaDeLaMetaNoAccesibleException;
import com.akine.clinical.domain.exception.MetaDelCasoDuplicadaException;
import com.akine.clinical.domain.exception.MetaDelCasoNotAccessibleException;
import com.akine.clinical.domain.port.SeguimientoDelCasoPorts.MetaDelCasoRepositoryPort;
import com.akine.clinical.spi.LadoDeLaMedida;
import com.akine.resource.spi.MedicionDefinicionSnapshot;
import com.akine.resource.spi.MedicionDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Metas del caso (V95): el valor al que se quiere llevar una medida, por lado.
 *
 * <p>Escribir exige {@code hc:write} mas relacion asistencial o motivo declarado, con el caso
 * ACTIVO (un caso cerrado responde 409, como su edicion). Leer exige {@code hc:read} con la misma
 * condicion. Todo se audita, sin valores: son contenido clinico.
 *
 * <p>La medida tiene que ser del catalogo visible para el centro, vigente y numerica, y el valor
 * tiene que caer dentro de su rango: una meta que no se puede medir no sirve.
 */
@Service
public class MetaDelCasoService {

	private static final Logger log = LoggerFactory.getLogger(MetaDelCasoService.class);

	private final AccesoAlCaso acceso;
	private final MetaDelCasoRepositoryPort metas;
	private final MedicionDirectory medidas;

	public MetaDelCasoService(
			AccesoAlCaso acceso, MetaDelCasoRepositoryPort metas, MedicionDirectory medidas) {
		this.acceso = acceso;
		this.metas = metas;
		this.medidas = medidas;
	}

	@Transactional
	@SuppressWarnings("checkstyle:ParameterNumber")
	public MetaDelCasoView crear(
			OperatingActor actor,
			long consultorioId,
			long casoId,
			long definicionId,
			LadoDeLaMedida lateralidad,
			BigDecimal valor,
			LocalDate fechaObjetivo,
			String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_WRITE, justificacion, "Registrar meta del caso");
		autorizado.caso().exigirActivo();
		acceso.bloquear(autorizado.caso());

		long organizationId = autorizado.organizationId();
		MedicionDefinicionSnapshot definicion = medidaUsable(organizationId, definicionId);
		exigirDentroDeRango(definicion, valor);

		LadoDeLaMedida lado = lateralidad == null ? LadoDeLaMedida.NO_APLICA : lateralidad;
		metas.vivasDelCaso(organizationId, casoId).stream()
				.filter(meta -> meta.getDefinicionId() == definicionId && meta.getLateralidad() == lado)
				.findFirst()
				.ifPresent(existente -> {
					throw new MetaDelCasoDuplicadaException(existente.getId());
				});

		MetaDelCaso guardada = metas.saveAndFlush(new MetaDelCaso(
				organizationId, casoId, definicionId, lado, valor, fechaObjetivo, actor.accountId()));

		Instant ahora = Instant.now();
		acceso.auditar(actor, autorizado, AuditEvents.CASO_META_REGISTRADA,
				AuditEvents.ENTITY_CASO_META, guardada.getId(),
				Map.of("definicionId", String.valueOf(definicionId), "lateralidad", lado.name()),
				"Registrar meta del caso", ahora);
		log.info("Meta del caso registrada: casoId={} metaId={} definicionId={}",
				casoId, guardada.getId(), definicionId);
		return MetaDelCasoView.de(guardada, definicion);
	}

	@Transactional
	@SuppressWarnings("checkstyle:ParameterNumber")
	public MetaDelCasoView editar(
			OperatingActor actor,
			long consultorioId,
			long casoId,
			long metaId,
			BigDecimal valor,
			LocalDate fechaObjetivo,
			long expectedVersion,
			String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_WRITE, justificacion, "Editar meta del caso");
		autorizado.caso().exigirActivo();
		acceso.bloquear(autorizado.caso());

		long organizationId = autorizado.organizationId();
		MetaDelCaso meta = metas.buscar(organizationId, casoId, metaId)
				.orElseThrow(() -> new MetaDelCasoNotAccessibleException(metaId));
		if (meta.getVersion() != expectedVersion) {
			throw new OptimisticLockingFailureException(
					"La meta " + metaId + " cambio desde que se leyo: volve a abrirla");
		}
		MedicionDefinicionSnapshot definicion = medidas.find(organizationId, meta.getDefinicionId())
				.orElseThrow(() -> new MedidaDeLaMetaNoAccesibleException(meta.getDefinicionId()));
		exigirDentroDeRango(definicion, valor);

		meta.cambiar(valor, fechaObjetivo);
		MetaDelCaso guardada = metas.saveAndFlush(meta);

		acceso.auditar(actor, autorizado, AuditEvents.CASO_META_EDITADA,
				AuditEvents.ENTITY_CASO_META, metaId,
				Map.of("definicionId", String.valueOf(meta.getDefinicionId())),
				"Editar meta del caso", Instant.now());
		return MetaDelCasoView.de(guardada, definicion);
	}

	@Transactional
	public void sacar(
			OperatingActor actor, long consultorioId, long casoId, long metaId,
			String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_WRITE, justificacion, "Sacar meta del caso");
		autorizado.caso().exigirActivo();

		MetaDelCaso meta = metas.buscar(autorizado.organizationId(), casoId, metaId)
				.orElseThrow(() -> new MetaDelCasoNotAccessibleException(metaId));
		Instant ahora = Instant.now();
		meta.sacar(ahora);
		metas.save(meta);

		acceso.auditar(actor, autorizado, AuditEvents.CASO_META_SACADA,
				AuditEvents.ENTITY_CASO_META, metaId,
				Map.of("definicionId", String.valueOf(meta.getDefinicionId())),
				"Sacar meta del caso", ahora);
	}

	@Transactional
	public List<MetaDelCasoView> listar(
			OperatingActor actor, long consultorioId, long casoId, String justificacion) {

		CasoAutorizado autorizado = acceso.exigir(actor, consultorioId, casoId,
				PermissionCodes.HC_READ, justificacion, "Ver metas del caso");
		long organizationId = autorizado.organizationId();
		List<MetaDelCaso> vivas = metas.vivasDelCaso(organizationId, casoId);

		Map<Long, MedicionDefinicionSnapshot> definiciones = medidas
				.findTodas(organizationId, vivas.stream().map(MetaDelCaso::getDefinicionId)
						.distinct().toList())
				.stream()
				.collect(Collectors.toMap(MedicionDefinicionSnapshot::id, Function.identity(),
						(a, b) -> a));

		acceso.auditar(actor, autorizado, AuditEvents.CASO_CLINICO_ACCESSED,
				AuditEvents.ENTITY_CASO_CLINICO, casoId, Map.of("alcance", "METAS"),
				"Ver metas del caso", Instant.now());

		return vivas.stream()
				.map(meta -> MetaDelCasoView.de(meta, definiciones.get(meta.getDefinicionId())))
				.toList();
	}

	private MedicionDefinicionSnapshot medidaUsable(long organizationId, long definicionId) {
		MedicionDefinicionSnapshot definicion = medidas.find(organizationId, definicionId)
				.orElseThrow(() -> new MedidaDeLaMetaNoAccesibleException(definicionId));
		if (!definicion.activa()) {
			throw new MedidaDeLaMetaInactivaException(definicionId);
		}
		if (!definicion.tipo().esNumerico()) {
			throw new IllegalArgumentException(
					"La meta exige una medida numerica: " + definicion.nombre() + " es "
							+ definicion.tipo());
		}
		return definicion;
	}

	private static void exigirDentroDeRango(MedicionDefinicionSnapshot definicion, BigDecimal valor) {
		if (valor == null) {
			throw new IllegalArgumentException("La meta exige un valor");
		}
		if (!definicion.admiteValor(valor)) {
			throw new IllegalArgumentException("El valor de la meta esta fuera del rango de "
					+ definicion.nombre() + rango(definicion));
		}
	}

	private static String rango(MedicionDefinicionSnapshot definicion) {
		if (definicion.minimo() == null && definicion.maximo() == null) {
			return "";
		}
		return " (" + (definicion.minimo() == null ? "" : definicion.minimo().stripTrailingZeros().toPlainString())
				+ " a " + (definicion.maximo() == null ? "" : definicion.maximo().stripTrailingZeros().toPlainString())
				+ ")";
	}
}
