package com.auth.api.framework.auth.utils.jwt;

import com.auth.api.core.shared.enumerated.Roles;
import com.auth.api.framework.auth.adapter.port.in.web.JwksController;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JwtRs256Test {

    private final JwtProperties props = new JwtProperties(null, null, null, "test-issuer", Duration.ofMinutes(5));
    private final JwtKeyProvider keys = new JwtKeyProvider(props);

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
        JwtKeyProvider other = new JwtKeyProvider(props);
        String forged = new JwtAccessTokenGenerator(props, other).execute("user-1", Roles.values()[0]);
        assertFalse(new JwtAccessTokenValidator(props, keys).execute(forged));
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
