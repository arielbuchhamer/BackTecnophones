package com.BackTecnophones.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.BackTecnophones.model.Promocion;
import com.BackTecnophones.repository.PromocionRepository;

@Service
public class PromocionService {

	private final PromocionRepository promocionRepo;

	public PromocionService(PromocionRepository promocionRepo) {
		this.promocionRepo = promocionRepo;
	}

	/** La promoción general (si nunca se configuró, una inactiva). */
	public Promocion obtener() {
		return promocionRepo.findById(Promocion.ID_GENERAL).orElseGet(Promocion::new);
	}

	public Promocion guardar(Promocion datos) {
		if (datos.getPorcentaje() < 0 || datos.getPorcentaje() > Promocion.PORCENTAJE_MAXIMO) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"El porcentaje tiene que estar entre 0 y " + Promocion.PORCENTAJE_MAXIMO);
		}
		if (datos.isActiva() && datos.getPorcentaje() == 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Para activar el descuento el porcentaje tiene que ser mayor a 0");
		}
		datos.setId(Promocion.ID_GENERAL);
		if (datos.getNombre() != null) datos.setNombre(datos.getNombre().trim());
		return promocionRepo.save(datos);
	}
}
