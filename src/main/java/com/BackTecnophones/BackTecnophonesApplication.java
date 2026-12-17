package com.BackTecnophones;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class BackTecnophonesApplication {

	public static void main(String[] args) {
		SpringApplication.run(BackTecnophonesApplication.class, args);
	}

}
