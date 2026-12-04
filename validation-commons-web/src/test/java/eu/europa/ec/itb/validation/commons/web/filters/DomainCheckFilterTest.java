package eu.europa.ec.itb.validation.commons.web.filters;

import eu.europa.ec.itb.validation.commons.ValidatorChannel;
import eu.europa.ec.itb.validation.commons.config.WebDomainConfig;
import eu.europa.ec.itb.validation.commons.config.WebDomainConfigCache;
import eu.europa.ec.itb.validation.commons.web.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DomainCheckFilterTest {

    private WebDomainConfigCache<?> domainConfigCache;
    private DomainCheckFilter<?, ?> filter;

    @BeforeEach
    void setupFilter() throws NoSuchFieldException, IllegalAccessException {
        var domainWithoutForm = mock(WebDomainConfig.class);
        when(domainWithoutForm.isDefined()).thenReturn(true);
        when(domainWithoutForm.getChannels()).thenReturn(Set.of(ValidatorChannel.SOAP_API));
        when(domainWithoutForm.isSupportMinimalUserInterface()).thenReturn(true);
        var domainWithForm = mock(WebDomainConfig.class);
        when(domainWithForm.isDefined()).thenReturn(true);
        when(domainWithForm.getChannels()).thenReturn(Set.of(ValidatorChannel.FORM));
        when(domainWithForm.isSupportMinimalUserInterface()).thenReturn(true);
        var domainNotDefined = mock(WebDomainConfig.class);
        when(domainNotDefined.isDefined()).thenReturn(false);
        var domainWithoutMinimalUI = mock(WebDomainConfig.class);
        when(domainWithoutMinimalUI.isDefined()).thenReturn(true);
        when(domainWithoutMinimalUI.getChannels()).thenReturn(Set.of(ValidatorChannel.FORM));
        when(domainWithoutMinimalUI.isSupportMinimalUserInterface()).thenReturn(false);
        var domainWithNPE = mock(WebDomainConfig.class);
        when(domainWithNPE.isDefined()).thenReturn(true);
        when(domainWithNPE.getChannels()).thenThrow(NullPointerException.class);

        domainConfigCache = mock(WebDomainConfigCache.class);
        when(domainConfigCache.getConfigForDomainName("domainWithoutForm")).thenAnswer(call -> domainWithoutForm);
        when(domainConfigCache.getConfigForDomainName("domainWithForm")).thenAnswer(call -> domainWithForm);
        when(domainConfigCache.getConfigForDomainName("domainNotDefined")).thenAnswer(call -> domainNotDefined);
        when(domainConfigCache.getConfigForDomainName("domainWithoutMinimalUI")).thenAnswer(call -> domainWithoutMinimalUI);
        when(domainConfigCache.getConfigForDomainName("nullDomain")).thenReturn(null);
        when(domainConfigCache.getConfigForDomainName("domainWithNPE")).thenAnswer(call -> domainWithNPE);

        filter = new DomainCheckFilter<>();
        var domainConfigsField = DomainCheckFilter.class.getDeclaredField("domainConfigs");
        domainConfigsField.setAccessible(true);
        domainConfigsField.set(filter, domainConfigCache);
    }

    private HttpServletRequest getRequest(String path, String expectedDomainName, Boolean expectedMinimalFlag, String expectedSubmitSource) {
        var request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn(path);
        when(request.getServletPath()).thenReturn(path);
        if ("self".equals(expectedSubmitSource)) {
            when(request.getHeader(Constants.SUBMIT_SOURCE_HEADER)).thenReturn("self");
        }
        doAnswer(call -> {
            if (WebDomainConfig.DOMAIN_CONFIG_REQUEST_ATTRIBUTE.equals(call.getArgument(0))) {
                assertSame(domainConfigCache.getConfigForDomainName(expectedDomainName), call.getArgument(1));
            } else if (Constants.IS_MINIMAL.equals(call.getArgument(0))) {
                assertEquals(expectedMinimalFlag, call.getArgument(1));
            } else if (Constants.IS_SELF_SUBMITTED.equals(call.getArgument(0))) {
                if (expectedSubmitSource == null) {
                    assertFalse(() -> call.getArgument(1));
                } else {
                    assertTrue(() -> call.getArgument(1));
                }
            } else {
                fail("Unexpected call to setAttribute");
            }
            return null;
        }).when(request).setAttribute(anyString(), any());
        return request;
    }

    /**
     * Assert that the request is rejected with a 404 response (and not an exception that would result in a 500).
     */
    private void assertNotFound(HttpServletRequest request) throws Exception {
        var response = mock(HttpServletResponse.class);
        var chain = mock(FilterChain.class);
        assertDoesNotThrow(() -> filter.doFilterInternal(request, response, chain));
        verify(response, times(1)).sendError(HttpServletResponse.SC_NOT_FOUND);
        verify(chain, never()).doFilter(any(), any());
    }

    /**
     * Assert that the request is allowed to proceed.
     */
    private void assertProceeds(HttpServletRequest request) throws Exception {
        var response = mock(HttpServletResponse.class);
        var chain = mock(FilterChain.class);
        assertDoesNotThrow(() -> filter.doFilterInternal(request, response, chain));
        verify(response, never()).sendError(anyInt());
        verify(chain, times(1)).doFilter(request, response);
    }

    @Test
    void testValidateDomainNoForm() throws Exception {
        assertNotFound(getRequest("/domainWithoutForm/upload", null, false, "self"));
    }

    @Test
    void testValidateDomainNull() throws Exception {
        assertNotFound(getRequest("/nullDomain/upload", null, false, "self"));
    }

    @Test
    void testValidateDomainNotDefined() throws Exception {
        assertNotFound(getRequest("/domainNotDefined/upload", null, false, "self"));
    }

    @Test
    void testValidateDomainOK() throws Exception {
        assertProceeds(getRequest("/domainWithForm/upload", "domainWithForm", false, "self"));
    }

    @Test
    void testValidateDomainForMinimalUIOK() throws Exception {
        assertProceeds(getRequest("/domainWithForm/uploadm", "domainWithForm", true, "self"));
    }

    @Test
    void testValidateDomainForMinimalEmbeddedUIOK() throws Exception {
        assertProceeds(getRequest("/domainWithForm/uploadm", "domainWithForm", true, "self"));
    }

    @Test
    void testValidateDomainForMinimalEmbeddedUIResultsOK() throws Exception {
        assertProceeds(getRequest("/domainWithForm/uploadm", "domainWithForm", true, null));
    }

    @Test
    void testValidateDomainForMinimalUINOK() throws Exception {
        assertNotFound(getRequest("/domainWithoutMinimalUI/uploadm", null, true, "self"));
    }

    @Test
    void testUnableToDetermineDomain() throws Exception {
        assertNotFound(getRequest("///uploadm", null, true, "self"));
    }

    @Test
    void testUnexpectedError() throws Exception {
        assertNotFound(getRequest("/domainWithNPE/uploadm", "domainWithNPE", true, "self"));
    }

    @Test
    void testNonUploadRequestNotChecked() throws Exception {
        var request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/domainNotDefined/api/info");
        when(request.getServletPath()).thenReturn("/domainNotDefined/api/info");
        assertProceeds(request);
        verifyNoInteractions(domainConfigCache);
    }

}
