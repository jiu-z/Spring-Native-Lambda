package com.example.lambda;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Spring Boot entry point compiled to a GraalVM native image.
 *
 * The custom runtime bootstrap script sets JAVA_TOOL_OPTIONS and calls
 * ./bootstrap which is the native binary. Spring Cloud Function
 * routes Lambda events to the matching @Bean Function<Request, Response>.
 *
 * Build command (in buildspec.yml):
 *   mvn -Pnative native:compile
 * which produces target/bootstrap — the native executable uploaded to Lambda.
 */
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
