package com.akine.contracting.domain;

import com.akine.contracting.spi.ReglaDeCobertura;
import com.akine.contracting.spi.TipoDeCobertura;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Cuanto paga una obra social sobre el arancel (V65).
 *
 * <p>Plan, practica y sede en {@code null} son comodines. La regla que se aplica la elige
 * {@code contracting.spi.ResolutorDeCobertura}; esta clase solo cuida que la regla este bien formada.
 *
 * <p>Dos reglas de la misma combinacion no pueden tener vigencias superpuestas. Eso no lo sabe
 * expresar un indice: lo hace cumplir {@code ReglaDeCoberturaService} bajo el lock del financiador.
 *
 * <p>Editar una regla no cambia lo ya atendido: la prestacion guarda su copia.
 */
@Entity
@Table(name = "regla_cobertura")
public class ReglaCobertura extends MarcaTemporal {

	private static final BigDecimal CIEN = BigDecimal.valueOf(100);
	private static final int DECIMALES = 2;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "financiador_id", nullable = false, updatable = false)
	private Long financiadorId;

	/** {@code null} = todos los planes del financiador. */
	@Column(name = "plan_id")
	private Long planId;

	/** {@code null} = cualquier practica (todas las reglas nuevas desde V72). */
	@Column(name = "servicio_id")
	private Long servicioId;

	/** {@code null} = todas las practicas. */
	@Column(name = "practica_id")
	private Long practicaId;

	/** {@code null} = todas las sedes. */
	@Column(name = "consultorio_id")
	private Long consultorioId;

	@Enumerated(EnumType.STRING)
	@Column(name = "tipo", nullable = false, length = 16)
	private TipoDeCobertura tipo;

	/** Porcentaje o monto; {@code null} en TOTAL y NO_CUBRE. */
	@Column(name = "valor", precision = 12, scale = 2)
	private BigDecimal valor;

	/** Sesiones por mes que cubre a cada paciente con ese plan; {@code null} = sin tope (V74). */
	@Column(name = "limite_sesiones_mensual")
	private Integer limiteSesionesMensual;

	@Column(name = "vigencia_desde", nullable = false)
	private LocalDate vigenciaDesde;

	/** Ultimo dia en que se aplica, INCLUSIVE. {@code null} = sin fin. */
	@Column(name = "vigencia_hasta")
	private LocalDate vigenciaHasta;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected ReglaCobertura() {
		// Requerido por JPA.
	}

	@SuppressWarnings("java:S107")
	public ReglaCobertura(
			long organizationId,
			long financiadorId,
			Long planId,
			Long servicioId,
			Long practicaId,
			Long consultorioId,
			TipoDeCobertura tipo,
			BigDecimal valor,
			LocalDate vigenciaDesde,
			LocalDate vigenciaHasta) {

		this.organizationId = organizationId;
		this.financiadorId = financiadorId;
		definir(planId, servicioId, practicaId, consultorioId, tipo, valor, vigenciaDesde, vigenciaHasta);
	}

	/** Reemplaza todo menos el financiador: una regla no se muda de obra social. */
	@SuppressWarnings("java:S107")
	public void definir(
			Long planId,
			Long servicioId,
			Long practicaId,
			Long consultorioId,
			TipoDeCobertura tipo,
			BigDecimal valor,
			LocalDate vigenciaDesde,
			LocalDate vigenciaHasta) {

		if (tipo == null) {
			throw new IllegalArgumentException("La regla necesita un tipo de cobertura");
		}
		Vigencia vigencia = new Vigencia(vigenciaDesde, vigenciaHasta);
		this.planId = planId;
		this.servicioId = servicioId;
		this.practicaId = practicaId;
		this.consultorioId = consultorioId;
		this.tipo = tipo;
		this.valor = valorValido(tipo, valor);
		this.vigenciaDesde = vigencia.desde();
		this.vigenciaHasta = vigencia.hasta();
	}

	/**
	 * TOTAL y NO_CUBRE no llevan valor; PORCENTAJE va de 0 a 100; MONTO es mayor o igual a cero.
	 * Hasta dos decimales: mas precision se perderia al guardar sin avisar.
	 */
	public static BigDecimal valorValido(TipoDeCobertura tipo, BigDecimal valor) {
		if (!tipo.llevaValor()) {
			if (valor != null) {
				throw new IllegalArgumentException(
						"Una regla que cubre todo o que no se atiende no lleva valor");
			}
			return null;
		}
		String cual = tipo == TipoDeCobertura.PORCENTAJE ? "El porcentaje" : "El monto";
		if (valor == null) {
			throw new IllegalArgumentException(cual + " que paga la obra social es obligatorio");
		}
		if (valor.stripTrailingZeros().scale() > DECIMALES) {
			throw new IllegalArgumentException(cual + " admite hasta 2 decimales");
		}
		if (valor.signum() < 0) {
			throw new IllegalArgumentException(cual + " no puede ser negativo");
		}
		if (tipo == TipoDeCobertura.PORCENTAJE && valor.compareTo(CIEN) > 0) {
			throw new IllegalArgumentException("El porcentaje tiene que estar entre 0 y 100");
		}
		return valor;
	}

	/**
	 * El tope de sesiones por mes (V74). Una regla que no cubre no lleva tope: no hay sesiones
	 * cubiertas que contar.
	 */
	public void definirTope(Integer limite) {
		if (limite != null && limite <= 0) {
			throw new IllegalArgumentException("El tope de sesiones por mes tiene que ser mayor que cero");
		}
		if (limite != null && tipo == TipoDeCobertura.NO_CUBRE) {
			throw new IllegalArgumentException("Una regla que no cubre no lleva tope de sesiones");
		}
		this.limiteSesionesMensual = limite;
	}

	public Vigencia vigencia() {
		return new Vigencia(vigenciaDesde, vigenciaHasta);
	}

	/** La forma que consume el resolutor. */
	public ReglaDeCobertura comoRegla() {
		return new ReglaDeCobertura(
				id == null ? 0L : id, planId, servicioId, practicaId, consultorioId, tipo, valor,
				vigenciaDesde, vigenciaHasta);
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getFinanciadorId() {
		return financiadorId;
	}

	public Long getPlanId() {
		return planId;
	}

	public Long getServicioId() {
		return servicioId;
	}

	public Long getPracticaId() {
		return practicaId;
	}

	public Long getConsultorioId() {
		return consultorioId;
	}

	public TipoDeCobertura getTipo() {
		return tipo;
	}

	public BigDecimal getValor() {
		return valor;
	}

	public Integer getLimiteSesionesMensual() {
		return limiteSesionesMensual;
	}

	public LocalDate getVigenciaDesde() {
		return vigenciaDesde;
	}

	public LocalDate getVigenciaHasta() {
		return vigenciaHasta;
	}

	public long getVersion() {
		return version;
	}
}
