package com.BackTecnophones.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.BackTecnophones.model.Articulo;
import com.BackTecnophones.model.EstadoVenta;
import com.BackTecnophones.model.Venta;
import com.BackTecnophones.model.Venta.Pago;
import com.BackTecnophones.model.Venta.VentaDetalle;
import com.BackTecnophones.model.Promocion;
import com.BackTecnophones.model.TipoEnvio;
import com.BackTecnophones.service.ArticuloService;
import com.BackTecnophones.service.PromocionService;
import com.BackTecnophones.service.VentaService;
import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.preference.Preference;

@RestController
@RequestMapping("/ventas")
public class VentaController {
	private static final String BASE_URL_FRONT = "https://tecnophones.com.ar/";
	@Value("${app.base-url-back}")
	private String baseUrlBack;
	@Autowired
	VentaService ventaService;
	@Autowired
	ArticuloService articuloService;
	@Autowired
	PromocionService promocionService;
	
	@PostMapping("/mp")
	public String mercado(@RequestBody Venta venta) throws MPException, MPApiException {	
		Venta ventaCreada = generarVentaEnBD(venta);
		
		PreferenceBackUrlsRequest backUrls =
			   PreferenceBackUrlsRequest.builder()
			       .success(BASE_URL_FRONT + "exito")
			       .pending(BASE_URL_FRONT + "pendiente")
			       .failure(BASE_URL_FRONT + "fallo")
			       .build();
		
		List<PreferenceItemRequest> items = new ArrayList<>();
		ventaCreada.getDetalles().forEach(ventaDetalle -> {
			PreferenceItemRequest itemRequest =
				       PreferenceItemRequest.builder()
				           .id(ventaDetalle.getArticuloId())
				           .title(ventaDetalle.getArticuloDescripcion())
				           .description(ventaDetalle.getArticuloDescripcion()) // Descripcion mas larga
				           .pictureUrl(baseUrlBack + "articulos/" + ventaDetalle.getArticuloId() + "/imagen")
				           .categoryId("computing")
				           .quantity(ventaDetalle.getCantidad().intValue())
				           .currencyId("ARS")
				           .unitPrice(ventaDetalle.getPrecioUnitario())
				           .build();
				   
		   	items.add(itemRequest);
		});
		
		BigDecimal costoEnvio = ventaCreada.getCostoEnvio();

		if (costoEnvio != null && costoEnvio.compareTo(BigDecimal.ZERO) > 0) 
		{
		    items.add(
		        PreferenceItemRequest.builder()
		            .id("ENVIO")
		            .title("Envío a domicilio")
		            .description("Costo de envío")
		            .categoryId("shipping")
		            .quantity(1)
		            .currencyId("ARS")
		            .unitPrice(costoEnvio)
		            .build()
		    );
		}
		
		PreferenceRequest preferenceRequest = PreferenceRequest.builder().externalReference(venta.getPago().getOrderId()).notificationUrl(baseUrlBack + "webhooks/mp").items(items).backUrls(backUrls).autoReturn("approved").build();
		// Para probar localmente, con url de ngrok
		//PreferenceRequest preferenceRequest = PreferenceRequest.builder().externalReference(venta.getPago().getOrderId()).notificationUrl("https://eb7addb7c8e2.ngrok-free.app/" + "webhooks/mp").items(items).backUrls(backUrls).autoReturn("approved").build();
		
		PreferenceClient client = new PreferenceClient();
		
		Preference preference = client.create(preferenceRequest);
		
		ventaService.registrarPreferencia(ventaCreada.getId(), preference.getId(), preference.getInitPoint());
		
		return preference.getInitPoint();
	}
	
	private Venta generarVentaEnBD(Venta venta) {
		calcularEnvio(venta);
		Promocion promocion = promocionService.obtener();
		venta.getDetalles().forEach(detalle -> {
			Optional<Articulo> art = articuloService.findById(detalle.getArticuloId());
			if (art.isEmpty())
				throw new RuntimeException("El artículo ya no está disponible: " + detalle.getArticuloDescripcion());
			art.ifPresent(a -> {
				// El precio se toma siempre de la base (con el descuento vigente),
				// nunca del que manda el navegador.
				if (a.getPrecio() == null)
					throw new RuntimeException("El artículo no tiene precio: " + a.getDescripcion());
				BigDecimal precio = promocion.aplicar(a.getPrecio());
				detalle.setPrecioUnitario(precio);
				detalle.setSubtotal(precio.multiply(detalle.getCantidad()));

				if (detalle.getSku() == null && BigDecimal.valueOf(a.getStock()).compareTo(detalle.getCantidad()) < 0)
					throw new RuntimeException("No hay stock suficiente para el artículo: " + a.getDescripcion());
				else if (detalle.getSku() != null)
				{
					var varianteOpt = a.getVariantes().stream()
				            .filter(artic -> Objects.equals(artic.getSku(), detalle.getSku()))
				            .findFirst();
					
					if (varianteOpt.isEmpty()) {
			            throw new RuntimeException("Error con el codigo del producto " + a.getDescripcion());
			        }
					
					Integer stockVar = varianteOpt.get().getStockVariante();
					if (BigDecimal.valueOf(stockVar).compareTo(detalle.getCantidad()) < 0)
						throw new RuntimeException("No hay stock suficiente para el artículo: " + a.getDescripcion());
				}
		            
			});
			
		});
		BigDecimal totalArticulos = venta.getDetalles().stream()
				.map(VentaDetalle::getSubtotal)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
		venta.setTotal(totalArticulos.add(venta.getCostoEnvio()));

		venta.setPago(new Pago());
		venta.getPago().setOrderId(UUID.randomUUID().toString());
		venta.setEstado(EstadoVenta.PENDIENTE);
		venta.setFechaCreacion(Instant.now());
		
		return ventaService.save(venta);
	}
	
	/**
	 * Valida el tipo de envío y fija su costo. El costo que manda el navegador
	 * se ignora.
	 */
	static void calcularEnvio(Venta venta) {
		TipoEnvio tipo = venta.getTipoEnvio();
		String codigoPostal = venta.getDireccionEnvio() != null && venta.getDireccionEnvio().getCodigoPostal() != null
				? venta.getDireccionEnvio().getCodigoPostal().trim()
				: "";
		if (tipo == null) {
			// Compatibilidad con la versión anterior de la web, que no manda el tipo:
			// gratis en Maciá, con costo en cualquier otro lugar.
			tipo = TipoEnvio.CODIGO_POSTAL_MACIA.equals(codigoPostal) ? TipoEnvio.ENVIO_MACIA : TipoEnvio.DOMICILIO;
			venta.setTipoEnvio(tipo);
		}
		if (tipo.necesitaDireccion() && venta.getDireccionEnvio() == null)
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta la dirección de envío");
		if (tipo == TipoEnvio.ENVIO_MACIA && !TipoEnvio.CODIGO_POSTAL_MACIA.equals(codigoPostal))
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"El envío gratis solo está disponible para direcciones dentro de Maciá");
		if (!tipo.necesitaDireccion())
			venta.setDireccionEnvio(null);
		venta.setCostoEnvio(tipo.costo());
	}

	@GetMapping("/aprobadas")
	private List<Venta> getVentasAprobadas() {
		return ventaService.findVentasByEstadoOrderByFechaCreacionDesc(EstadoVenta.APROBADO);
	}
	
}
