package com.kuldeepbana.urlshortener.encoding;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Base62EncoderTest {

    @Test
    void shouldEncodeZero() {
        assertEquals("0", Base62Encoder.encode(0));
    }

    @Test
    void shouldEncodeSmallNumbers() {
        assertEquals("1", Base62Encoder.encode(1));
        assertEquals("z", Base62Encoder.encode(61));
        assertEquals("10", Base62Encoder.encode(62));
        assertEquals("21", Base62Encoder.encode(125));
    }

    @Test
    void shouldDecodeBase62() {
        assertEquals(125, Base62Encoder.decode("21"));
        assertEquals(62, Base62Encoder.decode("10"));
        assertEquals(61, Base62Encoder.decode("z"));
    }

    @Test
    void shouldRoundTripLargeNumbers() {

        long[] numbers = {
            1L,
            125L,
            100_000L,
            1_000_000_000L,
            365_000_000_000L
        };

        for (long number : numbers) {
            String encoded = Base62Encoder.encode(number);

            assertEquals(
                number,
                Base62Encoder.decode(encoded)
            );
        }
    }

    @Test
    void shouldRejectNegativeNumbers() {
        assertThrows(
            IllegalArgumentException.class,
            () -> Base62Encoder.encode(-1)
        );
    }

    @Test
    void shouldRejectInvalidCharacters() {
        assertThrows(
            IllegalArgumentException.class,
            () -> Base62Encoder.decode("abc@123")
        );
    }

    @Test
    void shouldRejectEmptyCode() {
        assertThrows(
            IllegalArgumentException.class,
            () -> Base62Encoder.decode("")
        );
    }
}
