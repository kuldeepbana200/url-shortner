package com.kuldeepbana.urlshortener;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Main entry point for the URL Shortener application.
 *
 * We start with a modular monolith: one deployable Spring Boot application,
 * with clear package boundaries that can evolve independently as the system grows.
 */
@SpringBootApplication
public class UrlShortenerApplication {

    public static void main(String[] args) {
        SpringApplication.run(UrlShortenerApplication.class, args);
    }
}
