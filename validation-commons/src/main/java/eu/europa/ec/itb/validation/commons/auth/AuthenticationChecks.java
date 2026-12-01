/*
 * Copyright (C) 2026 European Union
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European Commission - subsequent
 * versions of the EUPL (the "Licence"); You may not use this work except in compliance with the Licence.
 *
 * You may obtain a copy of the Licence at:
 *
 * https://interoperable-europe.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the Licence is distributed on an
 * "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the Licence for
 * the specific language governing permissions and limitations under the Licence.
 */

package eu.europa.ec.itb.validation.commons.auth;

import eu.europa.ec.itb.validation.commons.config.AuthConfig;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Optional;

/**
 * Pure functions to verify the credentials the Interoperability Test Bed can send when calling a validator.
 * <p>
 * Nothing is logged here and secrets are never included in exception messages.
 */
public final class AuthenticationChecks {

    /** The WS-Security (secext) namespace. */
    public static final String WSSE_NS = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd";
    /** The WS-Security utility namespace. */
    public static final String WSU_NS = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd";
    /** The password type URI for digest passwords. */
    public static final String PASSWORD_TYPE_DIGEST = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest";
    /** The password type URI for text passwords. */
    public static final String PASSWORD_TYPE_TEXT = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText";

    private AuthenticationChecks() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * HTTP Basic credentials.
     *
     * @param username The username.
     * @param password The password.
     */
    public record Credentials(String username, String password) {
        @Override
        public String toString() {
            return "Credentials[username=%s, password=****]".formatted(username);
        }
    }

    /**
     * A WS-Security UsernameToken as received.
     *
     * @param username The username.
     * @param password The password (plain text or digest).
     * @param passwordType The password type URI (may be null, meaning text).
     * @param nonce The Base64 nonce (digest only).
     * @param created The created timestamp as text (digest only).
     */
    public record UsernameToken(String username, String password, String passwordType, String nonce, String created) {
        @Override
        public String toString() {
            return "UsernameToken[username=%s, passwordType=%s]".formatted(username, passwordType);
        }
    }

    /**
     * Parse an HTTP Basic Authorization header.
     *
     * @param authorizationHeader The header value (may be null).
     * @return The credentials, or empty if the header is missing or malformed.
     */
    public static Optional<Credentials> parseBasic(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.length() < 6
                || !authorizationHeader.regionMatches(true, 0, "Basic ", 0, 6)) {
            return Optional.empty();
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(authorizationHeader.substring(6).trim()), StandardCharsets.UTF_8);
            int separator = decoded.indexOf(':');
            if (separator < 0) {
                return Optional.empty();
            }
            return Optional.of(new Credentials(decoded.substring(0, separator), decoded.substring(separator + 1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Compare two secrets in constant time.
     *
     * @param expected The expected value.
     * @param provided The provided value.
     * @return True if both are non-null and equal.
     */
    public static boolean secretEquals(String expected, String provided) {
        if (expected == null || provided == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Check an HTTP Basic Authorization header.
     *
     * @param authorizationHeader The received header value.
     * @param expectedUsername The expected username.
     * @param expectedPassword The expected password.
     * @return True if the credentials match.
     */
    public static boolean checkBasic(String authorizationHeader, String expectedUsername, String expectedPassword) {
        return parseBasic(authorizationHeader)
                .map(credentials -> {
                    // Evaluate both comparisons to keep timing independent of which one fails.
                    boolean userMatches = secretEquals(expectedUsername, credentials.username());
                    boolean passwordMatches = secretEquals(expectedPassword, credentials.password());
                    return userMatches && passwordMatches;
                })
                .orElse(false);
    }

    /**
     * Check an API key.
     *
     * @param providedValue The received header value.
     * @param expectedKey The expected key.
     * @return True if the key matches.
     */
    public static boolean checkApiKey(String providedValue, String expectedKey) {
        return secretEquals(expectedKey, providedValue);
    }

    /**
     * Check a WS-Security UsernameToken.
     *
     * @param token The received token (may be null).
     * @param expectedUsername The expected username.
     * @param expectedPassword The expected password.
     * @param expectedType The only accepted way of providing the password.
     * @param maxAge The tolerated difference between the token's creation time and now (digest only).
     * @param now The current time.
     * @param nonces The registry used to detect replays of digest tokens.
     * @return True if the token is valid.
     */
    public static boolean checkUsernameToken(UsernameToken token, String expectedUsername, String expectedPassword, AuthConfig.TokenPasswordType expectedType, Duration maxAge, Instant now, NonceRegistry nonces) {
        if (token == null) {
            return false;
        }
        boolean userMatches = secretEquals(expectedUsername, token.username());
        if (expectedType == AuthConfig.TokenPasswordType.TEXT) {
            // A token that does not specify its type provides the password as text.
            boolean typeMatches = token.passwordType() == null || token.passwordType().isEmpty() || token.passwordType().endsWith("#PasswordText");
            boolean passwordMatches = secretEquals(expectedPassword, token.password());
            return typeMatches && userMatches && passwordMatches;
        }
        boolean typeMatches = token.passwordType() != null && token.passwordType().endsWith("#PasswordDigest");
        return typeMatches && userMatches && checkDigest(token, expectedPassword, maxAge, now, nonces);
    }

    private static boolean checkDigest(UsernameToken token, String expectedPassword, Duration maxAge, Instant now, NonceRegistry nonces) {
        if (token.nonce() == null || token.nonce().isBlank() || token.created() == null || token.created().isBlank() || token.password() == null) {
            return false;
        }
        Instant created;
        try {
            created = Instant.parse(token.created().trim());
        } catch (DateTimeParseException e) {
            return false;
        }
        if (Duration.between(created, now).abs().compareTo(maxAge) > 0) {
            return false;
        }
        byte[] nonceBytes;
        try {
            nonceBytes = Base64.getDecoder().decode(token.nonce().trim());
        } catch (IllegalArgumentException e) {
            return false;
        }
        String expectedDigest = calculateDigest(nonceBytes, token.created(), expectedPassword);
        if (!secretEquals(expectedDigest, token.password().trim())) {
            return false;
        }
        // Only register the nonce once the digest is proven valid so that invalid calls cannot fill the registry.
        return nonces.register(token.nonce().trim(), maxAge.multipliedBy(2));
    }

    /**
     * Calculate a password digest as Base64(SHA-1(nonce + created + password)).
     *
     * @param nonceBytes The decoded nonce.
     * @param created The created timestamp, exactly as sent.
     * @param password The password.
     * @return The digest.
     */
    public static String calculateDigest(byte[] nonceBytes, String created, String password) {
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(nonceBytes);
            sha1.update(created.getBytes(StandardCharsets.UTF_8));
            sha1.update(password.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(sha1.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 not available", e);
        }
    }

}
