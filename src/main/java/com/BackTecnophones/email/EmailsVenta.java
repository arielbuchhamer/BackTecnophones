package com.BackTecnophones.email;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import com.BackTecnophones.model.TipoEnvio;
import com.BackTecnophones.model.Venta;
import com.BackTecnophones.model.Venta.VentaDetalle;
import com.BackTecnophones.repository.ArticuloRepository;

/**
 * Arma y encola los emails de una venta. Nunca lanza: un problema con los emails no puede frenar una venta.
 * Todo dato cargado por el cliente se escapa antes de ir al HTML.
 */
@Component
public class EmailsVenta {
	private static final Logger logger = LoggerFactory.getLogger(EmailsVenta.class);
	private static final String TIENDA = "TecnoPhones";
	private static final String URL_TIENDA = "https://tecnophones.com.ar";
	private static final String CELDA = "padding:8px 0;border-bottom:1px solid #e4e4e7;";

	private final MongoTemplate mongoTemplate;
	private final ArticuloRepository articuloRepo;
	private final EmailProperties properties;

	public EmailsVenta(MongoTemplate mongoTemplate, ArticuloRepository articuloRepo, EmailProperties properties) {
		this.mongoTemplate = mongoTemplate;
		this.articuloRepo = articuloRepo;
		this.properties = properties;
	}

	/** Confirmación al cliente y aviso de venta al negocio. */
	public void ventaAprobada(Venta venta) {
		encolar("venta-cliente", venta, List.of(Objects.toString(venta.getEmailCliente(), "")), admin().stream().findFirst().orElse(null),
				"Confirmación de tu compra en " + TIENDA,
				"¡Gracias por tu compra, " + venta.getNombreCliente() + "!",
				List.of("Recibimos tu pago. Te dejamos el detalle de la compra:"),
				false,
				"Si tenés alguna consulta, respondé este email y te contestamos.");

		encolar("venta-negocio", venta, admin(), venta.getEmailCliente(),
				"Nueva venta · " + importe(venta.getTotal()),
				"Nueva venta",
				List.of("Se aprobó el pago de una compra en la web."),
				true,
				"Respondé este email para escribirle al cliente.");
	}

	/** Entró un pago cuando la reserva ya había vencido y el stock se vendió: hay que resolverlo a mano. */
	public void pagoSinStock(Venta venta, Long paymentId) {
		encolar("sin-stock", venta, admin(), venta.getEmailCliente(),
				"ATENCIÓN: pago recibido sin stock · " + importe(venta.getTotal()),
				"Pago recibido sin stock",
				List.of("Mercado Pago aprobó un pago fuera de término y ya no hay stock para cubrirlo. La venta NO se registró.",
						"Revisalo: hay que devolver el pago desde Mercado Pago o acordar otra solución con el cliente.",
						"Número de operación de Mercado Pago: " + paymentId),
				true,
				"Respondé este email para escribirle al cliente.");
	}

	private List<String> admin() {
		return properties.getAdmin().stream().filter(StringUtils::hasText).map(String::trim).toList();
	}

	private void encolar(String tipo, Venta venta, List<String> destinatarios, String responderA, String asunto,
			String titulo, List<String> intro, boolean datosCliente, String cierre) {
		if (!properties.isHabilitada())
			return;
		try {
			if (destinatarios.stream().noneMatch(StringUtils::hasText)) {
				logger.warn("Venta {} sin destinatario para el email {}", venta.getId(), tipo);
				return;
			}
			EmailPendiente email = new EmailPendiente();
			email.setId(tipo + "-" + venta.getId());
			email.setDestinatarios(destinatarios);
			email.setResponderA(responderA);
			email.setAsunto(asunto);
			armar(email, venta, titulo, intro, datosCliente, cierre);
			mongoTemplate.insert(email);
		} catch (DuplicateKeyException e) {
			logger.info("El email {} de la venta {} ya estaba encolado", tipo, venta.getId());
		} catch (RuntimeException e) {
			logger.error("No se pudo encolar el email {} de la venta {}", tipo, venta.getId(), e);
		}
	}

