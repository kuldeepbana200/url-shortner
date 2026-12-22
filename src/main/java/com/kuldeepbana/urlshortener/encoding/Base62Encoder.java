
package com.kuldeepbana.urlshortener.encoding;

import java.util.Arrays;

public final class Base62Encoder {

    private static final String ALPHABET =
        "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    private static final int BASE = ALPHABET.length();

    private static final int[] DECODE_TABLE = new int[128];

    static {
        Arrays.fill(DECODE_TABLE, -1);

        for (int i = 0; i < BASE; i++) {
            DECODE_TABLE[ALPHABET.charAt(i)] = i;
        }
    }

    private Base62Encoder() {
        // Utility class: prevent object creation.
    }

    public static String encode(long number) {

        if (number < 0) {
            throw new IllegalArgumentException(
                "Number cannot be negative"
            );
        }

        if (number == 0) {
            return "0";
        }

        StringBuilder result = new StringBuilder();

        while (number > 0) {
            int remainder = (int) (number % BASE);

            result.append(ALPHABET.charAt(remainder));

            number = number / BASE;
        }

        return result.reverse().toString();
    }

    public static long decode(String shortCode) {

        if (shortCode == null || shortCode.isEmpty()) {
            throw new IllegalArgumentException(
                "Short code cannot be empty"
            );
        }

        long result = 0;

        for (int i = 0; i < shortCode.length(); i++) {

            char character = shortCode.charAt(i);

            int digit = character < DECODE_TABLE.length
                ? DECODE_TABLE[character]
                : -1;

            if (digit == -1) {
                throw new IllegalArgumentException(
                    "Invalid Base62 character: " + character
                );
            }

            try {
                result = Math.addExact(
                    Math.multiplyExact(result, BASE),
                    digit
                );
            } catch (ArithmeticException exception) {
                throw new IllegalArgumentException(
                    "Short code exceeds supported numeric range",
                    exception
                );
            }
        }

        return result;
    }
}
