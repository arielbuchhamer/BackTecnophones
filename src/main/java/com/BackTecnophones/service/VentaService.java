package com.BackTecnophones.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.BackTecnophones.email.EmailsVenta;
import com.BackTecnophones.model.Articulo;
import com.BackTecnophones.model.EstadoVenta;
import com.BackTecnophones.model.Venta;
import com.BackTecnophones.model.Venta.VentaDetalle;
import com.BackTecnophones.repository.VentaRepository;
import com.mercadopago.resources.payment.Payment;
import com.mongodb.client.result.UpdateResult;

@Service
@Transactional
public class VentaService implements GenericService<Venta>{
	private final VentaRepository ventaRepo;
	private final MongoTemplate mongoTemplate;
	private final EmailsVenta emailsVenta;
	private static final Logger logger = LoggerFactory.getLogger(VentaService.class);
	// Plazo de un pago pendiente que no informa vencimiento, y margen para que se acredite un cupón ya pagado
	private static final Duration PLAZO_PAGO_PENDIENTE = Duration.ofDays(3);
	private static final Duration MARGEN_ACREDITACION = Duration.ofDays(1);
	
	public VentaService(VentaRepository ventaRepo, MongoTemplate mongoTemplat, EmailsVenta emailsVenta)
	{
		this.ventaRepo = ventaRepo;
		this.mongoTemplate = mongoTemplat;
		this.emailsVenta = emailsVenta;
	}

	@Override
	public Optional<Venta> findById(String id) {
		return ventaRepo.findById(id);
	}

	@Override
	public List<Venta> findAll() {
		return ventaRepo.findAll();
	}

	@Override
	public Venta save(Venta entity) {
		return ventaRepo.save(entity);
	}

	@Override
	public void delete(String id) {
		// No implementado
	}
	
	public void registrarPreferencia(String ventaId, String preferenceId, String checkoutUrl) {
	    Venta v = this.findById(ventaId).orElseThrow();
	    v.getPago().setPreferenceId(preferenceId);
	    v.getPago().setCheckoutUrl(checkoutUrl);
	    
	    this.save(v);
	}
	
	/** Reserva el stock de toda la venta y la guarda. Si falta stock de algo, no reserva nada y responde 409. */
	public Venta crearConReserva(Venta venta, Duration duracion) {
		descontarStock(venta.getDetalles());
		try {
			venta.setStockReservado(true);
			venta.setReservaHasta(Instant.now().plus(duracion));
			return this.save(venta);
		} catch (RuntimeException e) {
			devolverStock(venta.getDetalles());
			throw e;
		}
	}

	public List<Venta> findReservasVencidas() {
		return mongoTemplate.find(new Query(Criteria.where("estado").is(EstadoVenta.PENDIENTE)
				.and("stockReservado").is(true).and("reservaHasta").lt(Instant.now())), Venta.class);
	}

	/** Cancela una venta sin pagar y devuelve su stock. false si ya no estaba pendiente (ej. se acaba de pagar). */
	public boolean vencer(Venta venta) {
		// El cambio de estado es atómico: el stock se devuelve una sola vez y nunca el de una venta pagada
		Venta anterior = mongoTemplate.findAndModify(
				new Query(Criteria.where("_id").is(venta.getId()).and("estado").is(EstadoVenta.PENDIENTE).and("stockReservado").is(true)),
				new Update().set("estado", EstadoVenta.VENCIDO).set("stockReservado", false),
				Venta.class);
		if (anterior == null)
			return false;
		devolverStock(anterior.getDetalles());
		return true;
	}

	/**
	 * Si el pago quedó pendiente (cupón de Rapipago/Pago Fácil o pago en revisión), guarda el stock hasta que se
	 * defina. Devuelve false si el pago no está pendiente o si ya pasó el plazo para acreditarse.
	 */
	public boolean extenderReservaPorPagoPendiente(String orderId, Payment payment) {
		if (!"pending".equalsIgnoreCase(payment.getStatus()) && !"in_process".equalsIgnoreCase(payment.getStatus()))
			return false;

		Instant vence = payment.getDateOfExpiration() != null ? payment.getDateOfExpiration().toInstant()
				: payment.getDateCreated() != null ? payment.getDateCreated().toInstant().plus(PLAZO_PAGO_PENDIENTE)
				: Instant.now().plus(PLAZO_PAGO_PENDIENTE);
		Instant hasta = vence.plus(MARGEN_ACREDITACION);
		if (hasta.isBefore(Instant.now()))
			return false;

		mongoTemplate.updateFirst(
				new Query(Criteria.where("pago.orderId").is(orderId).and("estado").is(EstadoVenta.PENDIENTE).and("stockReservado").is(true)),
				new Update().max("reservaHasta", hasta), Venta.class);
		return true;
	}

	/** El pago se rechazó o canceló: se revisa la reserva en la próxima pasada, salvo que el link siga vigente. */
	public void acortarReserva(String orderId, Duration duracion) {
		ventaRepo.findByPagoOrderId(orderId).ifPresent(venta -> {
			if (venta.getFechaCreacion() == null)
				return;
			mongoTemplate.updateFirst(
					new Query(Criteria.where("_id").is(venta.getId()).and("estado").is(EstadoVenta.PENDIENTE).and("stockReservado").is(true)),
					new Update().min("reservaHasta", venta.getFechaCreacion().plus(duracion)), Venta.class);
		});
	}

