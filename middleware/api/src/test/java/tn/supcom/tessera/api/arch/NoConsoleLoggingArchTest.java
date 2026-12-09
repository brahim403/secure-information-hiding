package tn.supcom.tessera.api.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Tag;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Log hygiene enforced at build time (SEC-AU-02): production code must not write
 * to the console or print stack traces. Diagnostics go through a logger with
 * sanitised, parameterised values only. (Test benches may still use the console.)
 */
@Tag("SEC-AU-02")
@AnalyzeClasses(packages = "tn.supcom.tessera", importOptions = ImportOption.DoNotIncludeTests.class)
public class NoConsoleLoggingArchTest {

    @ArchTest
    static final ArchRule no_console_output = noClasses()
            .should().accessField(System.class, "out")
            .orShould().accessField(System.class, "err")
            .because("logging must be parameterised, never written to the console (SEC-AU-02)");

    @ArchTest
    static final ArchRule no_printStackTrace = noClasses()
            .should().callMethod(Throwable.class, "printStackTrace")
            .because("stack traces must never be printed (SEC-AU-02)");
}
