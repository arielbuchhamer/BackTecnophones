package com.BackTecnophones.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.ReadOnlyProperty;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = false)
@Document(collection = "articulos")
@CompoundIndex(name = "idx_rubro_id_desc", def = "{'rubroId': 1, '_id': -1}")
public class Articulo extends ClaseGenerica {
	private BigDecimal precio;
	private Integer stock;
	private String imageId;
	// Fotos adicionales del artículo (la principal sigue en imageId).
	// null = el cliente no la mandó; en el update se conserva la que había.
	private List<String> imagenesExtra;
	private String rubroId;
	private String categoriaId;
	// true = no se muestra en la tienda (sí en el panel). null = visible.
	private Boolean oculto;
	private List<Variante> variantes = new ArrayList<>();
	@ReadOnlyProperty
    @Field("rubroDescripcion")
	private String rubroDescripcion;
	@ReadOnlyProperty
    @Field("categoriaDescripcion")
	private String categoriaDescripcion;

	@Data
	public static class Variante {
	    private String sku;             
	    private String color;
	    private Integer stockVariante;
	    private String imageVariante;
	    
	    public Variante() {}
	    
		public Variante(String sku, String color, Integer stockVariante, String imageVariante) {
			super();
			this.sku = sku;
			this.color = color;
			this.stockVariante = stockVariante;
			this.imageVariante = imageVariante;
		}
	}
}
