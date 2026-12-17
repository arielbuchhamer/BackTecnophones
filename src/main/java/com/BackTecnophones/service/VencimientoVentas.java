package com.BackTecnophones.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.BackTecnophones.model.Venta;
import com.mercadopago.resources.payment.Payment;

/** Devuelve el stock reservado por las compras que no se pagaron a tiempo. */
@Component
public class VencimientoVentas {
	private static final Logger logger = LoggerFactory.getLogger(VencimientoVentas.class);

	private final VentaService ventaService;
	private final PagosMercadoPago pagos;

	public VencimientoVentas(VentaService ventaService, PagosMercadoPago pagos) {
		this.ventaService = ventaService;
		this.pagos = pagos;
	}

	@Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1M")
	public void vencerPendientes() {
		for (Venta venta : ventaService.findReservasVencidas()) {
			try {
				revisar(venta);
			} catch (Exception e) {
				// Sin respuesta de Mercado Pago no se libera: se vuelve a intentar en la próxima pasada
				logger.error("No se pudo vencer la venta {}", venta.getId(), e);
			}
		}
	}

	private void revisar(Venta venta) throws Exception {
		// Antes de liberar se consulta a Mercado Pago, por si se perdió el aviso de un pago
		List<Payment> intentos = pagos.buscarPorOrden(venta.getPago().getOrderId());

		for (Payment pago : intentos) {
			if ("approved".equalsIgnoreCase(pago.getStatus())) {
				ventaService.confirmarVentaDesdePago(venta.getPago().getOrderId(), pago.getId(), pago);
				return;
			}
		}
		for (Payment pago : intentos) {
			if (ventaService.extenderReservaPorPagoPendiente(venta.getPago().getOrderId(), pago))
				return;
		}
		if (ventaService.vencer(venta))
			logger.info("Venta {} vencida sin pago: stock devuelto", venta.getId());
	}
}
