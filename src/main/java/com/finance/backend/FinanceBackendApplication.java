package com.finance.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;

/**
 * Runs on its own ({@code main}) and as a WAR on an external Tomcat (the initializer).
 */
@SpringBootApplication
public class FinanceBackendApplication extends SpringBootServletInitializer {

	public static void main(String[] args) {
		SpringApplication.run(FinanceBackendApplication.class, args);
	}

	@Override
	protected SpringApplicationBuilder configure(SpringApplicationBuilder application) {
		return application.sources(FinanceBackendApplication.class);
	}

}
