package com.BackTecnophones.model;

import java.math.BigDecimal;

/**
 * Cómo recibe el cliente su compra. El costo lo calcula siempre el servidor,
 * nunca se toma el que manda el navegador.
 */
public enum TipoEnvio {
	/** Retira en el local: gratis y sin dirección. */
	RETIRO_LOCAL,
	/** Envío a domicilio a cualquier lugar del país. */
	DOMICILIO;

	/** Hoy el envío es gratis a todo el país. Para cobrarlo, cambiar este valor (y el del front, en constants.js). */
	public static final BigDecimal COSTO_DOMICILIO = BigDecimal.ZERO;

	public BigDecimal costo() {
		return this == DOMICILIO ? COSTO_DOMICILIO : BigDecimal.ZERO;
	}

	public boolean necesitaDireccion() {
		return this != RETIRO_LOCAL;
	}
}
