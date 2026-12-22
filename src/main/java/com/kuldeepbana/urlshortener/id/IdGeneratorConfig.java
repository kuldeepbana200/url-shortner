package com.kuldeepbana.urlshortener.id;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class IdGeneratorConfig {

    @Bean
    public IdGenerator idGenerator(
        IdBlockAllocator blockAllocator,
        @Value("${app.id-generator.block-size:10000}")
        int blockSize
    ) {
        return new BlockIdGenerator(
            blockAllocator,
            blockSize
        );
    }
}
