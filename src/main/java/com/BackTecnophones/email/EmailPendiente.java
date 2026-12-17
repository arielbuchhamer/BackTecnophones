package com.BackTecnophones.email;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Data;

/** Email ya armado en la cola de salida. No se expone en la API. */
@Data
@Document(collection = "emails_pendientes")
public class EmailPendiente {
	public enum Estado {
		PENDIENTE, ENVIADO, FALLIDO
	}

	/** Tipo + id de la venta: el mismo aviso no se puede encolar dos veces. */
	@Id
	private String id;
	private List<String> destinatarios;
	private String responderA;
	private String asunto;
	private String html;
	private String texto;
	private Estado estado = Estado.PENDIENTE;
	private int intentos;
	private Instant creadoEn = Instant.now();
	private Instant proximoIntento = Instant.now();
	private String ultimoError;
	private String idExterno;
	private Instant enviadoEn;
}
