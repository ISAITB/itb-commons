package eu.europa.ec.itb.validation.commons.war.auth;

import eu.europa.ec.itb.validation.commons.auth.AuthenticationChecks;
import eu.europa.ec.itb.validation.commons.config.AuthConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.binding.soap.SoapHeader;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SoapAuthenticationInterceptorTest {

    private static final Instant CREATED = Instant.parse("2026-05-01T10:00:00Z");
    private static final QName SECURITY = new QName(AuthenticationChecks.WSSE_NS, "Security");

    private DomainConfigCache<DomainConfig> cache;
    private CaffeineNonceRegistry nonces;
    private Clock clock;
    private SoapAuthenticationInterceptor interceptor;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        cache = mock(DomainConfigCache.class);
        nonces = new CaffeineNonceRegistry();
        clock = Clock.fixed(CREATED, ZoneOffset.UTC);
        interceptor = new SoapAuthenticationInterceptor(cache, nonces, clock);
    }

    private void domainWith(String name, AuthConfig.SoapAuth soap) {
        var config = mock(DomainConfig.class);
        when(config.isDefined()).thenReturn(true);
        when(config.getAuth()).thenReturn(new AuthConfig(AuthConfig.none().rest(), AuthConfig.none().gitbRest(), soap));
        when(cache.getConfigForDomainName(name, false, false)).thenReturn(config);
    }

    private static AuthConfig.SoapAuth tokenAuth() {
        return tokenAuth("p", AuthConfig.TokenPasswordType.DIGEST);
    }

    private static AuthConfig.SoapAuth textTokenAuth() {
        return tokenAuth("p", AuthConfig.TokenPasswordType.TEXT);
    }

    private static AuthConfig.SoapAuth tokenAuth(String password, AuthConfig.TokenPasswordType type) {
        return new AuthConfig.SoapAuth(null, null, "u", password, type, Duration.ofSeconds(300));
    }

    /** Load the Security header element from one of the sample envelopes. */
    private static SoapHeader securityHeaderFrom(String sample) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        try (InputStream in = SoapAuthenticationInterceptorTest.class.getResourceAsStream("/soap/" + sample)) {
            var document = factory.newDocumentBuilder().parse(in);
            Element security = (Element) document.getElementsByTagNameNS(AuthenticationChecks.WSSE_NS, "Security").item(0);
            return new SoapHeader(SECURITY, security);
        }
    }

    private SoapMessage message(String method, String pathInfo, String authorization, SoapHeader... headers) {
        var message = new SoapMessage(new MessageImpl());
        message.put(Message.HTTP_REQUEST_METHOD, method);
        var request = mock(HttpServletRequest.class);
        when(request.getPathInfo()).thenReturn(pathInfo);
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        Map<String, List<String>> protocolHeaders = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (authorization != null) {
            protocolHeaders.put("Authorization", List.of(authorization));
        }
        message.put(Message.PROTOCOL_HEADERS, protocolHeaders);
        for (var header : headers) {
            message.getHeaders().add(header);
        }
        return message;
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static void assertRejected(Runnable call) {
        var fault = assertThrows(SoapFault.class, call::run);
        assertEquals(401, fault.getStatusCode());
        assertEquals("Authentication failed", fault.getMessage());
    }

    @Test
    void testPhaseAndUnderstoodHeaders() {
        assertEquals(Phase.PRE_PROTOCOL, interceptor.getPhase());
        assertTrue(interceptor.getUnderstoodHeaders().contains(SECURITY));
    }

    @Test
    void testValidTextToken() throws Exception {
        domainWith("d", textTokenAuth());
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/d/validation", null, securityHeaderFrom("usernameTokenText.xml"))));
    }

    @Test
    void testOtherPasswordTypeRejected() throws Exception {
        // Correct credentials, but not provided in the configured way.
        domainWith("digest", tokenAuth());
        var text = securityHeaderFrom("usernameTokenText.xml");
        assertRejected(() -> interceptor.handleMessage(message("POST", "/digest/validation", null, text)));
        domainWith("text", textTokenAuth());
        var digest = securityHeaderFrom("usernameTokenDigest.xml");
        assertRejected(() -> interceptor.handleMessage(message("POST", "/text/validation", null, digest)));
    }

    @Test
    void testValidDigestTokenAndReplay() throws Exception {
        domainWith("d", tokenAuth());
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/d/validation", null, securityHeaderFrom("usernameTokenDigest.xml"))));
        // The same call replayed is rejected.
        assertRejected(() -> {
            try {
                interceptor.handleMessage(message("POST", "/d/validation", null, securityHeaderFrom("usernameTokenDigest.xml")));
            } catch (SoapFault e) {
                throw e;
            } catch (Exception e) {
                fail(e);
            }
        });
    }

    @Test
    void testExpiredDigestToken() throws Exception {
        domainWith("d", tokenAuth());
        var late = new SoapAuthenticationInterceptor(cache, nonces, Clock.fixed(CREATED.plusSeconds(301), ZoneOffset.UTC));
        var header = securityHeaderFrom("usernameTokenDigest.xml");
        assertRejected(() -> late.handleMessage(message("POST", "/d/validation", null, header)));
    }

    @Test
    void testWrongPasswordRejected() throws Exception {
        domainWith("d", tokenAuth("other", AuthConfig.TokenPasswordType.TEXT));
        var text = securityHeaderFrom("usernameTokenText.xml");
        assertRejected(() -> interceptor.handleMessage(message("POST", "/d/validation", null, text)));
        domainWith("d", tokenAuth("other", AuthConfig.TokenPasswordType.DIGEST));
        var digest = securityHeaderFrom("usernameTokenDigest.xml");
        assertRejected(() -> interceptor.handleMessage(message("POST", "/d/validation", null, digest)));
    }

    @Test
    void testMissingTokenRejected() {
        domainWith("d", tokenAuth());
        assertRejected(() -> interceptor.handleMessage(message("POST", "/d/validation", null)));
    }

    @Test
    void testBasicIsNotCheckedHere() {
        // Basic authentication is the responsibility of SoapBasicAuthenticationInterceptor.
        domainWith("d", new AuthConfig.SoapAuth("user", "pass", null, null, AuthConfig.TokenPasswordType.DIGEST, Duration.ofSeconds(300)));
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/d/validation", null)));
    }

    @Test
    void testTokenStillRequiredWhenBasicAlsoConfigured() throws Exception {
        domainWith("d", new AuthConfig.SoapAuth("user", "pass", "u", "p", AuthConfig.TokenPasswordType.TEXT, Duration.ofSeconds(300)));
        var token = securityHeaderFrom("usernameTokenText.xml");
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/d/validation", basic("user", "pass"), token)));
        assertRejected(() -> interceptor.handleMessage(message("POST", "/d/validation", basic("user", "pass"))));
    }

    @Test
    void testWsdlRequestNotProtected() {
        domainWith("d", tokenAuth());
        assertDoesNotThrow(() -> interceptor.handleMessage(message("GET", "/d/validation", null)));
    }

    @Test
    void testUnprotectedCases() {
        // Auth not configured for the domain.
        domainWith("open", AuthConfig.none().soap());
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/open/validation", null)));
        // Unknown domain.
        when(cache.getConfigForDomainName("unknown", false, false)).thenReturn(null);
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/unknown/validation", null)));
        // Path not matching the validation endpoint pattern.
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/other", null)));
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", null, null)));
    }

    @Test
    void testDomainResolvedFromPathPerDomain() throws Exception {
        domainWith("d1", textTokenAuth());
        domainWith("d2", tokenAuth("different", AuthConfig.TokenPasswordType.TEXT));
        var token = securityHeaderFrom("usernameTokenText.xml");
        assertDoesNotThrow(() -> interceptor.handleMessage(message("POST", "/d1/validation", null, token)));
        assertRejected(() -> interceptor.handleMessage(message("POST", "/d2/validation", null, token)));
    }

}
