# Tessera — Décisions & hypothèses (journal)

Une ligne par décision. `D-xx` = décision ; les hypothèses non tranchées sont
marquées **à confirmer**.

## Déploiement

**D-01 — Correctifs des scripts CLI WildFly fournis.** Les originaux sont
conservés tels quels dans `infra/wildfly/cli/original/` ; les copies corrigées
sont dans `infra/wildfly/cli/`. Deux changements :
- CORS : `Access-Control-Allow-Origin` `*` → `%{i,Origin}` dans `default-host.cli`
  (un `*` avec `Access-Control-Allow-Credentials: true` est rejeté par les
  navigateurs ; l'origine est déjà filtrée par la regex du `predicate`).
- Parenthèse fermante ajoutée sur la ligne `corsRegex` de `default-host.cli` et
  `add-host.cli` (alignée sur `add-api.cli`). **Vérifié** : jboss-cli de WildFly 42
  *tolère* son absence (l'original s'applique aussi) — correction par rigueur.
Les deux scripts corrigés ont été appliqués sur un WildFly 42 local
(« batch executed successfully ») ; `Access-Control-Allow-Origin=%{i,Origin}`,
HSTS et redirection http→https confirmés.

**D-02 — Interface de management non publiée.** Ports 9990 (natif) et 9993
(HTTPS/remoting) liés au réseau interne, non exposés. Le cahier mentionnait 9990 ;
on aligne sur **9990 + 9993**.

**D-03 — Domaines placeholder.** `your-domain.local` (dev) / `your-domain.tld`
(prod) dans les `.properties` jusqu'à obtention des domaines réels.

**D-04 — TLS.** mkcert en dev, Let's Encrypt en prod ; TLS 1.3 (1.2 min), HSTS,
CAA (DNS), CRL/OCSP. **Non exécuté** ici (pas de VPS/DNS).

## Question ouverte

**Q-01 — « Éviter l'interruption par des applications malveillantes ».**
Interprétation retenue : protéger l'écran de connexion / l'invite biométrique du
détournement (overlay, clickjacking). Mesures web appliquées/prévues : CSP
`frame-ancestors 'none'`, `X-Frame-Options`, pas de script tiers, SRI. **À
confirmer** : la consigne vise-t-elle autre chose (p. ex. attaques inter-apps au
niveau OS) ?

---

## Étape 1 — Gestion des erreurs & hygiène des journaux

**D-05 — Format d'erreur RFC 9457.** Toutes les erreurs REST →
`application/problem+json` (`type/title/status/detail` + `correlationId` généré
serveur). Le `detail` est **figé par code** (aucune spécificité) pour empêcher
l'énumération. Mappers globaux : `ThrowableMapper` (500), `WebApplicationExceptionMapper`
(404/405/406/413/415/401/403, `WWW-Authenticate: Bearer` sur 401),
`ConstraintViolationMapper` (400), `ProcessingExceptionMapper`/`MalformedJsonMapper`
(JSON illisible → 400).

**D-06 — Filtre d'accès fail-closed.** Toute exception dans `AccessControlFilter`
→ refus (403). Le 401 de `TokenResource` passe par le mapper global (uniforme).

**D-07 — Pages d'erreur Undertow muettes.** `WEB-INF/web.xml` : `<error-page>` →
`/error.html` générique pour les erreurs hors JAX-RS ; les réponses JAX-RS
(problem+json, corps déjà commité) ne sont pas écrasées.

**D-08 — Dépendance épinglée (test).** `org.eclipse.parsson:parsson:1.1.7` en
scope **test** (implémentation JSON-P pour les tests unitaires ; WildFly la fournit
à l'exécution).

**Vérifié (étape 1)** : `mvn verify` → 41 tests verts sur Java 25 ; déployé sur
WildFly 42 (offset 100, car 8080 occupé par MISP localement) ; **11 erreurs
provoquées** en problem+json sans trace/SQL/chemin/classe ; énumération
indistinguable (401 mauvais-mdp == 401 compte-inconnu) ; **0 secret** dans les logs.

---

## Issue #3 — Scan contextuel

**D-09 — Ordre des contrôles du scan.** Affectation de l'agent → billet connu →
signature → événement → déjà utilisé → créneau → porte → consommation atomique.
Seule la dernière étape consomme le billet. La signature est vérifiée avant de lire
les claims, pour qu'un faussaire ne puisse pas réécrire l'événement. Un billet déjà
utilisé donne `ALREADY_USED` même à la mauvaise porte (alerte fraude, pas simple
redirection) ; un agent d'un autre événement reçoit toujours `WRONG_EVENT`.

**D-10 — Motif de refus renvoyé à l'agent.** `WRONG_EVENT`, `WRONG_GATE`,
`OUTSIDE_SLOT`, `INVALID_SIGNATURE`, `ALREADY_USED`, `NOT_ASSIGNED`, chacun avec un
niveau d'alerte et un message d'action. Justification : l'agent est authentifié et
doit pouvoir rediriger la personne. Un code inconnu reste un `DENIED` générique.
SEC-AZ-03 demande un « motif générique » : **écart assumé**, tranché par l'issue #3.

**D-11 — Clés des billets (`TicketKeys`).** L'émission signe avec la clé privée ; le
scan n'utilise que la clé publique. Un test ArchUnit interdit tout autre appel à la
clé privée. ~~Risque connu : la paire est régénérée à chaque démarrage.~~ Corrigé par D-14
(issue #6).

**D-12 — Créneaux et heure.** Un `Event` associe chaque créneau à une fenêtre
[début, fin) ; le champ `slot` du billet la référence. `ScanService` reçoit une
`Clock` injectée (UTC réelle en production, heure fixe dans les tests). Événement ou
créneau inconnu → `OUTSIDE_SLOT` (refus par défaut).

**D-13 — Affectations gérées par l'administrateur, temporairement.** Tant qu'un
événement n'a pas de propriétaire, un organisateur pourrait retirer les agents d'un
autre (déni de service) : `PUT`/`DELETE /assignments` sont réservés à `ADMIN`.
Retour à l'organisateur propriétaire dans l'issue de gestion des événements.

**Vérifié (issue #3)** : `mvn -B -ntp verify` → 108 tests verts sur Java 25
(tests écrits d'abord : 11 échecs attendus avant les contrôles, 0 après).

**D-14 — Clé de signature persistante (issue #6).** `TicketKeys` charge les clés
depuis un keystore PKCS#12 créé avec `keytool` (outil du JDK, aucune dépendance
ajoutée), configuré par trois propriétés système : `tessera.ticket.keystore.path`,
`tessera.ticket.keystore.password`, `tessera.ticket.key.current`.
- **Identifiant de clé = alias** : chaque billet porte le `kid` de la clé qui l'a
  signé ; le scan cherche la clé publique par ce `kid`. Toutes les clés Ed25519 du
  keystore vérifient, seule la clé courante signe → rotation sans invalider les
  anciens billets. `kid` inconnu → `INVALID_SIGNATURE`.
- **Refus par défaut** : keystore absent, mot de passe faux, alias absent, clé non
  Ed25519 ou clé privée ne correspondant pas à son certificat → exception au
  démarrage (bean créé dès le déploiement), jamais de clé générée en silence. Les
  messages d'erreur ne contiennent jamais le mot de passe.
- **Tests** : `TicketKeys.ephemeral()` (clé en mémoire, `kid` aléatoire) ; un test
  ArchUnit interdit de l'appeler dans le code de production. Le constructeur
  `IssuanceService(TicketRepository)`, qui générait sa propre clé, est supprimé.
- **Pourquoi PKCS#12 et pas Elytron directement** : un keystore standard se lit
  avec l'API Java seule et se teste sans serveur ; Elytron protège le mot de passe
  (expression chiffrée, à valider sur WildFly 42).
- **Limites** : les billets eux-mêmes restent en mémoire (PostgreSQL à venir), donc
  un redémarrage réel les perd encore ; le test « redémarrage » recharge la clé depuis
  le fichier en gardant le dépôt. La clé des jetons de connexion (`SigningKeyRing`,
  module iam) est toujours régénérée au démarrage : hors périmètre, issue séparée.

**Vérifié (issue #6)** : `mvn -B -ntp verify` → 120 tests verts sur Java 25.
