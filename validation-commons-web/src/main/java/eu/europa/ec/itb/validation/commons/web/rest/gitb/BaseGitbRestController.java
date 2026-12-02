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

package eu.europa.ec.itb.validation.commons.web.rest.gitb;

import eu.europa.ec.itb.validation.commons.LocalisationHelper;
import eu.europa.ec.itb.validation.commons.Utils;
import eu.europa.ec.itb.validation.commons.ValidatorChannel;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import eu.europa.ec.itb.validation.commons.config.WebDomainConfig;
import eu.europa.ec.itb.validation.commons.gitb.GitbModelConverter;
import eu.europa.ec.itb.validation.commons.gitb.GitbValidationService;
import eu.europa.ec.itb.validation.commons.gitb.RequestContext;
import eu.europa.ec.itb.validation.commons.web.errors.NotFoundException;
import eu.europa.ec.itb.validation.commons.web.rest.BaseErrorHandler;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;

import static eu.europa.ec.itb.validation.commons.web.Constants.MDC_DOMAIN;

/**
 * Base class for the controllers realising the REST variant of the GITB validation service API. It provides the
 * common processing, leaving subclasses to define the API's mappings (that differ per validator) and to supply the
 * validator's service implementation.
 *
 * @param <T> The domain configuration type.
 */
public abstract class BaseGitbRestController<T extends WebDomainConfig> {

    /** The name of the validation input used to specify the locale. */
    private static final String INPUT_LOCALE = "locale";

    @Autowired
    protected DomainConfigCache<T> domainConfigs;

    /**
     * The domain configurations resolved for a request.
     *
     * @param requested The configuration for the domain as requested (before resolving aliases).
     * @param resolved The configuration after resolving domain aliases.
     * @param <T> The domain configuration type.
     */
    protected record ResolvedDomain<T>(T requested, T resolved) {}

    /**
     * Get the validator's GITB service implementation for the given domain.
     *
     * @param resolved The alias-resolved domain configuration.
     * @param requested The requested domain configuration.
     * @return The service.
     */
    protected abstract GitbValidationService getValidationService(T resolved, T requested);

    /**
     * Resolve the domain of a call.
     *
     * @param domain The domain identifier provided in the call.
     * @return The domain configurations.
     * @throws NotFoundException If the domain does not exist or does not support the GITB REST API.
     */
    protected ResolvedDomain<T> resolveDomain(String domain) {
        var requested = domainConfigs.getConfigForDomainName(domain, true, false);
        if (requested == null || !requested.isDefined() || !requested.getChannels().contains(ValidatorChannel.GITB_REST_API)) {
            throw new NotFoundException(domain);
        }
        MDC.put(MDC_DOMAIN, domain);
        return new ResolvedDomain<>(requested, domainConfigs.getConfigForDomainName(domain));
    }

    /**
     * Process a call to get the module definition.
     *
     * @param domain The domain identifier.
     * @return The response.
     */
    protected com.gitb.model.vs.GetModuleDefinitionResponse doGetModuleDefinition(String domain) {
        var resolved = resolveDomain(domain);
        return GitbModelConverter.toModel(getValidationService(resolved.resolved(), resolved.requested()).getModuleDefinition());
    }

    /**
     * Process a validation call.
     *
     * @param domain The domain identifier.
     * @param request The request.
     * @param context The transport-level information.
     * @return The response.
     */
    protected com.gitb.model.vs.ValidationResponse doValidate(String domain, com.gitb.model.vs.ValidateRequest request, RequestContext context) {
        var resolved = resolveDomain(domain);
        var jaxbRequest = GitbModelConverter.toJaxb(request);
        String locale = null;
        var localeInputs = Utils.getInputFor(jaxbRequest, INPUT_LOCALE);
        if (!localeInputs.isEmpty()) {
            locale = localeInputs.get(0).getValue();
        }
        var domainConfig = resolved.resolved();
        BaseErrorHandler.recordLocaliser(new LocalisationHelper(domainConfig, Utils.resolveRequestLocale(domainConfig, locale, context == null ? null : context.localeHeader())));
        var response = getValidationService(resolved.resolved(), resolved.requested()).validate(jaxbRequest, context);
        return GitbModelConverter.toModel(response);
    }

}
