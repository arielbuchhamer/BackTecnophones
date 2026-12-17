package com.BackTecnophones.email;

import java.util.Map;

/** Nombre en castellano de un color #RRGGBB. Mismas reglas que utils/nombreColor.js del front. */
final class NombreColor {
	private static final Map<String, String> PALETA = Map.of(
			"#000000", "Negro", "#FFFFFF", "Blanco", "#9CA3AF", "Gris", "#EF4444", "Rojo", "#3B82F6", "Azul",
			"#60A5FA", "Celeste", "#10B981", "Verde", "#F59E0B", "Amarillo", "#EC4899", "Rosa", "#8B5CF6", "Violeta");

	private NombreColor() {}

	static String de(String color) {
		if (color == null)
			return "";
		String hex = color.trim().toUpperCase();
		if (!hex.matches("#[0-9A-F]{6}"))
			return color;
		if (PALETA.containsKey(hex))
			return PALETA.get(hex);

		int n = Integer.parseInt(hex.substring(1), 16);
		double r = (n >> 16 & 255) / 255.0, g = (n >> 8 & 255) / 255.0, b = (n & 255) / 255.0;
		double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		double l = (max + min) / 2;
		double s = d == 0 ? 0 : d / (1 - Math.abs(2 * l - 1));

		if (l < 0.1) return "Negro";
		if (l > 0.93) return "Blanco";
		if (s < 0.1) return l < 0.35 ? "Gris oscuro" : l > 0.7 ? "Gris claro" : "Gris";

		double h = max == r ? (g - b) / d : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
		h = (h * 60 + 360) % 360;
		String base = tono(h);
		if (base.equals("Rojo") && l < 0.42) return "Bordó";
		if (l < 0.35) {
			if (base.equals("Rosa") && h > 320) return "Bordó";
			return base.equals("Naranja") ? "Marrón" : base + " oscuro";
		}
		if (l > 0.72) return base.equals("Rojo") ? "Rosa claro" : base + " claro";
		return base;
	}

	private static String tono(double h) {
		if (h < 15 || h >= 340) return "Rojo";
		if (h < 40) return "Naranja";
		if (h < 65) return "Amarillo";
		if (h < 165) return "Verde";
		if (h < 200) return "Celeste";
		if (h < 255) return "Azul";
		if (h < 290) return "Violeta";
		return "Rosa";
	}
}
