package tn.supcom.tessera.api.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import tn.supcom.tessera.api.control.IssuanceService;
import tn.supcom.tessera.api.control.TicketKeys;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * The ticket private key is used by issuance only (issue #3). The scan, the REST
 * resources and everything else may only use the public key, so a bug or a
 * compromise outside issuance cannot sign tickets.
 */
@AnalyzeClasses(packages = "tn.supcom.tessera.api", importOptions = ImportOption.DoNotIncludeTests.class)
public class SigningKeyAccessArchTest {

    @ArchTest
    static final ArchRule only_issuance_uses_the_private_key = noClasses()
            .that().doNotBelongToAnyOf(IssuanceService.class)
            .should().callMethod(TicketKeys.class, "signingKey")
            .because("only issuance may sign tickets; the scan only needs the public key (#3)");
}
