# Chave pública JWT (RS256) para outros serviços

> Branch: `feat/jwt-public-key`

O access token é assinado com **RS256** (RSA + SHA-256). A API assina com a **chave privada** e
publica a **chave pública**, para que outros serviços (microserviços, gateways) validem o token
**sem conhecer nenhum segredo** e sem chamar a auth-api a cada request.

## Sumário

- [Como funciona](#como-funciona)
- [Endpoints](#endpoints)
- [Configuração](#configuração)
- [Gerando o par de chaves](#gerando-o-par-de-chaves)
- [Key ID (`kid`)](#key-id-kid)
- [Validando o token em outro serviço](#validando-o-token-em-outro-serviço)
- [Rotação de chaves](#rotação-de-chaves)
- [Arquitetura](#arquitetura)
- [Testes](#testes)

## Como funciona

```mermaid
sequenceDiagram
    participant U as Cliente
    participant A as auth-api
    participant M as Microserviço

    U->>A: POST /auth/mfa/totp/verify
    A-->>U: access_token (JWT assinado com a chave PRIVADA, kid no header)
    M->>A: GET /.well-known/jwks.json (1x, depois cacheado)
    A-->>M: chave PÚBLICA
    U->>M: request com o access_token
    M->>M: valida assinatura com a chave pública
```

- Só a auth-api tem a chave privada, então só ela consegue **emitir** tokens.
- A chave pública pode ser distribuída livremente: serve apenas para **validar**.
- Os claims do token são `iss`, `sub` (id do usuário), `role`, `iat` e `exp`.

## Endpoints

Públicos (sem autenticação). Com o `context-path` da aplicação, ficam em `/api/v1/...`.

| Método | Rota                           | Retorno                                  |
|--------|--------------------------------|------------------------------------------|
| `GET`  | `/.well-known/jwks.json`       | JWKS ([RFC 7517](https://datatracker.ietf.org/doc/html/rfc7517)) com a chave pública |
| `GET`  | `/.well-known/public-key.pem`  | Chave pública em PEM (X.509)             |

Ambos enviam `Cache-Control: public, max-age=3600`.

```json
{
  "keys": [
    { "kty": "RSA", "use": "sig", "alg": "RS256", "kid": "key-1", "n": "...", "e": "AQAB" }
  ]
}
```

## Configuração

| Variável          | Obrigatória | Descrição                                                                 |
|-------------------|-------------|---------------------------------------------------------------------------|
| `JWT_PRIVATE_KEY` | sim         | Chave privada RSA em PEM **PKCS#8**, em uma linha, com `\n` literal       |
| `JWT_KEY_ID`      | não         | `kid` publicado no JWKS e no header do token                              |
| `JWT_ISSUER`      | sim         | Claim `iss`; o consumidor deve validar o mesmo valor                      |
| `JWT_EXPIRATION_TIME` | sim     | Validade do access token (ex.: `5m`)                                      |

- A **chave pública é derivada da privada**; não existe `JWT_PUBLIC_KEY`.
- Sem `JWT_PRIVATE_KEY` a aplicação **não sobe** (erro explícito na inicialização). Não há mais
  geração automática de chave, justamente para os tokens não perderem a validade a cada restart.
- A chave privada é segredo: não commite (`env.properties` já está no `.gitignore`; adicione
  `*.pem` se guardar o arquivo no projeto) e, em produção, injete por secret.
- Com mais de uma instância da auth-api, **todas** devem usar a mesma chave privada.

## Gerando o par de chaves

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
```

Para colocar no `env.properties` (uma linha, `\n` literal):

```bash
echo "JWT_PRIVATE_KEY=$(awk 'NF {printf "%s\\n", $0}' jwt-private.pem)"
```

Cole a saída no `env.properties` e apague o `jwt-private.pem` se não for mais usá-lo.
Para conferir a chave pública correspondente:

```bash
openssl rsa -in jwt-private.pem -pubout
```

> Importante: o formato é **PKCS#8** (`-----BEGIN PRIVATE KEY-----`). Chaves no formato antigo
> `BEGIN RSA PRIVATE KEY` (PKCS#1) não são aceitas; converta com
> `openssl pkcs8 -topk8 -nocrypt -in antiga.pem -out nova.pem`.

## Key ID (`kid`)

É um rótulo opaco que liga o token à chave do JWKS: o consumidor lê o `kid` do header do token
e procura a chave com o mesmo valor.

- Deve ser **único** dentro do JWKS; use letras, números, `-` e `_` (ex.: `key-1`, `2026-12`).
- Não coloque dado sensível: ele vai em todo token e no JWKS público.
- Se `JWT_KEY_ID` ficar vazio, é usado o início do SHA-256 da chave pública, que muda
  sozinho quando a chave muda. Se você definir o seu, **troque-o ao trocar a chave**.

## Validando o token em outro serviço

O serviço consumidor só precisa da URL do JWKS e do issuer.

| Dado                | Valor                                                    |
|---------------------|----------------------------------------------------------|
| JWKS                | `http://<auth-api>:<porta>/api/v1/.well-known/jwks.json` |
| Algoritmo           | `RS256`                                                  |
| Issuer              | mesmo valor de `JWT_ISSUER`                              |
| Token               | cookie `access_token` (ou `Authorization: Bearer`)       |

Exemplo com Spring Boot (`spring-boot-starter-oauth2-resource-server`):

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          jwk-set-uri: http://auth-api:8080/api/v1/.well-known/jwks.json
```

```java
@Bean
JwtDecoder jwtDecoder(@Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String uri) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(uri).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("Financial API"));
    return decoder;
}
```

- Não use `issuer-uri`: ele depende de `/.well-known/openid-configuration`, que a auth-api não expõe.
- Para usar a claim `role` em `@PreAuthorize`, configure um `JwtGrantedAuthoritiesConverter` com
  `setAuthoritiesClaimName("role")` e prefixo `ROLE_`.
- Se o token vier no cookie `access_token`, registre um `BearerTokenResolver` que o leia.
- O Nimbus cacheia o JWKS e rebusca quando aparece um `kid` desconhecido.
- A validação é local: um token continua válido até expirar, mesmo após logout
  (veja [access-token-revocation](to-do/access-token-revocation.md)).

## Rotação de chaves

**Ainda não suportada sem impacto.** O JWKS publica uma única chave; ao trocar `JWT_PRIVATE_KEY`,
os tokens emitidos com a chave anterior deixam de ser válidos (até 5 min, a validade do token).
Para rotação sem derrubar sessões, o JWKS precisaria publicar a chave antiga e a nova ao mesmo
tempo.

## Arquitetura

Tudo em `framework/` (detalhe de infraestrutura; o `core` não conhece JWT):

| Classe | Papel |
|--------|-------|
| `auth/utils/jwt/JwtProperties` | Propriedades `app.jwt.*` |
| `auth/utils/jwt/JwtKeyProvider` | Lê o PEM, deriva a pública, define o `kid` |
| `auth/utils/jwt/JwtAccessTokenGenerator` | Assina com a privada (RS256) e põe o `kid` |
| `auth/utils/jwt/JwtAccessTokenValidator`, `...ExtractRole`, `...ExtractUserId` | Validam com a pública |
| `auth/adapter/port/in/web/JwksController` | Endpoints `/.well-known/*` |
| `shared/config/security/SecurityEndpoints` | Libera os endpoints acima sem autenticação |

## Testes

`JwtRs256Test` cobre: token validado pela API e por um consumidor que usa **só o JWKS**; token
assinado por outra chave é rejeitado; leitura de PEM com `\n` literal; falha na ausência da chave.
