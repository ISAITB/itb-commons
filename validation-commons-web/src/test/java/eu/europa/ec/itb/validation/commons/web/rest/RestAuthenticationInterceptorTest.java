package eu.europa.ec.itb.validation.commons.web.rest;

import eu.europa.ec.itb.validation.commons.config.AuthConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import eu.europa.ec.itb.validation.commons.config.WebDomainConfig;
import eu.europa.ec.itb.validation.commons.gitb.GitbValidationService;
import eu.europa.ec.itb.validation.commons.web.errors.UnauthorizedException;
import eu.europa.ec.itb.validation.commons.web.rest.gitb.BaseGitbRestController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RestAuthenticationInterceptorTest {

    /** A handler that is a GITB REST controller. */
    static class StubGitbController extends BaseGitbRestController<WebDomainConfig> {
        @Override
        protected GitbValidationService getValidationService(WebDomainConfig resolved, WebDomainConfig requested) {
            return null;
        }

        public String call() {
            return "ok";
        }
    }

    /** A handler that is a REST controller. */
    @SuppressWarnings({"rawtypes", "java:S3740"})
    static class StubRestController extends BaseRestController {
        public String call() {
            return "ok";
        }

        @Override
        @AuthExempt
        public ResponseEntity<Void> healthCheck(String domain) {
            return ResponseEntity.ok().build();
        }
    }

    /** A REST controller that does not override anything (the healthcheck is the base class' operation). */
    @SuppressWarnings({"rawtypes", "java:S3740"})
    static class PlainRestController extends BaseRestController {
    }

    /** A handler that is not a REST controller at all. */
    static class OtherController {
        public String call() {
            return "ok";
        }
    }

    private DomainConfigCache<DomainConfig> cache;
    private RestAuthenticationInterceptor interceptor;
    private HandlerMethod gitbHandler;
    private HandlerMethod restHandler;
    private HandlerMethod restHealthcheckHandler;
    private HandlerMethod baseHealthcheckHandler;
    private HandlerMethod otherHandler;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() throws NoSuchMethodException {
        cache = mock(DomainConfigCache.class);
        interceptor = new RestAuthenticationInterceptor(cache);
        gitbHandler = new HandlerMethod(new StubGitbController(), StubGitbController.class.getMethod("call"));
        restHandler = new HandlerMethod(new StubRestController(), StubRestController.class.getMethod("call"));
        restHealthcheckHandler = new HandlerMethod(new StubRestController(), StubRestController.class.getMethod("healthCheck", String.class));
        baseHealthcheckHandler = new HandlerMethod(new PlainRestController(), BaseRestController.class.getMethod("healthCheck", String.class));
        otherHandler = new HandlerMethod(new OtherController(), OtherController.class.getMethod("call"));
    }

    private static AuthConfig.HttpAuth open() {
        return AuthConfig.none().rest();
    }

    private void domainWith(String name, AuthConfig.HttpAuth rest, AuthConfig.HttpAuth gitbRest) {
        var config = mock(DomainConfig.class);
        when(config.isDefined()).thenReturn(true);
        when(config.getAuth()).thenReturn(new AuthConfig(rest, gitbRest, AuthConfig.none().soap()));
        when(cache.getConfigForDomainName(name, false, false)).thenReturn(config);
    }

    private MockHttpServletRequest request(String domain) {
        var request = new MockHttpServletRequest();
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("domain", domain));
        return request;
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private boolean call(HandlerMethod handler, MockHttpServletRequest request) {
        return interceptor.preHandle(request, new MockHttpServletResponse(), handler);
    }

    private static AuthConfig.HttpAuth keyAuth(String header, String key) {
        return new AuthConfig.HttpAuth(header, key, null, null);
    }

    @Test
    void testUnrelatedHandlersIgnored() {
        domainWith("d", keyAuth("ITB-API-KEY", "secret"), keyAuth("ITB-API-KEY", "secret"));
        assertTrue(call(otherHandler, request("d")));
        assertTrue(interceptor.preHandle(request("d"), new MockHttpServletResponse(), "notAHandlerMethod"));
    }

    @Test
    void testAuthDisabled() {
        domainWith("d", open(), open());
        assertTrue(call(gitbHandler, request("d")));
        assertTrue(call(restHandler, request("d")));
    }

    @Test
    void testUnknownDomainPassesThrough() {
        when(cache.getConfigForDomainName("unknown", false, false)).thenReturn(null);
        assertTrue(call(gitbHandler, request("unknown")));
        assertTrue(call(restHandler, request("unknown")));
        var undefined = mock(DomainConfig.class);
        when(undefined.isDefined()).thenReturn(false);
        when(cache.getConfigForDomainName("undefined", false, false)).thenReturn(undefined);
        assertTrue(call(gitbHandler, request("undefined")));
        assertTrue(call(restHandler, request("undefined")));
        // No domain at all.
        assertTrue(call(gitbHandler, new MockHttpServletRequest()));
        assertTrue(call(restHandler, new MockHttpServletRequest()));
    }

    @Test
    void testApiKeyDefaultHeader() {
        domainWith("d", open(), keyAuth("ITB-API-KEY", "secret"));
        var ok = request("d");
        ok.addHeader("ITB-API-KEY", "secret");
        assertTrue(call(gitbHandler, ok));
        var missing = request("d");
        var ex = assertThrows(UnauthorizedException.class, () -> call(gitbHandler, missing));
        assertFalse(ex.isBasicChallenge());
        var wrong = request("d");
        wrong.addHeader("ITB-API-KEY", "wrong");
        assertThrows(UnauthorizedException.class, () -> call(gitbHandler, wrong));
    }

    @Test
    void testApiKeyCustomHeader() {
        domainWith("d", keyAuth("X-My-Key", "secret"), open());
        var ok = request("d");
        ok.addHeader("x-my-key", "secret");
        assertTrue(call(restHandler, ok));
        var wrongHeader = request("d");
        wrongHeader.addHeader("ITB-API-KEY", "secret");
        assertThrows(UnauthorizedException.class, () -> call(restHandler, wrongHeader));
    }

    @Test
    void testBasic() {
        domainWith("d", new AuthConfig.HttpAuth("ITB-API-KEY", null, "user", "pass"), open());
        var ok = request("d");
        ok.addHeader("Authorization", basic("user", "pass"));
        assertTrue(call(restHandler, ok));
        var wrong = request("d");
        wrong.addHeader("Authorization", basic("user", "bad"));
        var ex = assertThrows(UnauthorizedException.class, () -> call(restHandler, wrong));
        assertTrue(ex.isBasicChallenge());
        assertThrows(UnauthorizedException.class, () -> call(restHandler, request("d")));
    }

    @Test
    void testAllConfiguredMechanismsMustPass() {
        domainWith("d", open(), new AuthConfig.HttpAuth("ITB-API-KEY", "secret", "user", "pass"));
        var both = request("d");
        both.addHeader("ITB-API-KEY", "secret");
        both.addHeader("Authorization", basic("user", "pass"));
        assertTrue(call(gitbHandler, both));
        var onlyKey = request("d");
        onlyKey.addHeader("ITB-API-KEY", "secret");
        assertThrows(UnauthorizedException.class, () -> call(gitbHandler, onlyKey));
        var onlyBasic = request("d");
        onlyBasic.addHeader("Authorization", basic("user", "pass"));
        assertThrows(UnauthorizedException.class, () -> call(gitbHandler, onlyBasic));
    }

    @Test
    void testRestAndGitbSettingsAreIndependent() {
        // Only the GITB REST API is protected.
        domainWith("onlyGitb", open(), keyAuth("ITB-API-KEY", "secret"));
        assertTrue(call(restHandler, request("onlyGitb")));
        assertThrows(UnauthorizedException.class, () -> call(gitbHandler, request("onlyGitb")));
        // Only the REST API is protected.
        domainWith("onlyRest", keyAuth("ITB-API-KEY", "secret"), open());
        assertTrue(call(gitbHandler, request("onlyRest")));
        assertThrows(UnauthorizedException.class, () -> call(restHandler, request("onlyRest")));
    }

    @Test
    void testRestHealthcheckIsExempt() {
        domainWith("d", keyAuth("ITB-API-KEY", "secret"), open());
        // Annotated override.
        assertTrue(call(restHealthcheckHandler, request("d")));
        // Annotated base operation.
        assertTrue(call(baseHealthcheckHandler, request("d")));
        // Other operations remain protected.
        assertThrows(UnauthorizedException.class, () -> call(restHandler, request("d")));
    }

    @Test
    void testSoapConfigurationDoesNotAffectRest() {
        var config = mock(DomainConfig.class);
        when(config.isDefined()).thenReturn(true);
        when(config.getAuth()).thenReturn(new AuthConfig(open(), open(), new AuthConfig.SoapAuth("u", "p", "tu", "tp", AuthConfig.TokenPasswordType.DIGEST, Duration.ofSeconds(60))));
        when(cache.getConfigForDomainName("d", false, false)).thenReturn(config);
        assertTrue(call(gitbHandler, request("d")));
        assertTrue(call(restHandler, request("d")));
    }

}
