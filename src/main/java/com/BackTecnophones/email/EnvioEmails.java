package com.BackTecnophones.email;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Envía los emails de la cola. Si falla, reintenta con espera creciente (1, 2, 4... minutos, tope 2 h);
 * después de 10 intentos (unas 6 h) lo deja como FALLIDO.
 */
@Component
public class EnvioEmails {
	private static final Logger logger = LoggerFactory.getLogger(EnvioEmails.class);
	private static final int LOTE = 20;
	private static final int MAX_INTENTOS = 10;
	private static final Duration RETENCION = Duration.ofDays(90);

	private final MongoTemplate mongoTemplate;
	private final ResendClient resend;
	private final EmailProperties properties;

	public EnvioEmails(MongoTemplate mongoTemplate, ResendClient resend, EmailProperties properties) {
		this.mongoTemplate = mongoTemplate;
		this.resend = resend;
		this.properties = properties;
	}

	@Scheduled(initialDelayString = "PT20S", fixedDelayString = "PT20S")
	public void enviarPendientes() {
		if (!properties.isHabilitada())
			return;

		List<EmailPendiente> lote = mongoTemplate.find(
				new Query(Criteria.where("estado").is(EmailPendiente.Estado.PENDIENTE)
						.and("proximoIntento").lte(Instant.now()))
						.with(Sort.by("proximoIntento")).limit(LOTE),
				EmailPendiente.class);

		for (EmailPendiente email : lote) {
			email.setIntentos(email.getIntentos() + 1);
			try {
				email.setIdExterno(resend.enviar(email));
				email.setEstado(EmailPendiente.Estado.ENVIADO);
				email.setEnviadoEn(Instant.now());
				email.setUltimoError(null);
				logger.info("Email {} enviado", email.getId());
			} catch (RuntimeException e) {
				email.setUltimoError(e.getMessage());
				if (email.getIntentos() >= MAX_INTENTOS) {
					email.setEstado(EmailPendiente.Estado.FALLIDO);
					logger.error("Email {} descartado tras {} intentos: {}", email.getId(), email.getIntentos(), e.getMessage());
				} else {
					long minutos = Math.min(1L << (email.getIntentos() - 1), 120);
					email.setProximoIntento(Instant.now().plus(Duration.ofMinutes(minutos)));
					logger.warn("Email {} falló (intento {}), se reintenta: {}", email.getId(), email.getIntentos(), e.getMessage());
				}
			}
			mongoTemplate.save(email);
		}
	}

	/** La cola tiene datos personales de los clientes: no se guardan más de lo necesario. */
	@Scheduled(cron = "0 30 4 * * *")
	public void borrarAntiguos() {
		mongoTemplate.remove(
				new Query(Criteria.where("estado").ne(EmailPendiente.Estado.PENDIENTE)
						.and("creadoEn").lt(Instant.now().minus(RETENCION))),
				EmailPendiente.class);
	}
}
