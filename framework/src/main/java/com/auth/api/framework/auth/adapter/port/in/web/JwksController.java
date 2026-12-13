package com.auth.api.framework.auth.adapter.port.in.web;

import com.auth.api.framework.auth.utils.jwt.JwtKeyProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Resource server da chave pública usada para validar os access tokens (RS256).
 */
@RestController
@Tag(name = "JWKS Controller")
public class JwksController {

    private static final CacheControl CACHE = CacheControl.maxAge(Duration.ofHours(1)).cachePublic();

    private final JwtKeyProvider keys;

    public JwksController(JwtKeyProvider keys) {
        this.keys = keys;
    }

    @GetMapping(value = "/.well-known/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "JWKS com a chave pública (RFC 7517) para validar o access token")
    public ResponseEntity<Map<String, Object>> jwks() {
        Map<String, Object> jwk = Map.of(
                "kty", "RSA",
                "use", "sig",
                "alg", "RS256",
                "kid", keys.keyId(),
                "n", base64Url(keys.publicKey().getModulus()),
                "e", base64Url(keys.publicKey().getPublicExponent())
        );
        return ResponseEntity.ok().cacheControl(CACHE).body(Map.of("keys", List.of(jwk)));
    }

    @GetMapping(value = "/.well-known/public-key.pem", produces = MediaType.TEXT_PLAIN_VALUE)
    @Operation(summary = "Chave pública em PEM (X.509) para validar o access token")
    public ResponseEntity<String> publicKeyPem() {
        return ResponseEntity.ok().cacheControl(CACHE).body(keys.publicKeyPem());
    }

    /** Big-endian sem sinal, Base64URL sem padding (RFC 7518 §6.3.1). */
    private static String base64Url(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
