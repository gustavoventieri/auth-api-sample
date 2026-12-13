package com.auth.api.framework.auth.utils.jwt;

import com.auth.api.core.shared.enumerated.Roles;
import com.auth.api.framework.auth.adapter.port.in.web.JwksController;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JwtRs256Test {

    private final JwtProperties props = propsWithNewKey(null);
    private final JwtKeyProvider keys = new JwtKeyProvider(props);

    private static JwtProperties propsWithNewKey(String keyId) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            String pem = "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----";
            return new JwtProperties(pem, null, keyId, "test-issuer", Duration.ofMinutes(5));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void tokenSignedWithPrivateKeyIsValidatedByApiAndByConsumerUsingOnlyJwks() throws Exception {
        String token = new JwtAccessTokenGenerator(props, keys).execute("user-1", Roles.values()[0]);

        assertTrue(new JwtAccessTokenValidator(props, keys).execute(token));
        assertEquals("user-1", new JwtAccessTokenExtractUserId(props, keys).execute(token));

        // Consumidor externo: só conhece o JWKS publicado.
        @SuppressWarnings("unchecked")
        Map<String, Object> jwk = ((List<Map<String, Object>>) new JwksController(keys).jwks().getBody().get("keys")).get(0);
        assertEquals(JWT.decode(token).getKeyId(), jwk.get("kid"));

        RSAPublicKey pub = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(
                new BigInteger(1, Base64.getUrlDecoder().decode((String) jwk.get("n"))),
                new BigInteger(1, Base64.getUrlDecoder().decode((String) jwk.get("e")))));
        assertDoesNotThrow(() -> JWT.require(Algorithm.RSA256(pub, null)).withIssuer("test-issuer").build().verify(token));
    }

    @Test
    void tokenFromAnotherKeyIsRejected() {
        JwtProperties otherProps = propsWithNewKey(null);
        JwtKeyProvider other = new JwtKeyProvider(otherProps);
        String forged = new JwtAccessTokenGenerator(otherProps, other).execute("user-1", Roles.values()[0]);
        assertFalse(new JwtAccessTokenValidator(props, keys).execute(forged));
    }

    @Test
    void missingPrivateKeyFailsFast() {
        assertThrows(IllegalStateException.class,
                () -> new JwtKeyProvider(new JwtProperties(" ", null, null, "test-issuer", Duration.ofMinutes(5))));
    }

    @Test
    void pemConfiguredKeysRoundTrip() {
        String privPem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(keys.privateKey().getEncoded())
                + "\n-----END PRIVATE KEY-----";
        JwtKeyProvider loaded = new JwtKeyProvider(new JwtProperties(privPem.replace("\n", "\\n"), null, "k1", "test-issuer", Duration.ofMinutes(5)));
        assertEquals(keys.publicKey(), loaded.publicKey());
        assertEquals("k1", loaded.keyId());
        assertTrue(loaded.publicKeyPem().startsWith("-----BEGIN PUBLIC KEY-----"));
    }
}
