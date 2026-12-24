# Notes de debug — `second_scan_is_denied` → `ScanService.scan()`

Session du 20/12/2026, JDK 25, test lancé seul en mode debug :

```
mvn -pl middleware/api -am test "-Dtest=TicketFlowTest#second_scan_is_denied" "-Dsurefire.failIfNoSpecifiedTests=false" "-Dmaven.surefire.debug"
```

Surefire suspend la JVM du test sur le port 5005 ; débogueur attaché (`jdb`, équivalent
à « Attach » dans VS Code). Points d'arrêt : `ScanService.scan()` et `Ticket.consume()`.
Résultat final : `Tests run: 1, Failures: 0` — le test passe.

## Le test

```java
@Test
void second_scan_is_denied() {                                        // TicketFlowTest:61
    Ticket ticket = freshTicket();                                    // :62
    assertEquals(AdmissionResult.ADMITTED, scan.scan(ticket.id()));   // :63  scan n°1
    assertEquals(AdmissionResult.DENIED,   scan.scan(ticket.id()));   // :64  scan n°2
}
```

> Ligne 26 de `ScanService` = la signature `public AdmissionResult scan(String ticketId)`.
> Un point d'arrêt posé là est un point d'arrêt « d'entrée de méthode » : la JVM s'arrête
> sur la **première instruction exécutable, ligne 27** (`return repository.find(ticketId)`).
> C'est normal de voir le surlignage sur 27 et non 26.

## Pile d'appels — scan n°1 (ligne 63)

Arrêt à l'entrée de `scan()` (cadres JUnit/réflexion omis) :

```
[1] ScanService.scan                  (ScanService.java:27)   ticketId = "zbX1R6TZ2tjWWgvEg8Rvaw"
[2] TicketFlowTest.second_scan_is_denied (TicketFlowTest.java:63)
[3..] java.lang.reflect.Method.invoke → JUnit (MethodInvocation, TimeoutExtension, …) → Surefire
```

Arrêt dans `Ticket.consume()` :

```
[1] Ticket.consume                    (Ticket.java:34)        status = ISSUED
[2] ScanService.lambda$scan$0         (ScanService.java:28)   ← le lambda  t -> t.consume() ? …
[3] ScanService$$Lambda.apply                                 ← classe générée pour le lambda
[4] java.util.Optional.map                                    ← .map(...) appelle le lambda
[5] ScanService.scan                  (ScanService.java:28)
[6] TicketFlowTest.second_scan_is_denied (TicketFlowTest.java:63)
```

`compareAndSet(ISSUED, CONSUMED)` réussit → `true` → **ADMITTED**.

## Pile d'appels — scan n°2 (ligne 64)

Même chemin, seule la ligne du test change (`TicketFlowTest.java:64`), même `ticketId`.

```
[1] Ticket.consume                    (Ticket.java:34)        status = CONSUMED
[2] ScanService.lambda$scan$0         (ScanService.java:28)
[3] ScanService$$Lambda.apply
[4] java.util.Optional.map
[5] ScanService.scan                  (ScanService.java:28)
[6] TicketFlowTest.second_scan_is_denied (TicketFlowTest.java:64)
```

`compareAndSet(ISSUED, CONSUMED)` échoue (l'état n'est plus `ISSUED`) → `false` → **DENIED**.

## Le parcours en une ligne

```
Test :63/:64
  → ScanService.scan(ticketId)                    :27
    → TicketRepository.find(ticketId)             → Optional<Ticket>
    → Optional.map(lambda)                        :28
      → Ticket.consume()                          Ticket:34  CAS ISSUED→CONSUMED
      ← true  → ADMITTED   (1er scan)
      ← false → DENIED     (2e scan, déjà CONSUMED)
    → .orElse(DENIED)                             :29  (billet inconnu → DENIED aussi)
```

## Ce qu'il faut retenir

- La décision « admis / refusé » tient **entièrement** dans `Ticket.consume()` : un
  `AtomicReference.compareAndSet`. Pas de `if (status == ISSUED) status = CONSUMED`
  en deux temps → pas de fenêtre de course (c'est ce que vérifie aussi
  `hundred_concurrent_scans_admit_exactly_once`).
- `TicketRepository.find` n'apparaît pas dans la pile à l'arrêt dans `consume()` : il a
  déjà **retourné** son `Optional` avant que `map` ne s'exécute. Une pile ne montre que
  les appels **en cours**, pas ceux déjà terminés.
- Les cadres `lambda$scan$0` et `$$Lambda.apply` sont normaux : c'est ainsi que Java
  compile un lambda (méthode synthétique + classe générée).
- Billet inconnu → `find` renvoie `Optional.empty()` → `map` n'appelle pas le lambda →
  `orElse(DENIED)`. Même réponse qu'un billet déjà utilisé : pas d'indice pour l'attaquant.
