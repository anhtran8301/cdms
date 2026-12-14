package com.cdms.core.change.hashing;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
public class Sha256Hasher {

    private static final String ALGORITHM = "SHA-256";

    public String hash(String content) {

        Objects.requireNonNull(
                content,
                "Content must not be null"
        );

        try {

            MessageDigest digest =
                    MessageDigest.getInstance(ALGORITHM);

            byte[] input = content.getBytes(
                    StandardCharsets.UTF_8
            );

            byte[] hashed = digest.digest(input);

            return HexFormat.of().formatHex(hashed);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "SHA-256 algorithm is unavailable",
                    exception
            );
        }
    }
}