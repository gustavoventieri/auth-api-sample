package com.auth.api.framework.auth.utils.jwt;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth.api.core.auth.application.port.in.accessToken.GenerateAccessTokenUseCase;
import com.auth.api.core.shared.enumerated.Roles;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Date;

@Component
public class JwtAccessTokenGenerator implements GenerateAccessTokenUseCase {

    private final JwtProperties properties;
    private final JwtKeyProvider keys;
    private final Algorithm algorithm;

    public JwtAccessTokenGenerator(JwtProperties properties, JwtKeyProvider keys) {
        this.properties = properties;
        this.keys = keys;
        this.algorithm = Algorithm.RSA256(keys.publicKey(), keys.privateKey());
    }

    @Override
    public String execute(String userId, Roles role) {

        Instant now = Instant.now();

        return JWT.create()
                .withKeyId(keys.keyId())
                .withIssuer(properties.issuer())
                .withSubject(userId)
                .withClaim("role", role.name())
                .withIssuedAt(Date.from(now))
                .withExpiresAt(Date.from(now.plus(properties.expiration())))
                .sign(algorithm);
    }
}
