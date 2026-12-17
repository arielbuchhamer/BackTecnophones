package com.BackTecnophones.controller;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.BackTecnophones.service.VentaService;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.resources.payment.Payment;

@RestController
@RequestMapping("/webhooks/mp")
public class MercadoPagoWebhookController {
	@Autowired
	VentaService ventaService;
	
	@Value("${ventas.minutos-pago}")
	private int minutosPago;
	
	private static final Logger logger =
            LoggerFactory.getLogger(MercadoPagoWebhookController.class);
	
	 @PostMapping
	 public ResponseEntity<String> receive(@RequestParam Map<String, String> params, @RequestHeader(value="X-Request-Id", required=false) String requestId, @RequestBody(required=false) String body) {
		 String type = params.get("type");
		 String dataId = params.get("data.id");
		 logger.info("Webhook recibido. type={}, dataId={}", type, dataId);
		 
		 if (!"payment".equalsIgnoreCase(type) || dataId == null) 
	            return ResponseEntity.ok("ignored");
		 try {
	            Long paymentId = Long.valueOf(dataId);
	
	            // Traer el pago de MP
	            PaymentClient paymentClient = new PaymentClient();
	            Payment payment = paymentClient.get(paymentId);
	            
	            logger.info("Payment status={}, externalRef={}",
	                    payment.getStatus(),
	                    payment.getExternalReference());
	
	            // Verificar estado
	            if ("approved".equalsIgnoreCase(payment.getStatus())) {
	
	                // Obtener external_reference (orderId)
	                String orderId = payment.getExternalReference();
	
	                // Verifico si el pago no fue procesado ya
	                if (ventaService.pagoYaProcesado(paymentId)) 
	                    return ResponseEntity.ok("already processed");
	
	                // 5) Transacción atómica:
	                //    - Descontar stock por cada item
	                //    - Generar Venta (persistir)
	                //    - Marcar paymentId como procesado
	                ventaService.confirmarVentaDesdePago(orderId, paymentId, payment);
	                logger.info("Venta aprobada. orderId={}, paymentId={}", orderId, paymentId);
	
	                return ResponseEntity.ok("ok");
	            } else {
	                // Un pago pendiente mantiene el stock reservado; uno rechazado o cancelado, no
	                if (payment.getExternalReference() != null
	                		&& !ventaService.extenderReservaPorPagoPendiente(payment.getExternalReference(), payment))
	                	ventaService.acortarReserva(payment.getExternalReference(), VentaController.duracionReserva(minutosPago));
	                return ResponseEntity.ok("status updated");
	            }
	        } catch (Exception e) {
	        	 logger.error("Error procesando webhook MP", e);
	        	    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("error");
	        }
	 }
}
