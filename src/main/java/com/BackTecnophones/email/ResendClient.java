package com.BackTecnophones.email;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/** Envío por la API HTTP de Resend (no SMTP: Railway bloquea esos puertos salvo en el plan Pro). */
@Component
public class ResendClient {
	private final RestClient restClient;
	private final EmailProperties properties;

	public ResendClient(EmailProperties properties) {
		SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
		fabrica.setConnectTimeout(Duration.ofSeconds(5));
		fabrica.setReadTimeout(Duration.ofSeconds(20));
		this.properties = properties;
		this.restClient = RestClient.builder().requestFactory(fabrica).baseUrl(properties.getResendUrl()).build();
	}

	/** Envía el email y devuelve su id en Resend. */
	public String enviar(EmailPendiente email) {
		Map<String, Object> cuerpo = new LinkedHashMap<>();
		cuerpo.put("from", properties.getRemitente());
		cuerpo.put("to", email.getDestinatarios());
		cuerpo.put("subject", email.getAsunto());
		cuerpo.put("html", email.getHtml());
		cuerpo.put("text", email.getTexto());
		if (StringUtils.hasText(email.getResponderA()))
			cuerpo.put("reply_to", email.getResponderA());

		Map<?, ?> respuesta = restClient.post().uri("/emails")
				.headers(h -> h.setBearerAuth(properties.getResendApiKey()))
				// Si se reintenta un envío que sí había llegado, Resend no lo manda dos veces (por 24 h)
				.header("Idempotency-Key", email.getId())
				.body(cuerpo)
				.retrieve()
				.body(Map.class);
		return respuesta == null ? null : String.valueOf(respuesta.get("id"));
	}
}
