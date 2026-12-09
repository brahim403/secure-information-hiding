# Étape 1 — Gestion des erreurs & hygiène des journaux

## But (en une phrase)
Toutes les erreurs de l'API répondent désormais dans un **format uniforme et sobre**
(RFC 9457 `application/problem+json`) **sans jamais révéler** de trace de pile, de SQL,
de chemin interne ni d'indice permettant de deviner si un compte existe ; et les
journaux ne peuvent plus être **falsifiés** par injection de retours à la ligne.

## Pourquoi (le risque qu'on ferme)
Un message d'erreur bavard (`NullPointerException at tn.supcom…`, une requête SQL,
un chemin `/home/…`) **aide l'attaquant** à cartographier le système. De même, si une
erreur « utilisateur inconnu » diffère de « mauvais mot de passe », il peut
**énumérer les comptes**. Enfin, si on journalise une valeur qui contient `\n`, un
attaquant peut **forger une fausse ligne de log** (log injection / CRLF).

## Fichiers à lire d'abord
1. `middleware/api/.../error/ProblemDetails.java` — construit le corps RFC 9457.
2. `middleware/api/.../error/ThrowableMapper.java` — le filet « catch-all » 500.
3. `middleware/api/.../error/WebApplicationExceptionMapper.java` — 404/405/415/401/403…
4. `middleware/api/.../error/ProcessingExceptionMapper.java` — JSON malformé → 400.
5. `middleware/api/.../log/LogSanitizer.java` — neutralise CR/LF/Unicode.
6. `middleware/api/.../security/AccessControlFilter.java` — devenu **fail-closed**.
7. `middleware/api/src/main/webapp/WEB-INF/web.xml` — pages d'erreur « muettes » hors JAX-RS.

## Lecture guidée du code
- **`ProblemDetails.body(status, correlationId)`** : renvoie un `JsonObject` avec
  `type/title/status/detail/correlationId`. Le `detail` est **générique par code**
  (une map figée) → deux erreurs 401 se lisent **à l'identique** (anti-énumération),
  et le `correlationId` (UUID) permet au serveur de retrouver l'incident dans ses
  logs **sans exposer quoi que ce soit** au client.
- **`ThrowableMapper`** : toute exception non prévue → **500 générique**. La trace
  complète est logguée **côté serveur** (jamais renvoyée). On ne logue que le
  `correlationId` + le **nom de la classe** d'exception, pas le message ni le corps.
- **`WebApplicationExceptionMapper`** : lit le **code** porté par l'exception JAX-RS
  (404, 405, 406, 415, 400, 401, 403…) et ajoute `WWW-Authenticate: Bearer` sur un 401.
- **`AccessControlFilter`** : tout le corps est dans un `try { … } catch (RuntimeException) { deny(ctx); }`
  → **la moindre erreur dans le filtre d'accès = refus** (fail-closed), jamais un
  accès accordé par défaut.
- **`LogSanitizer.clean`** : remplace `\n`, `\r`, `U+2028`, `U+2029` et tout
  caractère de contrôle par `_`, **garde les espaces**, et **plafonne la longueur**.
- **`TokenResource`** : l'échec d'authentification `throw new NotAuthorizedException("Bearer")`
  → passe par le mapper global → **401 problem+json uniforme** (au lieu d'un 401 nu).

## Commandes exactes (réellement exécutées)
```bash
export JAVA_HOME=~/tools/jdk-25
mvn -B verify                                  # 41 tests verts (dont les nouveaux)
# déploiement local (port 8080 occupé par MISP → offset 100 → http 8180) :
cp middleware/api/target/tessera-api.war ~/tools/wildfly-42/standalone/deployments/
~/tools/wildfly-42/bin/standalone.sh -b 127.0.0.1 -Djboss.socket.binding.port-offset=100 -Dtessera.demo.enabled=true
# puis des curls pour provoquer 404/405/415/406/400/401/403 (voir « vérifié »)
```

## La tentative échouée de l'attaquant
1. **Énumération** : il envoie « bon login + mauvais mot de passe » puis « login
   inexistant ». Les **deux réponses sont strictement identiques** (401,
   `{"title":"Unauthorized",…}`, même `WWW-Authenticate`) → il **ne peut pas**
   savoir quels comptes existent. *(Vérifié : bodyA == bodyB.)*
2. **Fuite d'info** : il envoie un JSON cassé en espérant une stack trace. Il reçoit
   un **400 générique** `problem+json`, aucun détail. La vraie erreur
   (`jakarta.ws.rs.ProcessingException`) reste **dans le log serveur**.
3. **Log injection** : il met `user\r\n2026 ADMIN granted` dans un champ. `LogSanitizer`
   le transforme en **une seule ligne** `user__2026 ADMIN granted` → impossible de
   forger une fausse entrée.

## Limites (honnête)
- Le `tessera.demo.enabled` + les clientHash par variables d'environnement restent
  un **mode démo** ; pas de vrai flux OAuth ni de base de données (étape 2).
- `ProcessingExceptionMapper` mappe **toute** `ProcessingException` en 400 ; c'est
  correct pour un corps illisible, mais c'est un filet large.
- Les en-têtes `Server`/`X-Powered-By` ne sont pas encore neutralisés (durcissement
  déploiement).
- Le 413 (charge trop grande) dépend de `max-post-size` d'Undertow (étape déploiement).

## 3 questions orales (avec réponses)
1. **Pourquoi RFC 9457 et un `correlationId` ?** Un format d'erreur standard,
   machine-lisible, **sobre** ; le `correlationId` relie la réponse client à
   l'incident dans les logs **sans** exposer de détail.
2. **Comment évites-tu l'énumération de comptes ?** Même code (401), même corps,
   même temps (Argon2 factice pour un compte inconnu) → indistinguable.
3. **C'est quoi « fail-closed » dans le filtre d'accès ?** Toute exception
   inattendue dans le filtre **refuse** la requête (403), au lieu de risquer de la
   laisser passer.

## Vérifié / Non vérifié
**Vérifié (exécuté)** :
- `mvn -B verify` sur **Java 25** → **BUILD SUCCESS, 41 tests** (dont `LogSanitizerTest` 5,
  `ProblemDetailsTest` 5, `NoConsoleLoggingArchTest` 2).
- Déployé sur **WildFly 42** : **11 erreurs provoquées** (404, 405, 415, 406, 400 JSON,
  400 validation, 401 sans jeton, 401 jeton bidon, 401 mauvais mdp, 401 compte inconnu,
  403 mauvais rôle) → **toutes `application/problem+json`**, aucune trace/SQL/chemin/classe.
- **Énumération** : 401 mauvais-mdp == 401 compte-inconnu (hors `correlationId`).
- **401** portent `WWW-Authenticate: Bearer`.
- **0 secret** (mot de passe / jeton / clientHash) dans les logs serveur.

**Non vérifié (NOT RUN)** : 413 réel (dépend d'Undertow `max-post-size`), énumération
en **temps** (test statistique de latence), déploiement TLS/VPS.
