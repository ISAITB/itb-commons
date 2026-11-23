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

package eu.europa.ec.itb.validation.commons.web.rest;

import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the authentication interceptor for the validator's REST APIs (always active, but a no-op when no
 * authentication is configured for a domain).
 */
@Component
public class RestAuthenticationConfig implements WebMvcConfigurer {

    private final DomainConfigCache<? extends DomainConfig> domainConfigs;

    /**
     * Constructor.
     *
     * @param domainConfigs The domain configurations.
     */
    public RestAuthenticationConfig(DomainConfigCache<? extends DomainConfig> domainConfigs) {
        this.domainConfigs = domainConfigs;
    }

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        // Run before any other interceptor (e.g. rate limiting).
        registry.addInterceptor(new RestAuthenticationInterceptor(domainConfigs)).order(Ordered.HIGHEST_PRECEDENCE);
    }

}
