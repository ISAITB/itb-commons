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

package eu.europa.ec.itb.validation.commons.config;

import org.apache.commons.lang3.StringUtils;

import java.time.Duration;

/**
 * The authentication requirements for calls made to the validator's REST and GITB APIs.
 * <p>
 * Each mechanism is active when its properties are set. When multiple mechanisms are active all must pass.
 *
 * @param rest The requirements for the validator's own REST API.
 * @param gitbRest The requirements for the GITB REST API (used by the Interoperability Test Bed).
 * @param soap The requirements for the GITB SOAP API (used by the Interoperability Test Bed).
 */
public record AuthConfig(HttpAuth rest, HttpAuth gitbRest, SoapAuth soap) {

    /** The default name of the HTTP header used for API key authentication. */
    public static final String DEFAULT_API_KEY_HEADER = "ITB-API-KEY";
    /** The default maximum age (and clock skew) tolerated for WS-Security tokens. */
    public static final Duration DEFAULT_TOKEN_MAX_AGE = Duration.ofSeconds(300);

    /** The default way of providing the password of WS-Security tokens (the Test Bed's default). */
    public static final TokenPasswordType DEFAULT_TOKEN_PASSWORD_TYPE = TokenPasswordType.DIGEST;

    /**
     * The way a WS-Security UsernameToken provides its password.
     */
    public enum TokenPasswordType {

        /** A digest calculated from the password, a nonce and the token's creation time. */
        DIGEST,
        /** The password as plain text. */
        TEXT

    }

    /**
     * @return A configuration with no authentication required.
     */
    public static AuthConfig none() {
        return new AuthConfig(
                new HttpAuth(DEFAULT_API_KEY_HEADER, null, null, null),
                new HttpAuth(DEFAULT_API_KEY_HEADER, null, null, null),
                new SoapAuth(null, null, null, null, DEFAULT_TOKEN_PASSWORD_TYPE, DEFAULT_TOKEN_MAX_AGE)
        );
    }

    /**
     * Authentication requirements for a REST-style API (an API key header and/or HTTP Basic).
     *
     * @param apiKeyHeader The name of the HTTP header carrying the API key.
     * @param apiKey The expected API key.
     * @param basicUsername The expected HTTP Basic username.
     * @param basicPassword The expected HTTP Basic password.
     */
    public record HttpAuth(String apiKeyHeader, String apiKey, String basicUsername, String basicPassword) {

        /**
         * @return True if an API key is required.
         */
        public boolean isApiKeyEnabled() {
            return StringUtils.isNotEmpty(apiKey);
        }

        /**
         * @return True if HTTP Basic authentication is required.
         */
        public boolean isBasicEnabled() {
            return StringUtils.isNotEmpty(basicUsername);
        }

        /**
         * @return True if any mechanism is required.
         */
        public boolean isEnabled() {
            return isApiKeyEnabled() || isBasicEnabled();
        }

        @Override
        public String toString() {
            return "HttpAuth[apiKeyHeader=%s, apiKey=%s, basicUsername=%s, basicPassword=%s]".formatted(
                    apiKeyHeader, mask(apiKey), basicUsername, mask(basicPassword));
        }
    }

    /**
     * Authentication requirements for the GITB SOAP API.
     *
     * @param basicUsername The expected HTTP Basic username.
     * @param basicPassword The expected HTTP Basic password.
     * @param tokenUsername The expected WS-Security UsernameToken username.
     * @param tokenPassword The expected WS-Security UsernameToken password.
     * @param tokenPasswordType The only way in which the UsernameToken may provide its password.
     * @param tokenMaxAge The tolerated age (and clock skew) of a UsernameToken, also used as the nonce cache lifetime basis.
     */
    public record SoapAuth(String basicUsername, String basicPassword, String tokenUsername, String tokenPassword, TokenPasswordType tokenPasswordType, Duration tokenMaxAge) {

        /**
         * @return True if HTTP Basic authentication is required.
         */
        public boolean isBasicEnabled() {
            return StringUtils.isNotEmpty(basicUsername);
        }

        /**
         * @return True if a WS-Security UsernameToken is required.
         */
        public boolean isTokenEnabled() {
            return StringUtils.isNotEmpty(tokenUsername);
        }

        /**
         * @return True if any mechanism is required.
         */
        public boolean isEnabled() {
            return isBasicEnabled() || isTokenEnabled();
        }

        @Override
        public String toString() {
            return "SoapAuth[basicUsername=%s, basicPassword=%s, tokenUsername=%s, tokenPassword=%s, tokenPasswordType=%s, tokenMaxAge=%s]".formatted(
                    basicUsername, mask(basicPassword), tokenUsername, mask(tokenPassword), tokenPasswordType, tokenMaxAge);
        }
    }

    private static String mask(String secret) {
        return secret == null ? null : "****";
    }

}
