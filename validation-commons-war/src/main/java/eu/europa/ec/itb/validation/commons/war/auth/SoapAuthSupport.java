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

import eu.europa.ec.itb.validation.commons.config.AuthConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.cxf.message.Message;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

/**
 * Helper shared by the interceptors enforcing authentication on the GITB SOAP API.
 * <p>
 * The domain is resolved from the endpoint path ({@code /{domainName}/validation}), which is the same for all validators.
 */
final class SoapAuthSupport {

    private static final String SUFFIX = "/validation";

    private SoapAuthSupport() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Get the SOAP authentication requirements for the domain targeted by the message.
     *
     * @param message The message.
     * @param domainConfigs The domain configurations.
     * @return The requirements, or null if the message does not target the validation endpoint of a known domain.
     */
    static AuthConfig.SoapAuth resolveAuth(Message message, DomainConfigCache<? extends DomainConfig> domainConfigs) {
        var request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
        if (request == null || request.getPathInfo() == null) {
            return null;
        }
        String path = request.getPathInfo();
        if (!path.endsWith(SUFFIX)) {
            return null;
        }
        String domainName = path.substring(0, path.length() - SUFFIX.length());
        if (domainName.startsWith("/")) {
            domainName = domainName.substring(1);
        }
        // Use the requested domain's own settings (not those of an aliased domain).
        var config = domainConfigs.getConfigForDomainName(domainName, false, false);
        if (config != null && config.isDefined()) {
            return config.getAuth().soap();
        }
        return null;
    }

}