	public void confirmarVentaDesdePago(String orderId, Long paymentId, Payment payment) {
		Venta venta = ventaRepo.findByPagoOrderId(orderId)
				.orElseThrow(() -> new IllegalStateException("Venta no encontrada para orderId=" + orderId));

		if (aprobar(venta, paymentId, payment, true)) {
			emailsVenta.ventaAprobada(venta);
			return;
		}

		// No tenía el stock reservado: o ya está aprobada, o la reserva venció, o es anterior a las reservas
		venta = ventaRepo.findById(venta.getId()).orElseThrow();
		if (venta.getEstado() == EstadoVenta.APROBADO) {
			if (!String.valueOf(paymentId).equals(venta.getPago().getPaymentId()))
				logger.error("Pago repetido: la venta {} ya estaba paga y llegó otro pago, {}", venta.getId(), paymentId);
			return;
		}

		try {
			descontarStock(venta.getDetalles());
		} catch (ResponseStatusException e) {
			emailsVenta.pagoSinStock(venta, paymentId);
			throw e;
		}

		boolean aprobada;
		try {
			aprobada = aprobar(venta, paymentId, payment, false);
		} catch (RuntimeException e) {
			devolverStock(venta.getDetalles());
			throw e;
		}
		if (aprobada)
			emailsVenta.ventaAprobada(venta);
		else
			devolverStock(venta.getDetalles()); // la aprobó otro aviso en simultáneo
	}

	/** Pasa la venta a APROBADO en una sola operación atómica. false si no estaba en la situación esperada. */
	private boolean aprobar(Venta venta, Long paymentId, Payment payment, boolean conReserva) {
		Criteria criterio = Criteria.where("_id").is(venta.getId()).and("estado").ne(EstadoVenta.APROBADO)
				.and("stockReservado");
		Query q = new Query(conReserva ? criterio.is(true) : criterio.ne(true));
		Update u = new Update()
				.set("estado", EstadoVenta.APROBADO)
				.set("stockReservado", false)
				.set("pago.paymentId", String.valueOf(paymentId))
				.set("pago.paymentStatusDetail", payment.getStatusDetail())  // ej: "accredited"
				.set("pago.fechaPago", Instant.now());
		return mongoTemplate.updateFirst(q, u, Venta.class).getModifiedCount() == 1;
	}

	/** Descuenta todos los items o ninguno. */
	private void descontarStock(List<VentaDetalle> detalles) {
		List<VentaDetalle> descontados = new ArrayList<>();
		try {
			detalles.forEach(det -> {
				disminuirStock(det);
				descontados.add(det);
			});
		} catch (RuntimeException e) {
			devolverStock(descontados);
			throw e;
		}
	}
	
	// Se resta stock asi porque es atomico(o hace todo, o no hace nada) y no se expone a condiciones de carrera. Es una sola operacion atomica: Si no hay sotck suficiente no modificada nada
	private void disminuirStock(VentaDetalle det) {
		String articuloId = det.getArticuloId();
		String sku = det.getSku();
		int cantidad = det.getCantidad().intValueExact();
		Query q = new Query(Criteria.where("_id").is(articuloId).and("stock").gte(cantidad));
        Update u = new Update().inc("stock", -cantidad);

        // Si es una variante, tambien se descuenta de esa variante (el stock general es la suma de las variantes)
        if (sku != null) {
        	q.addCriteria(Criteria.where("variantes").elemMatch(Criteria.where("sku").is(sku).and("stockVariante").gte(cantidad)));
        	u.inc("variantes.$.stockVariante", -cantidad);
        }

        UpdateResult r = mongoTemplate.updateFirst(q, u, Articulo.class);

        // Me fijo si hay stock suficiente
        if (r.getModifiedCount() == 0) 
        	throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay stock suficiente de " + det.getArticuloDescripcion());
	}
	
	private void devolverStock(List<VentaDetalle> detalles) {
		detalles.forEach(det -> {
            Query q = new Query(Criteria.where("_id").is(det.getArticuloId()));
            Update u = new Update().inc("stock", +det.getCantidad().intValue());

            if (det.getSku() != null) {
            	q.addCriteria(Criteria.where("variantes.sku").is(det.getSku()));
            	u.inc("variantes.$.stockVariante", +det.getCantidad().intValue());
            }

            mongoTemplate.updateFirst(q, u, Articulo.class);
		});
    }
	
	public boolean pagoYaProcesado(Long paymentId) {
		return ventaRepo.existsByPagoPaymentId(String.valueOf(paymentId));
	}
	
	public void setEstadoVenta(Venta venta, EstadoVenta estadoVenta) {
		venta.setEstado(estadoVenta);
		
		ventaRepo.save(venta);
	}
	
	public List<Venta> findVentasByEstadoOrderByFechaCreacionDesc(EstadoVenta estado) {
		return ventaRepo.findByEstadoOrderByFechaCreacionDesc(estado);
	}
	
	public void setVistoVenta(Venta venta) {
		venta.setVisto(true);
		
		ventaRepo.save(venta); 
	}
}
