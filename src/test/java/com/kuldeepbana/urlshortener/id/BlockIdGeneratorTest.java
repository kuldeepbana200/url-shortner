package com.kuldeepbana.urlshortener.id;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockIdGeneratorTest {

    @Test
    void shouldGenerateSequentialIds() {

        IdBlockAllocator allocator =
            () -> new IdBlock(1, 5);

        IdGenerator generator =
            new BlockIdGenerator(allocator, 5);

        assertEquals(1, generator.nextId());
        assertEquals(2, generator.nextId());
        assertEquals(3, generator.nextId());
    }

    @Test
    void shouldAllocateNewBlockWhenCurrentBlockExhausts() {

        AtomicInteger allocationCount =
            new AtomicInteger();

        IdBlockAllocator allocator = () -> {

            int blockNumber =
                allocationCount.getAndIncrement();

            long start = blockNumber * 5L + 1;

            return new IdBlock(start, start + 4);
        };

        IdGenerator generator =
            new BlockIdGenerator(allocator, 5);

        for (int i = 1; i <= 12; i++) {
            assertEquals(i, generator.nextId());
        }

        assertEquals(3, allocationCount.get());
    }

    @Test
    void shouldNotAllocateBlockForEveryRequest() {

        AtomicInteger allocationCount =
            new AtomicInteger();

        IdBlockAllocator allocator = () -> {
            allocationCount.incrementAndGet();
            return new IdBlock(1, 100);
        };

        IdGenerator generator =
            new BlockIdGenerator(allocator, 100);

        for (int i = 0; i < 50; i++) {
            generator.nextId();
        }

        assertEquals(1, allocationCount.get());
    }
}
