# 03 · Authentication

Tasks P3-02, P3-03, P3-04

## Public requests

- POST /auth/register accepts name (1–100 characters), email (valid address up to 254 characters) and password. Trim and lowercase email. Require 12 or more password characters within 72 UTF-8 bytes. Preserve password whitespace and reject blank passwords. Hash with BCrypt and a fresh salt.
- Return 201 with the [user representation](04-user-management.md) and role CUSTOMER. Reject a supplied role with 400. Return 409 for duplicate normalized email, including concurrent registration.
- POST /auth/login accepts email and password. Return 200 with the following shape. Unknown email and incorrect password produce the same 401 response.

```json
{"accessToken":"<jwt>","tokenType":"Bearer","expiresIn":900}
```

## Protected requests

Use Spring Security with stateless bearer tokens. Configure a signing key outside Git and pin the allowed algorithm. Validate signature, issuer, audience and expiry. Set subject to the user UUID and lifetime to 15 minutes. Resolve the current role from the database on each request. GET /auth/me returns 200 with the current user. Require login again after expiry.

## Acceptance criteria

1. Register, log in and retrieve the same UUID from /auth/me. Neither responses nor logs expose hashes or passwords.
2. Missing, expired, incorrectly signed or wrong-audience tokens return 401 on protected routes.
3. Two simultaneous registrations differing only in email case create exactly one customer.
