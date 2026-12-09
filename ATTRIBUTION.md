# 📑 Fiche d'Attribution, d'Intégrité Académique et d'Usage de l'IA

Ce document doit être obligatoirement complété, signé numériquement par chaque membre de l'équipe, et maintenu à jour à la racine du dépôt GitHub à chaque jalon.

---

## 👥 1. Identification de l'Équipe & Rôles

* **Établissement :** École Supérieure des Communications de Tunis (SUP'COM)
* **Année universitaire :** 2026–2027
* **Groupe / Trinôme ou Binôme N° :** Binôme 8
* **Nom de l'Application Métier :** Tessera
* **Dépôt :** https://github.com/brahim403/secure-information-hiding

### Membres de l'équipe :
1. **BOUJDARIA Mohamed Fourat** - Email : `mohamedfourat.boujdaria@supcom.tn` - Rôle principal : Lead Dev Backend (API Jakarta EE 11, persistance, identité et contrôle d'accès, paiement, anti-rejeu) / Expert SRE
2. **CHEIKH Brahim** - Email : `brahim.cheikh@supcom.tn` - Rôle principal : Moteur de dissimulation (filigrane, empreinte, sceau LSB), services de preuve (signature, chiffrement), PWA et application de scan

*(Répartition conforme au §3.3 du cahier des charges ; exigences de sécurité, tests et déploiement partagés, chaque pull request relue par l'autre membre.)*

---

## 📜 2. Déclaration d'Intégrité et d'Anti-Plagiat

Par la présente, nous certifions sur l'honneur que :
* L'architecture, la conception logicielle et l'implémentation métier de cette application sont le fruit de notre propre travail d'équipe.
* Aucun copier-coller de code, de diagrammes ou de documentations provenant d'un autre groupe de l'atelier n'a été effectué.
* Toute source externe (bibliothèques open-source, articles de recherche, documentation WildFly/Jakarta EE) a été correctement citée dans la documentation technique.

---

## 🤖 3. Déclaration de l'Usage des Intelligences Artificielles (IA)

Conformément aux directives de l'atelier, l'usage de l'IA est autorisé exclusivement comme **assistant à la réflexion, à la structuration ou au débogage**, et non comme substitut à la production intellectuelle.

### 📊 Tableau de transparence IA

> Pourcentages estimés par l'équipe, à valider à chaque jalon. Les documents de phase 1 ont été produits avec une forte assistance de l'IA (sujet, périmètre et choix définis par l'équipe, puis relus et validés). La **phase d'implémentation (code) a également bénéficié d'une assistance IA significative** : l'équipe a défini l'architecture, choisi les algorithmes et les paramètres de sécurité (Argon2id m=19 MiB/t=2/p=1, AES-256-GCM nonce 96 bits, Ed25519, PASETO v4.public, DCT 8×8/QIM, PSNR ≥ 40 dB…), puis a **relu, testé et vérifié** l'ensemble du code assisté par IA (tests automatisés, déploiement sur WildFly 42, revues croisées). Chaque membre doit pouvoir justifier ces choix en soutenance.

| Composant / Phase | IA utilisée (Nom/Version) | Pourcentage estimé de contenu généré | Rôle précis de l'IA & Prompts clés utilisés |
| :--- | :--- | :--- | :--- |
| **Phase 1 : Cahier des charges** | Claude (Anthropic), Claude Sonnet 5.5 | Plus de 60 % (≈ 65 %) | Aide à la structuration et à la rédaction à partir de nos choix métier (Tessera, périmètre, répartition des rôles) et du mail de l'enseignant ; mise en forme du document. Relecture, corrections et décisions par l'équipe. |
| **Phase 1 : Exigences (SRE)** | Claude (Anthropic), Claude Sonnet 5.5 | Plus de 60 % (≈ 65 %) | Structuration du recueil (approche unique par cas d'abus, six types d'exigences, matrices de traçabilité), mise en forme LaTeX. Prompt : « regénère le recueil de manière convenable à ce qui est demandé : une seule approche, justifiée, adaptée au cahier des charges ». Contenu validé et corrigé par l'équipe. |
| **Phase 2 : Threat Modelling (cahier de conception)** | Claude (Anthropic) | ≈ 65 % — à valider | Structuration de l'analyse de menaces (STRIDE, OWASP) et mise en forme ; menaces `T-xx` et architecture de sécurité définies/arbitrées par l'équipe, puis relues et validées. |
| **Développement middleware — crypto & preuves** (`middleware/proof`) | Claude (Anthropic) — Claude Code | Élevé (≈ 70–80 %) — à valider | Génération du JSON canonique (JCS), signatures Ed25519 (JCA), AES-256-GCM (nonce 96 bits + AAD) à partir des exigences `SEC-DC-xx`. **Choix d'algorithmes/paramètres par l'équipe** ; vérifié par 9 tests (dont altération d'un octet → rejet, 0 collision de nonce / 100 000). |
| **Développement middleware — identité & accès** (`middleware/iam`, `middleware/api`) | Claude (Anthropic) — Claude Code | Élevé (≈ 70–80 %) — à valider | Génération de PKCE, Argon2id (BouncyCastle), PASETO v4.public, trousseau JWK + rotation, rotation de refresh-token, TOTP, ALTCHA, filtre RBAC *fail-closed*, émission + consommation atomique. Paramètres et architecture décidés par l'équipe ; durcissement et validation des entrées relus ; vérifié par tests + déploiement WildFly 42. |
| **Moteur de Dissimulation** (`hiding-engine`) | Claude (Anthropic) — Claude Code | Élevé (≈ 70 %) — à valider | Génération de la DCT 8×8, QIM (marques robustes), sceau fragile LSB, `ImageGuard` (anti-bombe), PSNR. **Pipeline (DCT/QIM puis LSB) et cibles (PSNR ≥ 40 dB, récupération ≥ 95 %) définis par l'équipe** ; un bug de DCT inverse a été détecté par les tests et corrigé ; résultats mesurés et validés (PSNR 50,4 dB ; 100 % après JPEG Q75). |
| **Frontend — pré-hachage navigateur** (`frontend/password.mjs`) | Claude (Anthropic) | Élevé — à valider | Génération du pré-hachage SHA3-224 (séparation de domaine, longueurs préfixées, effacement mémoire) et de ses tests ; relu et testé par l'équipe (vecteurs de référence). |
| **Déploiement & CI/CD** (`infra/`, `.github/`) | Claude (Anthropic) | Moyen à élevé — à valider | Correction des scripts CLI WildFly fournis (CORS, parenthèse — originaux isolés dans `cli/original/`, cf. `DECISIONS.md` D-01), `.properties` par environnement, scripts de déploiement, pipeline CI (build/tests/gitleaks/SBOM). Appliqué et validé localement sur WildFly 42. |
| **Sprint v3 — Étape 1 : Erreurs & hygiène des journaux** | Claude (Anthropic) | [à estimer par l'équipe] | Mappers d'exceptions RFC 9457 (`application/problem+json`), `LogSanitizer` anti-CRLF, filtre d'accès *fail-closed*, pages d'erreur Undertow muettes (`web.xml`). **Vérifications sécurité de l'équipe** : 41 tests sur Java 25 ; déploiement WildFly 42 (11 erreurs provoquées, aucune trace/SQL/chemin exposé) ; énumération indistinguable ; **0 secret** dans les logs. Code relu par l'équipe. |

### 🛠️ Exemple de Prompt Clé (Le plus significatif utilisé par l'équipe) :
> *« Voici le mail de l'enseignant et notre cahier des charges Tessera. Aide-nous à structurer le recueil des besoins avec une seule approche SRE justifiée (cas d'abus), des exigences de sécurité précises adaptées à Jakarta EE 11 / WildFly 42 / Java 25 et au métier de la billetterie, classées selon les six types du cours, avec traçabilité vers les tests. Évite les listes génériques et les erreurs de l'ancien document. »*

---

## ✍️ 4. Signatures des membres
En inscrivant votre nom ci-dessous dans le commit de validation, vous signez électroniquement ce document et vous engagez sur l'exactitude des informations fournies.

* **BOUJDARIA Mohamed Fourat** : [Engagé(e) / 11-11-2026]
* **CHEIKH Brahim** : [Engagé(e) / 11-11-2026]
