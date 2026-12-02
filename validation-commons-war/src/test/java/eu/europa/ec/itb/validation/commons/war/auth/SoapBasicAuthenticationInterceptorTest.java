package eu.europa.ec.itb.validation.commons.war.auth;

import eu.europa.ec.itb.validation.commons.config.AuthConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.cxf.interceptor.InterceptorChain;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class SoapBasicAuthenticationInterceptorTest {

    private DomainConfigCache<DomainConfig> cache;
    private SoapBasicAuthenticationInterceptor interceptor;
    private HttpServletResponse response;
    private InterceptorChain chain;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        cache = mock(DomainConfigCache.class);
        interceptor = new SoapBasicAuthenticationInterceptor(cache);
        response = mock(HttpServletResponse.class);
        chain = mock(InterceptorChain.class);
    }

    private void domainWith(String name, AuthConfig.SoapAuth soap) {
        var config = mock(DomainConfig.class);
        when(config.isDefined()).thenReturn(true);
        when(config.getAuth()).thenReturn(new AuthConfig(AuthConfig.none().rest(), AuthConfig.none().gitbRest(), soap));
        when(cache.getConfigForDomainName(name, false, false)).thenReturn(config);
    }

    private static AuthConfig.SoapAuth basicAuth() {
        return new AuthConfig.SoapAuth("user", "pass", null, null, AuthConfig.TokenPasswordType.DIGEST, Duration.ofSeconds(300));
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private Message message(String pathInfo, String authorization) {
        var message = new MessageImpl();
        var request = mock(HttpServletRequest.class);
        when(request.getPathInfo()).thenReturn(pathInfo);
        when(request.getHeader("Authorization")).thenReturn(authorization);
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        message.put(AbstractHTTPDestination.HTTP_RESPONSE, response);
        message.setInterceptorChain(chain);
        return message;
    }

    private void assertRejected() {
        verify(response).setStatus(401);
        verify(response).setHeader("WWW-Authenticate", "Basic realm=\"validator\"");
        verify(chain).abort();
    }

    private void assertAllowed() {
        verifyNoInteractions(response);
        verify(chain, never()).abort();
    }

    @Test
    void testRunsBeforeCxfWsdlHandling() {
        // CXF's WSDL handler runs in the "read" phase, which follows "receive".
        assertEquals(Phase.RECEIVE, interceptor.getPhase());
    }

    @Test
    void testWsdlRequestRequiresCredentials() {
        domainWith("d", basicAuth());
        interceptor.handleMessage(message("/d/validation", null));
        assertRejected();
    }

    @Test
    void testWsdlRequestWithWrongCredentials() {
        domainWith("d", basicAuth());
        interceptor.handleMessage(message("/d/validation", basic("user", "bad")));
        assertRejected();
    }

    @Test
    void testWsdlRequestWithCredentials() {
        domainWith("d", basicAuth());
        interceptor.handleMessage(message("/d/validation", basic("user", "pass")));
        assertAllowed();
    }

    @Test
    void testOperationRequiresCredentials() {
        // The check does not depend on the HTTP method (operations are POSTs to the same endpoint).
        domainWith("d", basicAuth());
        interceptor.handleMessage(message("/d/validation", null));
        assertRejected();
    }

    @Test
    void testTokenOnlyConfigurationLeavesWsdlOpen() {
        domainWith("d", new AuthConfig.SoapAuth(null, null, "u", "p", AuthConfig.TokenPasswordType.DIGEST, Duration.ofSeconds(300)));
        interceptor.handleMessage(message("/d/validation", null));
        assertAllowed();
    }

    @Test
    void testUnprotectedCases() {
        domainWith("open", AuthConfig.none().soap());
        interceptor.handleMessage(message("/open/validation", null));
        when(cache.getConfigForDomainName("unknown", false, false)).thenReturn(null);
        interceptor.handleMessage(message("/unknown/validation", null));
        interceptor.handleMessage(message("/other", null));
        interceptor.handleMessage(message(null, null));
        assertAllowed();
    }

    @Test
    void testDomainResolvedFromPath() {
        domainWith("d1", basicAuth());
        domainWith("d2", new AuthConfig.SoapAuth("user", "different", null, null, AuthConfig.TokenPasswordType.DIGEST, Duration.ofSeconds(300)));
        interceptor.handleMessage(message("/d1/validation", basic("user", "pass")));
        assertAllowed();
        interceptor.handleMessage(message("/d2/validation", basic("user", "pass")));
        assertRejected();
    }

}
