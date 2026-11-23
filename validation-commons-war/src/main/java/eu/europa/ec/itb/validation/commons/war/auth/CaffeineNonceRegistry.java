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

package eu.europa.ec.itb.validation.commons.war.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import eu.europa.ec.itb.validation.commons.auth.NonceRegistry;

import java.time.Duration;

/**
 * Bounded, in-memory nonce registry with per-entry expiry.
 */
public class CaffeineNonceRegistry implements NonceRegistry {

    private static final long MAXIMUM_SIZE = 100_000;

    private final Cache<String, Duration> cache = Caffeine.newBuilder()
            .maximumSize(MAXIMUM_SIZE)
            .expireAfter(new Expiry<String, Duration>() {
                @Override
                public long expireAfterCreate(String key, Duration value, long currentTime) {
                    return value.toNanos();
                }

                @Override
                public long expireAfterUpdate(String key, Duration value, long currentTime, long currentDuration) {
                    return currentDuration;
                }

                @Override
                public long expireAfterRead(String key, Duration value, long currentTime, long currentDuration) {
                    return currentDuration;
                }
            })
            .build();

    @Override
    public boolean register(String nonce, Duration ttl) {
        // putIfAbsent is atomic, so concurrent replays cannot both succeed.
        return cache.asMap().putIfAbsent(nonce, ttl) == null;
    }

}
