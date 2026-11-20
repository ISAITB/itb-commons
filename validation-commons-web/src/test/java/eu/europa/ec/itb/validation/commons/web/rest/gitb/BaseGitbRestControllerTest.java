package eu.europa.ec.itb.validation.commons.web.rest.gitb;

import com.gitb.tr.TAR;
import com.gitb.tr.TestResultType;
import eu.europa.ec.itb.validation.commons.ValidatorChannel;
import eu.europa.ec.itb.validation.commons.config.DomainConfigCache;
import eu.europa.ec.itb.validation.commons.config.WebDomainConfig;
import eu.europa.ec.itb.validation.commons.gitb.GitbValidationService;
import eu.europa.ec.itb.validation.commons.gitb.RequestContext;
import eu.europa.ec.itb.validation.commons.web.errors.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BaseGitbRestControllerTest {

    private BaseGitbRestController<WebDomainConfig> controller;
    private GitbValidationService service;
    private WebDomainConfig requested;
    private WebDomainConfig resolved;
    private WebDomainConfig notEnabled;
    private WebDomainConfig usedRequested;
    private WebDomainConfig usedResolved;

    @BeforeEach
    void setup() {
        service = mock(GitbValidationService.class);
        requested = domain("requested", Set.of(ValidatorChannel.GITB_REST_API));
        resolved = domain("resolved", Set.of(ValidatorChannel.GITB_REST_API));
        notEnabled = domain("notEnabled", Set.of(ValidatorChannel.REST_API, ValidatorChannel.SOAP_API));
        controller = new BaseGitbRestController<>() {
            @Override
            protected GitbValidationService getValidationService(WebDomainConfig resolvedConfig, WebDomainConfig requestedConfig) {
                usedResolved = resolvedConfig;
                usedRequested = requestedConfig;
                return service;
            }
        };
        controller.domainConfigs = mock(DomainConfigCache.class);
        when(controller.domainConfigs.getConfigForDomainName("requested", true, false)).thenReturn(requested);
        when(controller.domainConfigs.getConfigForDomainName("requested")).thenReturn(resolved);
        when(controller.domainConfigs.getConfigForDomainName("notEnabled", true, false)).thenReturn(notEnabled);
        when(controller.domainConfigs.getConfigForDomainName("notEnabled")).thenReturn(notEnabled);
    }

    private WebDomainConfig domain(String name, Set<ValidatorChannel> channels) {
        var config = mock(WebDomainConfig.class);
        when(config.getDomainName()).thenReturn(name);
        when(config.isDefined()).thenReturn(true);
        when(config.getChannels()).thenReturn(channels);
        when(config.getDefaultLocale()).thenReturn(Locale.ENGLISH);
        return config;
    }

    @Test
    void testUnknownDomain() {
        assertThrows(NotFoundException.class, () -> controller.doGetModuleDefinition("unknown"));
        assertThrows(NotFoundException.class, () -> controller.doValidate("unknown", new com.gitb.model.vs.ValidateRequest(), RequestContext.empty()));
    }

    @Test
    void testDomainWithoutChannel() {
        assertThrows(NotFoundException.class, () -> controller.doGetModuleDefinition("notEnabled"));
        assertThrows(NotFoundException.class, () -> controller.doValidate("notEnabled", new com.gitb.model.vs.ValidateRequest(), RequestContext.empty()));
        verifyNoInteractions(service);
    }

    @Test
    void testGetModuleDefinition() {
        var response = new com.gitb.vs.GetModuleDefinitionResponse();
        response.setModule(new com.gitb.core.ValidationModule());
        response.getModule().setId("module1");
        when(service.getModuleDefinition()).thenReturn(response);
        var result = controller.doGetModuleDefinition("requested");
        assertEquals("module1", result.getModule().getId());
        // Both the requested and the alias-resolved configurations are passed on.
        assertSame(requested, usedRequested);
        assertSame(resolved, usedResolved);
    }

    @Test
    void testValidate() {
        var tar = new TAR();
        tar.setResult(TestResultType.SUCCESS);
        var serviceResponse = new com.gitb.vs.ValidationResponse();
        serviceResponse.setReport(tar);
        when(service.validate(any(), any())).thenReturn(serviceResponse);
        var request = new com.gitb.model.vs.ValidateRequest();
        request.setSessionId("session1");
        var input = new com.gitb.model.core.AnyContent();
        input.setName("locale");
        input.setValue("fr");
        request.getInput().add(input);
        var context = new RequestContext("fr");

        var result = controller.doValidate("requested", request, context);

        assertEquals(com.gitb.model.tr.TestResultType.SUCCESS, result.getReport().getResult());
        var requestCaptor = org.mockito.ArgumentCaptor.forClass(com.gitb.vs.ValidateRequest.class);
        verify(service).validate(requestCaptor.capture(), eq(context));
        assertEquals("session1", requestCaptor.getValue().getSessionId());
        assertEquals("locale", requestCaptor.getValue().getInput().get(0).getName());
        assertSame(resolved, usedResolved);
    }

}
