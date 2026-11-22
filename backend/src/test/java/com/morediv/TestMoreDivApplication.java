package com.morediv;

import org.springframework.boot.SpringApplication;

public class TestMoreDivApplication {

	public static void main(String[] args) {
		SpringApplication.from(MoreDivApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
