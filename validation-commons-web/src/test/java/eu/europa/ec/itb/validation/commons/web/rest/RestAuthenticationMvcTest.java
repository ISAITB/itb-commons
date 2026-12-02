package eu.europa.ec.itb.validation.commons.web.rest;

import eu.europa.ec.itb.validation.commons.config.AuthConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfig;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import eu.europa.ec.itb.validation.commons.config.WebDomainConfig;
import eu.europa.ec.itb.validation.commons.gitb.GitbValidationService;
import eu.europa.ec.itb.validation.commons.web.rest.gitb.BaseGitbRestController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Checks the 401/200 behaviour of the REST authentication interceptor, with its error handling, over MockMvc.
 */
class RestAuthenticationMvcTest {

    @RestController
    static class StubGitbController extends BaseGitbRestController<WebDomainConfig> {
        @Override
        protected GitbValidationService getValidationService(WebDomainConfig resolved, WebDomainConfig requested) {
            return null;
        }

        @GetMapping(value = "/{domain}/api/gitb/getModuleDefinition", produces = MediaType.APPLICATION_JSON_VALUE)
        public Map<String, String> getModuleDefinition(@PathVariable("domain") String domain) {
            return Map.of("domain", domain);
        }
    }

    @RestController
    @SuppressWarnings({"rawtypes", "java:S3740"})
    static class StubRestController extends BaseRestController {
        @GetMapping(value = "/{domain}/api/stub", produces = MediaType.APPLICATION_JSON_VALUE)
        public Map<String, String> operation(@PathVariable("domain") String domain) {
            return Map.of("domain", domain);
        }

        @GetMapping(value = "/api/stub", produces = MediaType.APPLICATION_JSON_VALUE)
        public Map<String, String> domainLessOperation() {
            return Map.of("domain", "none");
        }

        @Override
        @AuthExempt
        @GetMapping(value = {"/api/healthcheck", "/{domain}/api/healthcheck"}, produces = MediaType.APPLICATION_JSON_VALUE)
        public ResponseEntity<Void> healthCheck(@PathVariable(value = "domain", required = false) String domain) {
            return ResponseEntity.ok().build();
        }
    }

    @ControllerAdvice(assignableTypes = {StubGitbController.class, StubRestController.class})
    static class StubErrorHandler extends BaseErrorHandler {
    }

    private MockMvc mockMvc;
    private DomainConfigCache<DomainConfig> cache;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        cache = mock(DomainConfigCache.class);
        domainWith("secured",
                new AuthConfig.HttpAuth("ITB-API-KEY", "restKey", null, null),
                new AuthConfig.HttpAuth("ITB-API-KEY", "secret", "user", "pass"));
        domainWith("open", AuthConfig.none().rest(), AuthConfig.none().gitbRest());
        mockMvc = MockMvcBuilders.standaloneSetup(new StubGitbController(), new StubRestController())
                .setControllerAdvice(new StubErrorHandler())
                .addInterceptors(new RestAuthenticationInterceptor(cache))
                .build();
    }

    private void domainWith(String name, AuthConfig.HttpAuth rest, AuthConfig.HttpAuth gitbRest) {
        var config = mock(DomainConfig.class);
        when(config.isDefined()).thenReturn(true);
        when(config.getAuth()).thenReturn(new AuthConfig(rest, gitbRest, AuthConfig.none().soap()));
        when(cache.getConfigForDomainName(name, false, false)).thenReturn(config);
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void testGitbRejectedWithoutCredentials() throws Exception {
        mockMvc.perform(get("/secured/api/gitb/getModuleDefinition"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Basic realm=\"validator\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Authentication failed"));
    }

    @Test
    void testGitbRejectedWithPartialCredentials() throws Exception {
        mockMvc.perform(get("/secured/api/gitb/getModuleDefinition").header("ITB-API-KEY", "secret"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testGitbAcceptedWithAllCredentials() throws Exception {
        mockMvc.perform(get("/secured/api/gitb/getModuleDefinition")
                        .header("ITB-API-KEY", "secret")
                        .header("Authorization", basic("user", "pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value("secured"));
    }

    @Test
    void testRestRejectedWithoutKeyAndAccepted() throws Exception {
        mockMvc.perform(get("/secured/api/stub"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("WWW-Authenticate"))
                .andExpect(jsonPath("$.message").value("Authentication failed"));
        // The GITB REST credentials do not apply to the REST API.
        mockMvc.perform(get("/secured/api/stub").header("ITB-API-KEY", "secret"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/secured/api/stub").header("ITB-API-KEY", "restKey"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value("secured"));
    }

    @Test
    void testRestHealthcheckAndDomainLessOperationsStayOpen() throws Exception {
        mockMvc.perform(get("/secured/api/healthcheck")).andExpect(status().isOk());
        mockMvc.perform(get("/api/healthcheck")).andExpect(status().isOk());
        mockMvc.perform(get("/api/stub")).andExpect(status().isOk());
    }

    @Test
    void testOpenDomainNeedsNoCredentials() throws Exception {
        mockMvc.perform(get("/open/api/gitb/getModuleDefinition")).andExpect(status().isOk());
        mockMvc.perform(get("/open/api/stub")).andExpect(status().isOk());
    }

    @Test
    void testNoChallengeHeaderWithoutBasic() throws Exception {
        domainWith("keyOnly", AuthConfig.none().rest(), new AuthConfig.HttpAuth("X-Key", "secret", null, null));
        mockMvc.perform(get("/keyOnly/api/gitb/getModuleDefinition"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("WWW-Authenticate"));
        mockMvc.perform(get("/keyOnly/api/gitb/getModuleDefinition").header("X-Key", "secret"))
                .andExpect(status().isOk());
    }

}
