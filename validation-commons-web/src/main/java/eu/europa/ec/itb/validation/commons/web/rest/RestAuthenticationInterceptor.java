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

import eu.europa.ec.itb.validation.commons.auth.AuthenticationChecks;
import eu.europa.ec.itb.validation.commons.config.AuthConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import eu.europa.ec.itb.validation.commons.web.errors.UnauthorizedException;
import eu.europa.ec.itb.validation.commons.web.rest.gitb.BaseGitbRestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

/**
 * Interceptor that enforces the authentication configured for the validator's REST APIs.
 * <p>
 * It applies to calls handled by subclasses of {@link BaseGitbRestController} (using the domain's GITB REST settings) and
 * of {@link BaseRestController} (using the domain's REST settings). For the latter only operations that are tied to a domain
 * (i.e. that have a {@code domain} path variable) are protected, and operations marked with {@link AuthExempt} (e.g.
 * healthchecks) are left open. All configured mechanisms must pass.
 */
public class RestAuthenticationInterceptor implements HandlerInterceptor {

    private final DomainConfigCache<? extends DomainConfig> domainConfigs;

    /**
     * Constructor.
     *
     * @param domainConfigs The domain configurations.
     */
    public RestAuthenticationInterceptor(DomainConfigCache<? extends DomainConfig> domainConfigs) {
        this.domainConfigs = domainConfigs;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod handlerMethod) {
            boolean gitb = handlerMethod.getBean() instanceof BaseGitbRestController<?>;
            boolean rest = handlerMethod.getBean() instanceof BaseRestController<?, ?, ?, ?> && !handlerMethod.hasMethodAnnotation(AuthExempt.class);
            if (gitb || rest) {
                var uriVariables = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
                String domain = uriVariables == null ? null : uriVariables.get("domain");
                if (domain != null) {
                    // Use the requested domain's own settings (not those of an aliased domain).
                    var domainConfig = domainConfigs.getConfigForDomainName(domain, false, false);
                    if (domainConfig != null && domainConfig.isDefined()) {
                        check(request, gitb ? domainConfig.getAuth().gitbRest() : domainConfig.getAuth().rest());
                    }
                    // Unknown domains are left to the controller to report as not found.
                }
            }
        }
        return true;
    }

    private void check(HttpServletRequest request, AuthConfig.HttpAuth auth) {
        if (!auth.isEnabled()) {
            return;
        }
        boolean ok = true;
        if (auth.isApiKeyEnabled()) {
            ok = AuthenticationChecks.checkApiKey(request.getHeader(auth.apiKeyHeader()), auth.apiKey());
        }
        if (auth.isBasicEnabled()) {
            ok = AuthenticationChecks.checkBasic(request.getHeader("Authorization"), auth.basicUsername(), auth.basicPassword()) && ok;
        }
        if (!ok) {
            throw new UnauthorizedException(auth.isBasicEnabled());
        }
    }

}
