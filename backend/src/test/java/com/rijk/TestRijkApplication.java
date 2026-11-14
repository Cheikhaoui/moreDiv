package com.rijk;

import org.springframework.boot.SpringApplication;

public class TestRijkApplication {

	public static void main(String[] args) {
		SpringApplication.from(RijkApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
