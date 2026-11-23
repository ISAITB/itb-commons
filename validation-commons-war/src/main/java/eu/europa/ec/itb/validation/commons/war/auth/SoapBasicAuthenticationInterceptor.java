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

import eu.europa.ec.itb.validation.commons.auth.AuthenticationChecks;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

/**
 * CXF interceptor enforcing HTTP Basic authentication on the GITB SOAP API, including the retrieval of its WSDL.
 * <p>
 * This must run in a phase before {@code read}, as CXF's own WSDL handler (which responds to {@code ?wsdl} requests and ends
 * the interceptor chain) runs in that phase. It is therefore realised as an interceptor of plain messages, applying to all
 * HTTP methods. A failure results in a plain HTTP 401 response with a Basic authentication challenge.
 */
public class SoapBasicAuthenticationInterceptor extends AbstractPhaseInterceptor<Message> {

    private final DomainConfigCache<? extends DomainConfig> domainConfigs;

    /**
     * Constructor.
     *
     * @param domainConfigs The domain configurations.
     */
    public SoapBasicAuthenticationInterceptor(DomainConfigCache<? extends DomainConfig> domainConfigs) {
        super(Phase.RECEIVE);
        this.domainConfigs = domainConfigs;
    }

    @Override
    public void handleMessage(Message message) throws Fault {
        var auth = SoapAuthSupport.resolveAuth(message, domainConfigs);
        if (auth == null || !auth.isBasicEnabled()) {
            return;
        }
        var request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
        if (!AuthenticationChecks.checkBasic(request.getHeader("Authorization"), auth.basicUsername(), auth.basicPassword())) {
            var response = (HttpServletResponse) message.get(AbstractHTTPDestination.HTTP_RESPONSE);
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader("WWW-Authenticate", "Basic realm=\"validator\"");
            // Stop processing without a SOAP response (also prevents the WSDL from being returned).
            message.getInterceptorChain().abort();
        }
    }

}
