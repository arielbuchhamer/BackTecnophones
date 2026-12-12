package com.BackTecnophones.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Data;

/**
 * Descuento general sobre todos los productos de la tienda.
 * Hay un único documento (id "general") que el dueño edita desde el panel.
 */
@Data
@Document(collection = "promociones")
public class Promocion {

	public static final String ID_GENERAL = "general";
	public static final int PORCENTAJE_MAXIMO = 90;

	@Id
	private String id = ID_GENERAL;
	private boolean activa;
	private int porcentaje;
	private String nombre;   // Ej: "Descuento navideño" (se muestra en la web)
	private Instant hasta;   // Opcional: el descuento se corta solo en esta fecha

	/** true si el descuento se está aplicando ahora mismo. */
	public boolean isVigente() {
		return activa && porcentaje > 0 && (hasta == null || Instant.now().isBefore(hasta));
	}

	/** Precio con el descuento aplicado, redondeado a pesos enteros. */
	public BigDecimal aplicar(BigDecimal precio) {
		if (precio == null || !isVigente()) return precio;
		return precio
				.multiply(BigDecimal.valueOf(100L - porcentaje))
				.divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
	}
}
