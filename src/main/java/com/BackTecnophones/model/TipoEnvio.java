package com.BackTecnophones.model;

import java.math.BigDecimal;

/**
 * Cómo recibe el cliente su compra. El costo lo calcula siempre el servidor,
 * nunca se toma el que manda el navegador.
 */
public enum TipoEnvio {
	/** Retira en el local: gratis y sin dirección. */
	RETIRO_LOCAL,
	/** Envío gratis dentro de Maciá (código postal 3177). */
	ENVIO_MACIA,
	/** Envío a domicilio a otras localidades, con costo fijo. */
	DOMICILIO;

	public static final String CODIGO_POSTAL_MACIA = "3177";
	public static final BigDecimal COSTO_DOMICILIO = BigDecimal.valueOf(7000);

	public BigDecimal costo() {
		return this == DOMICILIO ? COSTO_DOMICILIO : BigDecimal.ZERO;
	}

	public boolean necesitaDireccion() {
		return this != RETIRO_LOCAL;
	}
}
