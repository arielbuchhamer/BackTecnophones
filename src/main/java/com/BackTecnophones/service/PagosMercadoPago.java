package com.BackTecnophones.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.net.MPSearchRequest;
import com.mercadopago.resources.payment.Payment;

@Component
public class PagosMercadoPago {
	/** Todos los intentos de pago de una venta, consultados a Mercado Pago. */
	public List<Payment> buscarPorOrden(String orderId) throws MPException, MPApiException {
		return new PaymentClient().search(MPSearchRequest.builder()
				.limit(50).offset(0)
				.filters(Map.of("external_reference", orderId))
				.build()).getResults();
	}
}
