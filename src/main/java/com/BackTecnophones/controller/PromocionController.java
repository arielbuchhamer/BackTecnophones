package com.BackTecnophones.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.BackTecnophones.model.Promocion;
import com.BackTecnophones.service.PromocionService;

@RestController
@RequestMapping("/promocion")
public class PromocionController {

	private final PromocionService promocionService;

	public PromocionController(PromocionService promocionService) {
		this.promocionService = promocionService;
	}

	// Público: la web lo usa para mostrar los precios con descuento
	@GetMapping
	public Promocion obtener() {
		return promocionService.obtener();
	}

	// Solo admin (requiere sesión, ver SecurityConfig)
	@PutMapping
	public Promocion guardar(@RequestBody Promocion promocion) {
		return promocionService.guardar(promocion);
	}
}
