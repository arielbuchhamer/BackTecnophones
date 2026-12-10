package com.BackTecnophones.controller;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import com.BackTecnophones.model.TipoEnvio;
import com.BackTecnophones.model.Venta;

class CalcularEnvioTest {

	private Venta venta(TipoEnvio tipo, String codigoPostal, String costoQueMandaElNavegador) {
		Venta v = new Venta();
		v.setTipoEnvio(tipo);
		if (codigoPostal != null) {
			Venta.Direccion d = new Venta.Direccion();
			d.setCodigoPostal(codigoPostal);
			v.setDireccionEnvio(d);
		}
		v.setCostoEnvio(costoQueMandaElNavegador == null ? null : new BigDecimal(costoQueMandaElNavegador));
		return v;
	}

	@Test
	void retiroEnElLocalEsGratisYNoGuardaDireccion() {
		Venta v = venta(TipoEnvio.RETIRO_LOCAL, "2000", "500");
		VentaController.calcularEnvio(v);
		assertEquals(0, v.getCostoEnvio().signum());
		assertNull(v.getDireccionEnvio());
	}

	@Test
	void envioEnMaciaEsGratis() {
		Venta v = venta(TipoEnvio.ENVIO_MACIA, " 3177 ", null);
		VentaController.calcularEnvio(v);
		assertEquals(0, v.getCostoEnvio().signum());
	}

	@Test
	void envioGratisFueraDeMaciaSeRechaza() {
		assertThrows(ResponseStatusException.class,
				() -> VentaController.calcularEnvio(venta(TipoEnvio.ENVIO_MACIA, "2000", "0")));
	}

	@Test
	void domicilioCobraElCostoFijoAunqueElNavegadorMandeCero() {
		Venta v = venta(TipoEnvio.DOMICILIO, "2000", "0");
		VentaController.calcularEnvio(v);
		assertEquals(0, v.getCostoEnvio().compareTo(TipoEnvio.COSTO_DOMICILIO));
	}

	@Test
	void domicilioSinDireccionSeRechaza() {
		assertThrows(ResponseStatusException.class,
				() -> VentaController.calcularEnvio(venta(TipoEnvio.DOMICILIO, null, null)));
	}

	@Test
	void webAnteriorSinTipoSeDeduceDelCodigoPostal() {
		Venta macia = venta(null, "3177", "0");
		VentaController.calcularEnvio(macia);
		assertEquals(TipoEnvio.ENVIO_MACIA, macia.getTipoEnvio());
		assertEquals(0, macia.getCostoEnvio().signum());

		Venta otra = venta(null, "2000", "0");
		VentaController.calcularEnvio(otra);
		assertEquals(TipoEnvio.DOMICILIO, otra.getTipoEnvio());
		assertEquals(0, otra.getCostoEnvio().compareTo(TipoEnvio.COSTO_DOMICILIO));
	}
}
