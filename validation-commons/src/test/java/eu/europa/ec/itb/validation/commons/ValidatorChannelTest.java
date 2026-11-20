package eu.europa.ec.itb.validation.commons;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ValidatorChannelTest {

    @Test
    void testDefinedValues() {
        assertEquals("form", ValidatorChannel.FORM.getName());
        assertEquals("email", ValidatorChannel.EMAIL.getName());
        assertEquals("rest_api", ValidatorChannel.REST_API.getName());
        assertEquals("soap_api", ValidatorChannel.SOAP_API.getName());
        assertEquals("gitb_rest_api", ValidatorChannel.GITB_REST_API.getName());
    }

    @Test
    void testByNameOk() {
        assertEquals(ValidatorChannel.REST_API, ValidatorChannel.byName("rest_api"));
        assertEquals(ValidatorChannel.GITB_REST_API, ValidatorChannel.byName("gitb_rest_api"));
    }

    @Test
    void testByNameNok() {
        assertThrows(IllegalArgumentException.class, () -> ValidatorChannel.byName("rest_api_bad"));
    }

}
