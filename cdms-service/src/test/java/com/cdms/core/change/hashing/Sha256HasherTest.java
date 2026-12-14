package com.cdms.core.change.hashing;

import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class Sha256HasherTest {

    private final Sha256Hasher hasher =
            new Sha256Hasher();

    @Test
    void shouldGenerateKnownSha256Hash() {

        String result = hasher.hash("abc");

        assertEquals(
                "ba7816bf8f01cfea414140de5dae2223"
                + "b00361a396177a9cb410ff61f20015ad",
                result
        );
    }

    @Test
    void shouldGenerateKnownHashForEmptyString() {

        String result = hasher.hash("");

        assertEquals(
                "e3b0c44298fc1c149afbf4c8996fb924"
                + "27ae41e4649b934ca495991b7852b855",
                result
        );
    }

    @Test
    void shouldGenerateLowercaseHexadecimalHash() {

        String result = hasher.hash("PHONE001");

        assertEquals(64, result.length());

        assertTrue(
                result.matches("[0-9a-f]{64}")
        );
    }

    @Test
    void shouldProduceSameHashForSameContent() {

        assertEquals(
                hasher.hash("White"),
                hasher.hash("White")
        );
    }

    @Test
    void shouldProduceDifferentHashForDifferentContent() {

        assertNotEquals(
                hasher.hash("White"),
                hasher.hash("Red")
        );
    }

    @Test
    void shouldRejectNullContent() {

        assertThrows(
                NullPointerException.class,
                () -> hasher.hash(null)
        );
    }

    @Test
    void shouldGenerateConsistentUnicodeHash() {

        String content = "Điện thoại màu trắng";

        assertEquals(
                hasher.hash(content),
                hasher.hash(content)
        );

        assertNotEquals(
                hasher.hash(content),
                hasher.hash("Dien thoai mau trang")
        );
    }

    @Test
    void shouldBeSafeUnderConcurrentCalls() {

        var inputs = IntStream.range(0, 1000)
                .mapToObj(i -> "PRODUCT-" + i)
                .toList();

        var sequential = inputs.stream()
                .map(hasher::hash)
                .toList();

        var concurrent = inputs.parallelStream()
                .map(hasher::hash)
                .toList();

        assertEquals(sequential, concurrent);
    }
}