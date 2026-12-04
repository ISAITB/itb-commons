package eu.europa.ec.itb.validation.commons.war.ratelimit;

import eu.europa.ec.itb.validation.commons.RateLimitPolicy;
import eu.europa.ec.itb.validation.commons.config.ApplicationConfig;
import eu.europa.ec.itb.validation.commons.test.BaseTest;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RateLimitKeyGeneratorTest extends BaseTest {

    @Test
    void testConfigurationWithIpHeader() {
        var config = new ApplicationConfig.RateLimit();
        config.setIpHeader("My-Header");
        var request = mock(HttpServletRequest.class);
        when(request.getHeader("My-Header")).thenReturn("127.0.0.1");
        when(request.getRemoteAddr()).thenReturn("127.0.0.2");
        var requestWithoutHeader = mock(HttpServletRequest.class);
        when(requestWithoutHeader.getHeader("My-Header")).thenReturn(null);
        when(requestWithoutHeader.getRemoteAddr()).thenReturn("127.0.0.2");

        var generator = new RateLimitKeyGenerator(config);
        var key1 = generator.generate(request, RateLimitPolicy.UI_VALIDATE);
        assertNotNull(key1);
        assertEquals("127.0.0.1|"+RateLimitPolicy.UI_VALIDATE.getConfigurationKey(), key1);
        var key2 = generator.generate(requestWithoutHeader, RateLimitPolicy.UI_VALIDATE);
        assertNotNull(key2);
        assertEquals("127.0.0.2|"+RateLimitPolicy.UI_VALIDATE.getConfigurationKey(), key2);
    }

    @Test
    void testConfigurationWithoutIpHeader() {
        var config = new ApplicationConfig.RateLimit();
        var request = mock(HttpServletRequest.class);
        when(request.getHeader("My-Header")).thenReturn("127.0.0.1");
        when(request.getRemoteAddr()).thenReturn("127.0.0.2");

        var generator = new RateLimitKeyGenerator(config);
        var key = generator.generate(request, RateLimitPolicy.UI_VALIDATE);
        assertNotNull(key);
        assertEquals("127.0.0.2|"+RateLimitPolicy.UI_VALIDATE.getConfigurationKey(), key);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "evil.example.com",     // Hostname (must never be resolved).
            "localhost",            // Hostname that would resolve.
            "not an address",       // Garbage.
            "1.2.3",                // Ambiguous IPv4 short form.
            "256.1.1.1",            // Out of range.
            "01.2.3.4",             // Leading zeros (ambiguous octal form).
            "1.2.3.4:8080",         // IPv4 with port.
            "zz::1"                 // Invalid IPv6.
    })
    void testInvalidHeaderValueFallsBackToRemoteAddress(String headerValue) {
        var config = new ApplicationConfig.RateLimit();
        config.setIpHeader("X-Real-IP");
        var request = mock(HttpServletRequest.class);
        when(request.getHeader("X-Real-IP")).thenReturn(headerValue);
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");
        var generator = new RateLimitKeyGenerator(config);
        assertEquals("10.0.0.1|"+RateLimitPolicy.REST_VALIDATE.getConfigurationKey(), generator.generate(request, RateLimitPolicy.REST_VALIDATE));
    }

    @Test
    void testListHeaderUsesRightMostAddress() {
        var config = new ApplicationConfig.RateLimit();
        config.setIpHeader("X-Forwarded-For");
        var request = mock(HttpServletRequest.class);
        // The left-most values are client-controlled, the right-most one is added by the proxy.
        when(request.getHeader("X-Forwarded-For")).thenReturn("6.6.6.6, 1.2.3.4 , 5.6.7.8");
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");
        var generator = new RateLimitKeyGenerator(config);
        assertEquals("5.6.7.8|"+RateLimitPolicy.REST_VALIDATE.getConfigurationKey(), generator.generate(request, RateLimitPolicy.REST_VALIDATE));
    }

    @Test
    void testBlankHeaderFallsBackToRemoteAddress() {
        var config = new ApplicationConfig.RateLimit();
        config.setIpHeader("X-Real-IP");
        var request = mock(HttpServletRequest.class);
        when(request.getHeader("X-Real-IP")).thenReturn("  ");
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");
        var generator = new RateLimitKeyGenerator(config);
        // Repeated calls (the missing header warning is only logged once).
        assertEquals("10.0.0.1|"+RateLimitPolicy.REST_VALIDATE.getConfigurationKey(), generator.generate(request, RateLimitPolicy.REST_VALIDATE));
        assertEquals("10.0.0.1|"+RateLimitPolicy.REST_VALIDATE.getConfigurationKey(), generator.generate(request, RateLimitPolicy.REST_VALIDATE));
    }

    @Test
    void testIpv6AddressesGroupedByPrefix() {
        var config = new ApplicationConfig.RateLimit();
        var generator = new RateLimitKeyGenerator(config);
        var request1 = mock(HttpServletRequest.class);
        when(request1.getRemoteAddr()).thenReturn("2001:db8:1:2:aaaa:bbbb:cccc:dddd");
        var request2 = mock(HttpServletRequest.class);
        when(request2.getRemoteAddr()).thenReturn("2001:0db8:0001:0002:0000:0000:0000:0001");
        var request3 = mock(HttpServletRequest.class);
        when(request3.getRemoteAddr()).thenReturn("[2001:db8:1:3::1]");
        var key1 = generator.generate(request1, RateLimitPolicy.UI_VALIDATE);
        var key2 = generator.generate(request2, RateLimitPolicy.UI_VALIDATE);
        var key3 = generator.generate(request3, RateLimitPolicy.UI_VALIDATE);
        assertEquals("2001:db8:1:2:0:0:0:0/64|"+RateLimitPolicy.UI_VALIDATE.getConfigurationKey(), key1);
        assertEquals(key1, key2);
        assertNotEquals(key1, key3);
    }

    @Test
    void testIpv4MappedIpv6TreatedAsIpv4() {
        var config = new ApplicationConfig.RateLimit();
        var generator = new RateLimitKeyGenerator(config);
        var request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("::ffff:1.2.3.4");
        assertEquals("1.2.3.4|"+RateLimitPolicy.UI_VALIDATE.getConfigurationKey(), generator.generate(request, RateLimitPolicy.UI_VALIDATE));
    }

    @Test
    void testParseAddress() {
        assertTrue(RateLimitKeyGenerator.parseAddress("1.2.3.4").isPresent());
        assertTrue(RateLimitKeyGenerator.parseAddress("::1").isPresent());
        assertTrue(RateLimitKeyGenerator.parseAddress("fe80::1%eth0").isPresent());
        assertFalse(RateLimitKeyGenerator.parseAddress(null).isPresent());
        assertFalse(RateLimitKeyGenerator.parseAddress("").isPresent());
        assertFalse(RateLimitKeyGenerator.parseAddress("example.com").isPresent());
    }

}
