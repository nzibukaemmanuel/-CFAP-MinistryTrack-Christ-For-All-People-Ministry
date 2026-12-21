package com.cfap.ministrytrack;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@org.springframework.boot.context.properties.ConfigurationPropertiesScan
@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
public class MinistrytrackApplication {

	public static void main(String[] args) {
		SpringApplication.run(MinistrytrackApplication.class, args);
	}

}
