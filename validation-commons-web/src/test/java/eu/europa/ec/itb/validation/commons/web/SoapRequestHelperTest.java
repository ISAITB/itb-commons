package eu.europa.ec.itb.validation.commons.web;

import jakarta.xml.ws.WebServiceContext;
import jakarta.xml.ws.handler.MessageContext;
import org.apache.cxf.headers.Header;
import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SoapRequestHelperTest {

    private WebServiceContext context(Object headerList, Object httpHeaders) {
        var messageContext = mock(MessageContext.class);
        when(messageContext.get(Header.HEADER_LIST)).thenReturn(headerList);
        when(messageContext.get(MessageContext.HTTP_REQUEST_HEADERS)).thenReturn(httpHeaders);
        var context = mock(WebServiceContext.class);
        when(context.getMessageContext()).thenReturn(messageContext);
        return context;
    }

    private Header soapHeader(String value) throws Exception {
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var element = document.createElementNS("http://www.gitb.com", "gitb:Locale");
        element.setTextContent(value);
        return new Header(SoapRequestHelper.GITB_LOCALE_QNAME, element);
    }

    @Test
    void testSoapHeaderTakesPrecedence() throws Exception {
        var context = context(List.of(soapHeader(" fr ")), Map.of("Gitb-Locale", List.of("de")));
        assertEquals("fr", SoapRequestHelper.extractGitbLocale(context));
        assertEquals("fr", SoapRequestHelper.toRequestContext(context).localeHeader());
    }

    @Test
    void testHttpHeaderOnly() {
        assertEquals("fr", SoapRequestHelper.extractGitbLocale(context(null, Map.of("gitb-locale", List.of("fr")))));
        assertEquals("fr", SoapRequestHelper.extractGitbLocale(context(List.of(), Map.of("Gitb-Locale", List.of("fr")))));
    }

    @Test
    void testBlankSoapHeaderFallsBackToHttpHeader() throws Exception {
        assertEquals("fr", SoapRequestHelper.extractGitbLocale(context(List.of(soapHeader("  ")), Map.of("Gitb-Locale", List.of("fr")))));
    }

    @Test
    void testNoLocale() {
        assertNull(SoapRequestHelper.extractGitbLocale(context(null, null)));
        assertNull(SoapRequestHelper.extractGitbLocale(context(null, Map.of("Other", List.of("fr")))));
        assertNull(SoapRequestHelper.toRequestContext(context(null, null)).localeHeader());
    }

    @Test
    void testNoContext() {
        assertNull(SoapRequestHelper.extractGitbLocale(null));
        var context = mock(WebServiceContext.class);
        when(context.getMessageContext()).thenThrow(new IllegalStateException());
        assertNull(SoapRequestHelper.extractGitbLocale(context));
        assertNull(SoapRequestHelper.toRequestContext(null).localeHeader());
    }

}
