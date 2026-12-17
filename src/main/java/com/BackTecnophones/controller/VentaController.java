package com.BackTecnophones.controller;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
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
	
	/** Minutos que tiene el cliente para pagar, con el stock reservado. */
	@Value("${ventas.minutos-pago}")
	private int minutosPago;
	
	/** La reserva dura un poco más que el link de pago, por si se paga sobre la hora. */
	static Duration duracionReserva(int minutosPago) {
		return Duration.ofMinutes(minutosPago + 5L);
	}
	
	@PostMapping("/mp")
	public String mercado(@RequestBody Venta venta) throws MPException, MPApiException {	
		Venta ventaCreada = generarVentaEnBD(venta);
		try {
			return crearPreferencia(ventaCreada);
		} catch (MPException | MPApiException | RuntimeException e) {
			// Sin link de pago no hay compra: se devuelve el stock
			ventaService.vencer(ventaCreada);
			throw e;
		}
	}
	
	private String crearPreferencia(Venta ventaCreada) throws MPException, MPApiException {
		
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
		
		PreferenceRequest preferenceRequest = PreferenceRequest.builder().expires(true).expirationDateTo(OffsetDateTime.now().plusMinutes(minutosPago)).externalReference(ventaCreada.getPago().getOrderId()).notificationUrl(baseUrlBack + "webhooks/mp").items(items).backUrls(backUrls).autoReturn("approved").build();
		// Para probar localmente, con url de ngrok
		//PreferenceRequest preferenceRequest = PreferenceRequest.builder().externalReference(venta.getPago().getOrderId()).notificationUrl("https://eb7addb7c8e2.ngrok-free.app/" + "webhooks/mp").items(items).backUrls(backUrls).autoReturn("approved").build();
		
		PreferenceClient client = new PreferenceClient();
		
		Preference preference = client.create(preferenceRequest);
		
		ventaService.registrarPreferencia(ventaCreada.getId(), preference.getId(), preference.getInitPoint());
		
		return preference.getInitPoint();
	}
	
	private Venta generarVentaEnBD(Venta venta) {
		validarCantidades(venta);
		// La venta siempre es nueva: no se acepta un id del navegador
		venta.setId(null);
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
					throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay stock suficiente para el artículo: " + a.getDescripcion());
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
						throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay stock suficiente para el artículo: " + a.getDescripcion());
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
		
		// Vuelve a controlar el stock, esta vez descontándolo: si dos personas compran la última unidad, solo una pasa
		return ventaService.crearConReserva(venta, duracionReserva(minutosPago));
	}
	
	static void validarCantidades(Venta venta) {
		if (venta.getDetalles() == null || venta.getDetalles().isEmpty())
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El carrito está vacío");
		for (VentaDetalle detalle : venta.getDetalles()) {
			BigDecimal cantidad = detalle.getCantidad();
			if (cantidad == null || cantidad.signum() <= 0 || cantidad.stripTrailingZeros().scale() > 0
					|| cantidad.compareTo(BigDecimal.valueOf(10_000)) > 0)
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad no es válida: " + detalle.getArticuloDescripcion());
		}
	}
	
	/**
	 * Valida el tipo de envío y fija su costo. El costo que manda el navegador
	 * se ignora.
	 */
	static void calcularEnvio(Venta venta) {
		TipoEnvio tipo = venta.getTipoEnvio();
		if (tipo == null) {
			// La versión anterior de la web no manda el tipo: siempre pedía dirección
			tipo = TipoEnvio.DOMICILIO;
			venta.setTipoEnvio(tipo);
		}
		if (tipo.necesitaDireccion() && venta.getDireccionEnvio() == null)
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta la dirección de envío");
		if (!tipo.necesitaDireccion())
			venta.setDireccionEnvio(null);
		venta.setCostoEnvio(tipo.costo());
	}

	@GetMapping("/aprobadas")
	private List<Venta> getVentasAprobadas() {
		return ventaService.findVentasByEstadoOrderByFechaCreacionDesc(EstadoVenta.APROBADO);
	}
	
}
