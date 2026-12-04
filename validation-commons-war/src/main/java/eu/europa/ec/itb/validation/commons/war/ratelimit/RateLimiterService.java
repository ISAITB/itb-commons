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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import eu.europa.ec.itb.validation.commons.RateLimitPolicy;
import eu.europa.ec.itb.validation.commons.config.ApplicationConfig;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Component used to enforce validation rate limits based on a rolling bucket system (requests per minute).
 */
public class RateLimiterService {

    private static final Logger LOG = LoggerFactory.getLogger(RateLimiterService.class);
    private static final RateLimitCheckResult SUCCESS_RESULT = new RateLimitCheckResult(true, null);
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long MAX_TRACKED_KEYS = 100_000L;
    private static final Duration BUCKET_EXPIRY = Duration.ofMinutes(5);
    private final Cache<String, TrackedBucket> buckets;
    private final EnumMap<RateLimitPolicy, Bandwidth> policyBandwidths;
    private final boolean enabled;
    private final boolean warnOnly;

    /**
     * Constructor.
     *
     * @param config The application's configuration.
     */
    public RateLimiterService(ApplicationConfig.RateLimit config) {
        boolean setAsEnabled = false;
        Cache<String, TrackedBucket> bucketsToSet = null;
        EnumMap<RateLimitPolicy, Bandwidth> policyBandwidthsToSet;
        if (config.isEnabled()) {
            setAsEnabled = true;
            policyBandwidthsToSet = new EnumMap<>(RateLimitPolicy.class);
            // Eagerly process and validate the configured capacities to catch errors early on.
            if (config.getCapacity() != null) {
                config.getCapacity().forEach((policy, capacity) -> {
                    if (capacity == null) {
                        LOG.warn("Missing rate limit capacity for [{}]. A default limit of {} per minute will be applied.", policy.getConfigurationKey(), policy.getDefaultCapacity());
                        capacity = policy.getDefaultCapacity();
                    } else if (capacity <= 0) {
                        LOG.warn("Invalid rate limit capacity [{}] configured for [{}] (the configured limit must be a positive integer). A default limit of {} per minute will be applied.", capacity, policy.getConfigurationKey(), policy.getDefaultCapacity());
                        capacity = policy.getDefaultCapacity();
                    }
                    Bandwidth limit = Bandwidth.builder()
                            .capacity(capacity)
                            .refillIntervally(capacity, Duration.ofMinutes(1))
                            .build();
                    policyBandwidthsToSet.put(policy, limit);
                });
            }
            // Make sure we have all bandwidth policies evaluated to log warnings early.
            var policiesToConfigure = EnumSet.allOf(RateLimitPolicy.class);
            policiesToConfigure.removeAll(policyBandwidthsToSet.keySet());
            policiesToConfigure.forEach(policy -> {
                LOG.warn("No rate limit found for [{}]. A default limit of {} per minute will be applied.", policy.getConfigurationKey(), policy.getDefaultCapacity());
                Bandwidth bandwidth = Bandwidth.builder()
                        .capacity(policy.getDefaultCapacity())
                        .refillIntervally(policy.getDefaultCapacity(), Duration.ofMinutes(1))
                        .build();
                policyBandwidthsToSet.put(policy, bandwidth);
            });
            /*
             * Buckets refill fully within a minute, so an idle bucket is equivalent to a new one shortly after its last
             * use. A short expiry therefore does not change behaviour but keeps the cache small, allowing a larger maximum
             * size (entries are per address and policy).
             */
            bucketsToSet = Caffeine.newBuilder()
                    .maximumSize(MAX_TRACKED_KEYS)
                    .expireAfterAccess(BUCKET_EXPIRY)
                    .build();
            // Print summary status in log.
            String limitSummary = Arrays.stream(RateLimitPolicy.values())
                    .map(policy -> "%s(%s)".formatted(policy.getConfigurationKey(), policyBandwidthsToSet.get(policy).getCapacity()))
                    .collect(Collectors.joining(" "));
            LOG.info("Rate limiting enabled ({}) per client IP address{}. Limits per minute: {}.",
                    config.isWarnOnly()?"warnings only":"blocking",
                    (config.getIpHeader() == null || config.getIpHeader().isBlank())?"":" (provided through HTTP header '%s')".formatted(config.getIpHeader()),
                    limitSummary
            );
        } else {
            policyBandwidthsToSet = null;
        }
        this.enabled = setAsEnabled;
        this.buckets = bucketsToSet;
        this.policyBandwidths = policyBandwidthsToSet;
        this.warnOnly = config.isWarnOnly();
    }

    /**
     * Check to see if the request can proceed.
     *
     * @param key The key to check. This combines the client's IP address and requested operation.
     * @param policy The policy to apply.
     * @return The check result.
     */
    public RateLimitCheckResult tryConsume(String key, RateLimitPolicy policy) {
        if (enabled) {
            TrackedBucket trackedBucket = buckets.get(key, k -> newBucket(policy));
            ConsumptionProbe probe = trackedBucket.bucket().tryConsumeAndReturnRemaining(1);
            if (probe.isConsumed()) {
                trackedBucket.limitExceeded().set(false);
                LOG.debug("OK to proceed for [{}].", key);
            } else {
                // Log a warning only for the first exceeding request of a window to avoid flooding the log under abuse.
                boolean firstViolation = trackedBucket.limitExceeded().compareAndSet(false, true);
                if (warnOnly) {
                    logViolation(firstViolation, "Request flagged after exceeding rate limit [{}].", key);
                } else {
                    logViolation(firstViolation, "Request blocked after exceeding rate limit [{}].", key);
                    return new RateLimitCheckResult(false, toRetrySeconds(probe.getNanosToWaitForRefill()));
                }
            }
        }
        return SUCCESS_RESULT;
    }

    /**
     * Log a rate limit violation (as a warning if this is the first violation of the current window).
     *
     * @param firstViolation Whether this is the first violation of the current window.
     * @param message The message to log.
     * @param key The rate limit key.
     */
    private void logViolation(boolean firstViolation, String message, String key) {
        if (firstViolation) {
            LOG.warn(message + " Further violations within the current window are logged at DEBUG level.", key);
        } else {
            LOG.debug(message, key);
        }
    }

    /**
     * Convert the time to wait to a number of seconds, rounding up and returning at least one second.
     *
     * @param nanosToWait The nanoseconds to wait.
     * @return The seconds to wait.
     */
    static long toRetrySeconds(long nanosToWait) {
        long seconds = (nanosToWait / NANOS_PER_SECOND) + ((nanosToWait % NANOS_PER_SECOND) > 0 ? 1 : 0);
        return Math.max(1L, seconds);
    }

    /**
     * Create a new bucket for the provided policy.
     *
     * @param policy The policy to create the bucket for.
     * @return The created bucket.
     */
    private TrackedBucket newBucket(RateLimitPolicy policy) {
        return new TrackedBucket(Bucket.builder()
                .addLimit(Objects.requireNonNull(policyBandwidths.get(policy), "Policy bandwidth missing for [%s]".formatted(policy.getConfigurationKey())))
                .build(), new AtomicBoolean(false));
    }

    /**
     * A bucket alongside a flag recording whether its limit is currently exceeded (used to limit logging).
     *
     * @param bucket The bucket.
     * @param limitExceeded Whether the limit is currently exceeded.
     */
    private record TrackedBucket(Bucket bucket, AtomicBoolean limitExceeded) {}

}
