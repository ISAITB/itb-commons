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

package eu.europa.ec.itb.validation.commons.web;

import eu.europa.ec.itb.validation.commons.gitb.RequestContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.ws.WebServiceContext;
import jakarta.xml.ws.handler.MessageContext;
import org.apache.cxf.headers.Header;
import org.w3c.dom.Element;

import javax.xml.namespace.QName;
import java.util.List;
import java.util.Map;

/**
 * Helper to read transport-level information from SOAP calls.
 */
public class SoapRequestHelper {

    /** The name of the HTTP header used by the ITB to pass the session's locale. */
    public static final String GITB_LOCALE_HEADER = "Gitb-Locale";
    /** The name of the SOAP header element used by the ITB to pass the session's locale. */
    public static final QName GITB_LOCALE_QNAME = new QName("http://www.gitb.com", "Locale");

    private SoapRequestHelper() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Extract the GITB locale from the current SOAP call. The SOAP header element is considered first, followed by the
     * HTTP header.
     *
     * @param context The web service context (can be null).
     * @return The locale value, or null if none was provided.
     */
    public static String extractGitbLocale(WebServiceContext context) {
        if (context == null) {
            return null;
        }
        MessageContext messageContext;
        try {
            messageContext = context.getMessageContext();
        } catch (IllegalStateException e) {
            return null;
        }
        if (messageContext == null) {
            return null;
        }
        var value = fromSoapHeader(messageContext.get(Header.HEADER_LIST));
        if (value == null) {
            value = fromHttpHeaders(messageContext.get(MessageContext.HTTP_REQUEST_HEADERS));
        }
        return value;
    }

    /**
     * Create the request context for the current SOAP call.
     *
     * @param context The web service context (can be null).
     * @return The request context.
     */
    public static RequestContext toRequestContext(WebServiceContext context) {
        return new RequestContext(extractGitbLocale(context));
    }

    private static String fromSoapHeader(Object headerList) {
        if (headerList instanceof List<?> headers) {
            for (var header : headers) {
                if (header instanceof Header soapHeader && GITB_LOCALE_QNAME.equals(soapHeader.getName())) {
                    var text = toText(soapHeader.getObject());
                    if (text != null) {
                        return text;
                    }
                }
            }
        }
        return null;
    }

    private static String toText(Object content) {
        String text = null;
        if (content instanceof Element element) {
            text = element.getTextContent();
        } else if (content instanceof JAXBElement<?> jaxbElement) {
            text = jaxbElement.getValue() == null ? null : jaxbElement.getValue().toString();
        } else if (content instanceof String string) {
            text = string;
        }
        return normalise(text);
    }

    private static String fromHttpHeaders(Object httpHeaders) {
        if (httpHeaders instanceof Map<?, ?> headers) {
            for (var entry : headers.entrySet()) {
                if (entry.getKey() instanceof String name && GITB_LOCALE_HEADER.equalsIgnoreCase(name) && entry.getValue() instanceof List<?> values) {
                    for (var value : values) {
                        var text = normalise(value == null ? null : value.toString());
                        if (text != null) {
                            return text;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static String normalise(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

}
