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

import eu.europa.ec.itb.validation.commons.auth.NonceRegistry;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import org.apache.cxf.Bus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Bean configuration for the authentication of calls to the GITB SOAP API.
 */
@Configuration
public class GitbAuthenticationConfig {

    /**
     * @return The registry of nonces used to detect replayed WS-Security tokens.
     */
    @Bean
    public NonceRegistry nonceRegistry() {
        return new CaffeineNonceRegistry();
    }

    /**
     * Construct the CXF interceptor that checks HTTP Basic authentication of SOAP calls (including WSDL requests) and
     * register it on the bus.
     *
     * @param domainConfigs The domain configurations.
     * @param bus The CXF bus (if present).
     * @return The bean.
     */
    @Bean
    public SoapBasicAuthenticationInterceptor soapBasicAuthenticationInterceptor(DomainConfigCache<? extends DomainConfig> domainConfigs, ObjectProvider<Bus> bus) {
        var interceptor = new SoapBasicAuthenticationInterceptor(domainConfigs);
        bus.ifAvailable(b -> b.getInInterceptors().add(interceptor));
        return interceptor;
    }

    /**
     * Construct the CXF interceptor that checks the WS-Security token of SOAP calls and register it on the bus.
     *
     * @param domainConfigs The domain configurations.
     * @param nonceRegistry The nonce registry.
     * @param bus The CXF bus (if present).
     * @return The bean.
     */
    @Bean
    public SoapAuthenticationInterceptor soapAuthenticationInterceptor(DomainConfigCache<? extends DomainConfig> domainConfigs, NonceRegistry nonceRegistry, ObjectProvider<Bus> bus) {
        var interceptor = new SoapAuthenticationInterceptor(domainConfigs, nonceRegistry, Clock.systemUTC());
        bus.ifAvailable(b -> b.getInInterceptors().add(interceptor));
        return interceptor;
    }

}
