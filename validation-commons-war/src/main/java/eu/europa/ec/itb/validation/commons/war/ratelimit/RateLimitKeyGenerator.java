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

package eu.europa.ec.itb.validation.commons.war.ratelimit;

import eu.europa.ec.itb.validation.commons.RateLimitPolicy;
import eu.europa.ec.itb.validation.commons.config.ApplicationConfig;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Component used to create the key to use for rate limit checking of requests.
 * <p>
 * Client addresses are only ever parsed as IP literals (never resolved through DNS). IPv6 addresses are grouped by their
 * /64 prefix given that a single client typically controls a complete /64 network.
 */
public class RateLimitKeyGenerator {

    private static final Logger LOG = LoggerFactory.getLogger(RateLimitKeyGenerator.class);
    private static final Pattern IPV4_PATTERN = Pattern.compile("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$");
    private static final Pattern IPV6_PATTERN = Pattern.compile("^[0-9a-fA-F:.]+$");
    private static final int IPV6_PREFIX_BYTES = 8;
    private final Function<HttpServletRequest, String> addressExtractor;
    private final AtomicBoolean missingHeaderWarningLogged = new AtomicBoolean(false);

    /**
     * Constructor.
     *
     * @param config The application configuration.
     */
    public RateLimitKeyGenerator(ApplicationConfig.RateLimit config) {
        if (config.getIpHeader() == null || config.getIpHeader().isBlank()) {
            // No IP header configured - use the remote address as stated in the request.
            addressExtractor = ServletRequest::getRemoteAddr;
        } else {
            // IP header configured (in case of proxy usage) - use this with the remote address as stated in the request as the fallback.
            String ipHeader = config.getIpHeader().trim();
            addressExtractor = request -> {
                String headerValue = request.getHeader(ipHeader);
                if (headerValue == null || headerValue.isBlank()) {
                    if (missingHeaderWarningLogged.compareAndSet(false, true)) {
                        LOG.warn("Expected address header [{}] not found in request. Falling back to the request's remote address (further occurrences are logged at DEBUG level).", ipHeader);
                    } else {
                        LOG.debug("Expected address header [{}] not found in request.", ipHeader);
                    }
                    return request.getRemoteAddr();
                } else {
                    // In case of a list of addresses (e.g. X-Forwarded-For) consider the right-most one, i.e. the one added by the closest proxy.
                    String[] parts = headerValue.split(",");
                    String candidate = parts[parts.length - 1].trim();
                    if (parseAddress(candidate).isPresent()) {
                        return candidate;
                    } else {
                        LOG.debug("Invalid address [{}] found in header [{}]. Falling back to the request's remote address.", candidate, ipHeader);
                        return request.getRemoteAddr();
                    }
                }
            };
        }
    }

    /**
     * Generate the key to use for the provided request and policy.
     *
     * @param request The request to check.
     * @param policy The applicable policy.
     * @return The key to use.
     */
    public String generate(HttpServletRequest request, RateLimitPolicy policy) {
        String originalAddress = addressExtractor.apply(request);
        String normalizedAddress = normalizeAddress(originalAddress);
        return normalizedAddress+"|"+policy.getConfigurationKey();
    }

    /**
     * Normalise the address so that the same logical client is always treated in the same way. IPv6 addresses are
     * reduced to their /64 prefix.
     *
     * @param ip The address to process.
     * @return The normalised address (or the original value if this is not a valid IP literal).
     */
    private String normalizeAddress(String ip) {
        return parseAddress(ip).map(address -> {
            if (address instanceof Inet6Address) {
                byte[] bytes = address.getAddress();
                Arrays.fill(bytes, IPV6_PREFIX_BYTES, bytes.length, (byte) 0);
                try {
                    return InetAddress.getByAddress(bytes).getHostAddress() + "/64";
                } catch (UnknownHostException e) {
                    // Cannot happen for a 16-byte array.
                    return address.getHostAddress();
                }
            } else {
                return address.getHostAddress();
            }
        }).orElse(ip);
    }

    /**
     * Parse the provided value as an IP literal, making sure that no DNS lookup takes place.
     *
     * @param value The value to parse.
     * @return The parsed address (empty if the value is not a valid IP literal).
     */
    static Optional<InetAddress> parseAddress(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String candidate = value.trim();
        if (candidate.startsWith("[") && candidate.endsWith("]")) {
            candidate = candidate.substring(1, candidate.length() - 1);
        }
        int zoneIndex = candidate.indexOf('%');
        if (zoneIndex > 0 && candidate.indexOf(':') >= 0) {
            // Drop IPv6 zone identifiers.
            candidate = candidate.substring(0, zoneIndex);
        }
        boolean isIpv4Literal = IPV4_PATTERN.matcher(candidate).matches();
        // Containing a colon means that InetAddress treats this strictly as an IPv6 literal (no lookup is made).
        boolean isIpv6Literal = candidate.indexOf(':') >= 0 && IPV6_PATTERN.matcher(candidate).matches();
        if (isIpv4Literal || isIpv6Literal) {
            try {
                return Optional.of(InetAddress.getByName(candidate));
            } catch (UnknownHostException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

}
