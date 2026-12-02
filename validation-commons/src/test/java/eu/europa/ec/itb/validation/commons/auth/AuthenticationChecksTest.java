package eu.europa.ec.itb.validation.commons.auth;

import eu.europa.ec.itb.validation.commons.auth.AuthenticationChecks.UsernameToken;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static eu.europa.ec.itb.validation.commons.config.AuthConfig.TokenPasswordType.DIGEST;
import static eu.europa.ec.itb.validation.commons.config.AuthConfig.TokenPasswordType.TEXT;
import static org.junit.jupiter.api.Assertions.*;

class AuthenticationChecksTest {

    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");
    private static final Duration MAX_AGE = Duration.ofSeconds(300);

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    /** Map-backed registry that remembers nonces forever. */
    private static class SetNonceRegistry implements NonceRegistry {
        final Set<String> seen = new HashSet<>();
        @Override
        public boolean register(String nonce, Duration ttl) {
            return seen.add(nonce);
        }
    }

    /** The digest calculation, copied from gitb-ng's HttpHeaderHandler to verify compatibility. */
    private static String gitbDigest(String nonce, String created, String password) throws Exception {
        byte[] passwordBytes = password.getBytes(StandardCharsets.UTF_8);
        byte[] b1 = Base64.getDecoder().decode(nonce);
        byte[] b2 = created.getBytes(StandardCharsets.UTF_8);
        byte[] b4 = new byte[b1.length + b2.length + passwordBytes.length];
        System.arraycopy(b1, 0, b4, 0, b1.length);
        System.arraycopy(b2, 0, b4, b1.length, b2.length);
        System.arraycopy(passwordBytes, 0, b4, b1.length + b2.length, passwordBytes.length);
        return Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-1").digest(b4));
    }

    private static UsernameToken digestToken(String user, String password, String nonce, Instant created) throws Exception {
        var createdText = created.toString();
        return new UsernameToken(user, gitbDigest(nonce, createdText, password), AuthenticationChecks.PASSWORD_TYPE_DIGEST, nonce, createdText);
    }

    private static final String NONCE = Base64.getEncoder().encodeToString("0123456789abcdef".getBytes(StandardCharsets.UTF_8));

    @Test
    void testBasicValid() {
        assertTrue(AuthenticationChecks.checkBasic(basic("user", "pass"), "user", "pass"));
        assertTrue(AuthenticationChecks.checkBasic("basic " + basic("user", "pass").substring(6), "user", "pass"));
    }

    @Test
    void testBasicPasswordWithColon() {
        assertTrue(AuthenticationChecks.checkBasic(basic("user", "pa:ss"), "user", "pa:ss"));
    }

    @Test
    void testBasicWrong() {
        assertFalse(AuthenticationChecks.checkBasic(basic("user", "other"), "user", "pass"));
        assertFalse(AuthenticationChecks.checkBasic(basic("other", "pass"), "user", "pass"));
    }

    @Test
    void testBasicMalformed() {
        assertFalse(AuthenticationChecks.checkBasic(null, "user", "pass"));
        assertFalse(AuthenticationChecks.checkBasic("", "user", "pass"));
        assertFalse(AuthenticationChecks.checkBasic("Bearer abc", "user", "pass"));
        assertFalse(AuthenticationChecks.checkBasic("Basic !!!notbase64", "user", "pass"));
        assertFalse(AuthenticationChecks.checkBasic("Basic " + Base64.getEncoder().encodeToString("nocolon".getBytes(StandardCharsets.UTF_8)), "user", "pass"));
        assertTrue(AuthenticationChecks.parseBasic("Basic x").isEmpty());
    }

    @Test
    void testApiKey() {
        assertTrue(AuthenticationChecks.checkApiKey("secret", "secret"));
        assertFalse(AuthenticationChecks.checkApiKey("wrong", "secret"));
        assertFalse(AuthenticationChecks.checkApiKey(null, "secret"));
        assertFalse(AuthenticationChecks.checkApiKey("secret", null));
    }

    @Test
    void testSecretToStringsDoNotLeak() {
        assertFalse(new AuthenticationChecks.Credentials("u", "topsecret").toString().contains("topsecret"));
        assertFalse(new UsernameToken("u", "topsecret", null, null, null).toString().contains("topsecret"));
    }

    @Test
    void testTextToken() {
        var registry = new SetNonceRegistry();
        assertTrue(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", "p", AuthenticationChecks.PASSWORD_TYPE_TEXT, null, null), "u", "p", TEXT, MAX_AGE, NOW, registry));
        // No type means text.
        assertTrue(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", "p", null, null, null), "u", "p", TEXT, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", "x", AuthenticationChecks.PASSWORD_TYPE_TEXT, null, null), "u", "p", TEXT, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("x", "p", AuthenticationChecks.PASSWORD_TYPE_TEXT, null, null), "u", "p", TEXT, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(null, "u", "p", TEXT, MAX_AGE, NOW, registry));
    }

