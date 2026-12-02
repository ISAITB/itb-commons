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
import eu.europa.ec.itb.validation.commons.auth.AuthenticationChecks.UsernameToken;
import eu.europa.ec.itb.validation.commons.auth.NonceRegistry;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.binding.soap.interceptor.AbstractSoapInterceptor;
import org.apache.cxf.helpers.DOMUtils;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.Phase;
import org.w3c.dom.Element;

import javax.xml.namespace.QName;
import java.time.Clock;
import java.util.HashSet;
import java.util.Set;

/**
 * CXF interceptor enforcing the WS-Security UsernameToken authentication configured for the GITB SOAP API's operations.
 * <p>
 * HTTP Basic authentication (that also protects the WSDL) is handled separately by {@link SoapBasicAuthenticationInterceptor}.
 * When both are configured, both must pass. As a token can only be provided in a SOAP message, WSDL (GET) requests are
 * not checked here.
 */
public class SoapAuthenticationInterceptor extends AbstractSoapInterceptor {

    private static final QName SECURITY_NAME = new QName(AuthenticationChecks.WSSE_NS, "Security");

    private final DomainConfigCache<? extends DomainConfig> domainConfigs;
    private final NonceRegistry nonces;
    private final Clock clock;

    /**
     * Constructor.
     *
     * @param domainConfigs The domain configurations.
     * @param nonces The nonce registry.
     * @param clock The clock to use.
     */
    public SoapAuthenticationInterceptor(DomainConfigCache<? extends DomainConfig> domainConfigs, NonceRegistry nonces, Clock clock) {
        super(Phase.PRE_PROTOCOL);
        this.domainConfigs = domainConfigs;
        this.nonces = nonces;
        this.clock = clock;
    }

    @Override
    public Set<QName> getUnderstoodHeaders() {
        // Avoid faults for clients that flag the security header as mustUnderstand.
        Set<QName> understood = new HashSet<>();
        understood.add(SECURITY_NAME);
        return understood;
    }

    @Override
    public void handleMessage(SoapMessage message) throws Fault {
        if ("GET".equalsIgnoreCase((String) message.get(Message.HTTP_REQUEST_METHOD))) {
            return;
        }
        var auth = SoapAuthSupport.resolveAuth(message, domainConfigs);
        if (auth == null || !auth.isTokenEnabled()) {
            return;
        }
        if (!AuthenticationChecks.checkUsernameToken(extractToken(message), auth.tokenUsername(), auth.tokenPassword(), auth.tokenPasswordType(), auth.tokenMaxAge(), clock.instant(), nonces)) {
            SoapFault fault = new SoapFault("Authentication failed", new QName(AuthenticationChecks.WSSE_NS, "FailedAuthentication"));
            fault.setStatusCode(401);
            throw fault;
        }
    }

    private UsernameToken extractToken(SoapMessage message) {
        for (var header : message.getHeaders()) {
            if (SECURITY_NAME.equals(header.getName()) && header.getObject() instanceof Element security) {
                Element token = firstChild(security, "UsernameToken");
                if (token != null) {
                    Element password = firstChild(token, "Password");
                    return new UsernameToken(
                            text(firstChild(token, "Username")),
                            text(password),
                            password == null ? null : password.getAttribute("Type"),
                            text(firstChild(token, "Nonce")),
                            text(firstChildNs(token, AuthenticationChecks.WSU_NS, "Created"))
                    );
                }
            }
        }
        return null;
    }

    private Element firstChild(Element parent, String localName) {
        return firstChildNs(parent, AuthenticationChecks.WSSE_NS, localName);
    }

    private Element firstChildNs(Element parent, String namespace, String localName) {
        for (Element child : DOMUtils.getChildrenWithName(parent, namespace, localName)) {
            return child;
        }
        return null;
    }

    private String text(Element element) {
        return element == null ? null : element.getTextContent();
    }

}
