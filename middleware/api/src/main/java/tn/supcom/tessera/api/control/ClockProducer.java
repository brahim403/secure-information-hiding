package tn.supcom.tessera.api.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import java.time.Clock;

/**
 * Supplies the clock used for time-slot checks: the real UTC clock in
 * production. Tests pass a fixed clock instead, so no code calls
 * {@code Instant.now()} directly.
 */
@ApplicationScoped
public class ClockProducer {

    @Produces
    Clock clock() {
        return Clock.systemUTC();
    }
}