    @Test
    void testOnlyTheExpectedPasswordTypeIsAccepted() throws Exception {
        var registry = new SetNonceRegistry();
        // A valid digest token when text is expected.
        assertFalse(AuthenticationChecks.checkUsernameToken(digestToken("u", "p", NONCE, NOW), "u", "p", TEXT, MAX_AGE, NOW, registry));
        // A valid text token (explicit or implied) when a digest is expected.
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", "p", AuthenticationChecks.PASSWORD_TYPE_TEXT, null, null), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", "p", null, null, null), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        // An unknown type is not considered as text.
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", "p", "urn:other", null, null), "u", "p", TEXT, MAX_AGE, NOW, registry));
        assertTrue(registry.seen.isEmpty());
    }

    @Test
    void testDigestValid() throws Exception {
        var registry = new SetNonceRegistry();
        assertTrue(AuthenticationChecks.checkUsernameToken(digestToken("u", "p", NONCE, NOW), "u", "p", DIGEST, MAX_AGE, NOW, registry));
    }

    @Test
    void testDigestMatchesGitbCalculation() throws Exception {
        var created = NOW.toString();
        assertEquals(gitbDigest(NONCE, created, "p"), AuthenticationChecks.calculateDigest(Base64.getDecoder().decode(NONCE), created, "p"));
    }

    @Test
    void testDigestWrongPassword() throws Exception {
        var registry = new SetNonceRegistry();
        assertFalse(AuthenticationChecks.checkUsernameToken(digestToken("u", "wrong", NONCE, NOW), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(digestToken("x", "p", NONCE, NOW), "u", "p", DIGEST, MAX_AGE, NOW, registry));
    }

    @Test
    void testDigestFailureDoesNotRegisterNonce() throws Exception {
        var registry = new SetNonceRegistry();
        assertFalse(AuthenticationChecks.checkUsernameToken(digestToken("u", "wrong", NONCE, NOW), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertTrue(registry.seen.isEmpty());
        // The legitimate call using the same nonce still works.
        assertTrue(AuthenticationChecks.checkUsernameToken(digestToken("u", "p", NONCE, NOW), "u", "p", DIGEST, MAX_AGE, NOW, registry));
    }

    @Test
    void testDigestReplay() throws Exception {
        var registry = new SetNonceRegistry();
        var token = digestToken("u", "p", NONCE, NOW);
        assertTrue(AuthenticationChecks.checkUsernameToken(token, "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(token, "u", "p", DIGEST, MAX_AGE, NOW, registry));
    }

    @Test
    void testDigestCreatedOutsideWindow() throws Exception {
        var registry = new SetNonceRegistry();
        // Expired.
        assertFalse(AuthenticationChecks.checkUsernameToken(digestToken("u", "p", NONCE, NOW.minus(MAX_AGE).minusSeconds(1)), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        // Too far in the future.
        assertFalse(AuthenticationChecks.checkUsernameToken(digestToken("u", "p", NONCE, NOW.plus(MAX_AGE).plusSeconds(1)), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        // Edge of the window is accepted.
        assertTrue(AuthenticationChecks.checkUsernameToken(digestToken("u", "p", NONCE, NOW.minus(MAX_AGE)), "u", "p", DIGEST, MAX_AGE, NOW, registry));
    }

    @Test
    void testDigestMissingParts() throws Exception {
        var registry = new SetNonceRegistry();
        var valid = digestToken("u", "p", NONCE, NOW);
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", valid.password(), valid.passwordType(), null, valid.created()), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", valid.password(), valid.passwordType(), NONCE, null), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", valid.password(), valid.passwordType(), NONCE, "not-a-date"), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertFalse(AuthenticationChecks.checkUsernameToken(new UsernameToken("u", valid.password(), valid.passwordType(), "!!!", valid.created()), "u", "p", DIGEST, MAX_AGE, NOW, registry));
        assertTrue(registry.seen.isEmpty());
    }

    @Test
    void testDigestIsNotAcceptedAsPlainPassword() throws Exception {
        // A digest-type token must not be accepted by sending the password itself.
        var registry = new SetNonceRegistry();
        var token = new UsernameToken("u", "p", AuthenticationChecks.PASSWORD_TYPE_DIGEST, NONCE, NOW.toString());
        assertFalse(AuthenticationChecks.checkUsernameToken(token, "u", "p", DIGEST, MAX_AGE, NOW, registry));
    }

}
