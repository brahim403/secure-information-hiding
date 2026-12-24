# Implementation status

Baseline 0231d5e72ca34388d93322175220ff242ff206bb, clean working tree. Status describes the local changes and existing primitives where relevant.

| Requirement | Component | Status | Evidence and remaining work |
|---|---|---|---|
| Professor browser SHA3-224 and framing | frontend/password.mjs | IMPLEMENTED AND TESTED | Both Node test cases passed, including three vectors. esbuild bundle passed. UI wiring remains pending. |
| SEC-IA-01 and Argon2 migration | PasswordHasher, frontend | PARTIALLY IMPLEMENTED | Fixed Argon2id profile and format validation. Real registration, browser blocklist, argon2-jvm compatibility, rehash and benchmarks remain open. |
| Professor memory wiping | PasswordHasher, frontend | PARTIALLY IMPLEMENTED | Frontend form-field cleanup tested. Backend wipes owned arrays. Deployed JSON/runtime handling remains unvalidated. |
| SEC-IA-02, IA-03, IA-04 and OAuth PKCE | TokenResource, IamService, Pkce | PARTIALLY IMPLEMENTED | Validated PKCE input and demo gating. Full authorization code flow, single Jakarta authentication mechanism, session persistence and CSRF remain open. |
| Professor PASETO validation and keys | PasetoV4Public, IamService, SigningKeyRing | PARTIALLY IMPLEMENTED | Bounded canonical decoding and new claim validation. Official vectors and persistent keys remain open. |
| Professor refresh and logout | RefreshTokenService | PARTIALLY IMPLEMENTED | Existing process-local rotation primitive. No persistent or HTTP lifecycle. |
| SEC-IA-05, IA-09, RD-03 | LoginThrottle, Altcha | PARTIALLY IMPLEMENTED | Capped backoff and bounded demo Argon2. Shared account/IP limiting, timing tests and browser ALTCHA remain open. |
| SEC-IA-07 and agent MFA | Totp | PARTIALLY IMPLEMENTED | Existing primitive only. Enrollment, encrypted storage and replay protection remain open. |
| SEC-IA-08 | Registration and role administration | PARTIALLY IMPLEMENTED | Demo roles are server assigned. Registration, confirmation and persistent administration remain open. |
| SEC-AZ-01 | AccessControlFilter, ArchUnit | PARTIALLY IMPLEMENTED | Runtime denies missing/conflicting policies. ArchUnit requires exactly one method policy. Deployed tests remain open. |
| SEC-IA-06, AZ-02–07, RD-01–02 | Ticketing and persistence | PARTIALLY IMPLEMENTED | Contextual scan authorization implemented and tested (#3): assignment, Ed25519 signature, event, slot, gate and one-time use, with a reason per refusal and no consumption on refusal. Assignments are ADMIN-only until events have an owner. The ticket signing key is loaded from a PKCS#12 key store with key-id rotation, fail-closed (#6). Event ownership (SEC-AZ-04), PostgreSQL, terminal identity, scoped audit and transactional admission remain open. |
| SEC-AZ-08, RD-05, RD-08–10 | WildFly, PostgreSQL and Elytron | BLOCKED | Corrected paths. Local end-to-end validation requires Java 25, WildFly and PostgreSQL. Limits, datasource and secret/key provisioning remain to be implemented. |
| SEC-DC-07, DC-10–11, DC-15, AU-01–07 | Privacy and audit | PARTIALLY IMPLEMENTED | Token response no-store and removal of raw password handling. Audit, retention, centralized error handling and PWA cache controls remain open. |
| SEC-RD-11–13 | CI/CD | PARTIALLY IMPLEMENTED | Frontend CI job configured, corresponding local build and tests passed. Java security gates and artifact validation remain open. |
| NF-01–08 | Stack validation | BLOCKED | Requires a target deployment and relevant business operations. No target throughput, recovery or authentication benchmark claimed. |
| Internal proof and image algorithms | middleware/proof and hiding-engine | OUT OF SCOPE | Existing engines preserved. Integration checks remain part of ticketing work. |

Reproduce frontend evidence with npm ci, npm test and npm run build in frontend/. The Java 25 build uses mvn -B -ntp verify at the repository root. This host's configured JAVA_HOME points to a missing Java 25 installation. Java 17 diagnostic details are recorded in the technical report.
The Java 17 preview diagnostic passed 29 tests, including ArchUnit and the existing proof and hiding tests. This is diagnostic evidence only. Java 25 and deployed API verification remain pending.
