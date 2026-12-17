package com.BackTecnophones.email;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.ToString;

/**
 * Emails de la tienda, enviados con Resend. Con habilitada=false no se arma ni se envía ninguno.
 * Si está habilitada y falta un dato, la aplicación no arranca.
 */
@Data
@Component
@ConfigurationProperties(prefix = "email")
public class EmailProperties {
	private boolean habilitada = false;
	/** "Nombre &lt;direccion&gt;"; el dominio tiene que estar verificado en Resend. */
	private String remitente;
	/** Casillas del negocio que reciben los avisos. La primera recibe las respuestas de los clientes. */
	private List<String> admin = new ArrayList<>();
	@ToString.Exclude
	private String resendApiKey;
	private String resendUrl = "https://api.resend.com";

	@PostConstruct
	void validar() {
		if (!habilitada)
			return;
		if (!StringUtils.hasText(remitente))
			throw new IllegalStateException("Emails habilitados: falta EMAIL_REMITENTE");
		if (!StringUtils.hasText(resendApiKey))
			throw new IllegalStateException("Emails habilitados: falta EMAIL_RESEND_API_KEY");
		if (admin.stream().noneMatch(StringUtils::hasText))
			throw new IllegalStateException("Emails habilitados: falta EMAIL_ADMIN");
	}
}