	private void armar(EmailPendiente email, Venta venta, String titulo, List<String> intro, boolean datosCliente,
			String cierre) {
		StringBuilder html = new StringBuilder("<!doctype html><html lang=\"es\"><body style=\"margin:0;padding:24px;"
				+ "background:#f4f4f5;font-family:Arial,Helvetica,sans-serif;color:#18181b\">"
				+ "<div style=\"max-width:560px;margin:0 auto;background:#fff;border-radius:8px;padding:28px\">"
				+ "<h1 style=\"margin:0 0 12px;font-size:22px;line-height:1.3\">").append(esc(titulo)).append("</h1>");
		StringBuilder texto = new StringBuilder(titulo).append("\n\n");

		lineas(html, texto, null, intro);
		if (datosCliente)
			lineas(html, texto, "Cliente", cliente(venta));

		html.append(subtitulo("Detalle")).append("<table style=\"width:100%;border-collapse:collapse;font-size:14px\">");
		texto.append("Detalle\n");
		for (VentaDetalle d : venta.getDetalles()) {
			String descripcion = descripcion(d);
			String cantidad = d.getCantidad().stripTrailingZeros().toPlainString() + " × " + importe(d.getPrecioUnitario());
			html.append("<tr><td style=\"").append(CELDA).append("\">").append(esc(descripcion))
					.append("<br><span style=\"color:#71717a\">").append(esc(cantidad)).append("</span></td>")
					.append("<td style=\"").append(CELDA).append("text-align:right;white-space:nowrap\">")
					.append(esc(importe(d.getSubtotal()))).append("</td></tr>");
			texto.append("- ").append(descripcion).append(": ").append(cantidad).append(" = ")
					.append(importe(d.getSubtotal())).append("\n");
		}
		if (venta.getTipoEnvio() != TipoEnvio.RETIRO_LOCAL) {
			boolean gratis = venta.getCostoEnvio() == null || venta.getCostoEnvio().signum() == 0;
			total(html, texto, "Envío", gratis ? "Gratis" : importe(venta.getCostoEnvio()), "");
		}
		total(html, texto, "Total", importe(venta.getTotal()), "font-weight:bold;font-size:16px;");
		html.append("</table>");
		texto.append("\n");

		lineas(html, texto, "Entrega", entrega(venta));
		lineas(html, texto, null, List.of(cierre));

		html.append("<p style=\"margin:24px 0 0;padding-top:16px;border-top:1px solid #e4e4e7;font-size:12px\">")
				.append("<a href=\"").append(URL_TIENDA).append("\" style=\"color:#71717a\">").append(TIENDA)
				.append("</a></p></div></body></html>");
		texto.append(TIENDA).append("\n").append(URL_TIENDA).append("\n");

		email.setHtml(html.toString());
		email.setTexto(texto.toString());
	}

	private static List<String> cliente(Venta v) {
		List<String> lineas = new ArrayList<>();
		lineas.add(v.getNombreCliente() + " " + v.getApellidoCliente());
		agregar(lineas, "DNI: ", v.getDniCliente());
		agregar(lineas, "Email: ", v.getEmailCliente());
		agregar(lineas, "Teléfono: ", v.getTelefonoCliente());
		return lineas;
	}

	private static List<String> entrega(Venta venta) {
		Venta.Direccion d = venta.getDireccionEnvio();
		if (d == null)
			return List.of("Retiro en el local");
		List<String> lineas = new ArrayList<>(List.of("Envío a domicilio"));
		lineas.add(d.getCalle() + " " + d.getNumero()
				+ (StringUtils.hasText(d.getPiso()) ? ", piso " + d.getPiso() : "")
				+ (StringUtils.hasText(d.getDepartamento()) ? ", depto. " + d.getDepartamento() : ""));
		lineas.add(d.getCiudad() + ", " + d.getProvincia());
		agregar(lineas, "Código postal: ", d.getCodigoPostal());
		return lineas;
	}

	/** Nombre del artículo con el color vendido: la venta solo guarda el SKU de la variante. */
	private String descripcion(VentaDetalle d) {
		String nombre = Objects.toString(d.getArticuloDescripcion(), "Artículo");
		if (d.getSku() == null)
			return nombre;
		return articuloRepo.findById(d.getArticuloId())
				.flatMap(a -> a.getVariantes().stream().filter(v -> d.getSku().equals(v.getSku())).findFirst())
				.map(v -> NombreColor.de(v.getColor()))
				.filter(StringUtils::hasText)
				.map(color -> nombre + " (" + color + ")")
				.orElse(nombre);
	}

	private static void agregar(List<String> lineas, String etiqueta, String valor) {
		if (StringUtils.hasText(valor))
			lineas.add(etiqueta + valor);
	}

	private static void lineas(StringBuilder html, StringBuilder texto, String titulo, List<String> lineas) {
		if (titulo != null) {
			html.append(subtitulo(titulo));
			texto.append(titulo).append("\n");
		}
		html.append("<p style=\"margin:12px 0 8px;font-size:14px;line-height:1.6\">")
				.append(String.join("<br>", lineas.stream().map(EmailsVenta::esc).toList())).append("</p>");
		texto.append(String.join("\n", lineas)).append("\n\n");
	}

	private static void total(StringBuilder html, StringBuilder texto, String etiqueta, String valor, String estilo) {
		html.append("<tr><td style=\"padding:6px 0;").append(estilo).append("\">").append(esc(etiqueta))
				.append("</td><td style=\"padding:6px 0;text-align:right;white-space:nowrap;").append(estilo).append("\">")
				.append(esc(valor)).append("</td></tr>");
		texto.append(etiqueta).append(": ").append(valor).append("\n");
	}

	private static String subtitulo(String texto) {
		return "<h2 style=\"margin:24px 0 8px;font-size:15px\">" + esc(texto) + "</h2>";
	}

	private static String importe(BigDecimal monto) {
		NumberFormat formato = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-AR"));
		formato.setMinimumFractionDigits(2);
		formato.setMaximumFractionDigits(2);
		return "$ " + formato.format(monto);
	}

	private static String esc(String texto) {
		return HtmlUtils.htmlEscape(texto, "UTF-8");
	}
}
