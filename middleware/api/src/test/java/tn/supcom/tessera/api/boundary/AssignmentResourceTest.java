package tn.supcom.tessera.api.boundary;

import jakarta.annotation.security.RolesAllowed;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Assignment management is ADMIN-only until events have an owner (issue #3).
 * Otherwise any organizer could remove another organizer's agents and block the
 * entrance. The annotations are read by reflection because AccessControlFilter
 * enforces exactly what they declare.
 */
class AssignmentResourceTest {

    @Test
    void assign_is_admin_only() throws NoSuchMethodException {
        assertAdminOnly(AssignmentResource.class.getMethod("assign", String.class, AssignmentRequest.class));
    }

    @Test
    void unassign_is_admin_only() throws NoSuchMethodException {
        assertAdminOnly(AssignmentResource.class.getMethod("unassign", String.class));
    }

    private static void assertAdminOnly(Method method) {
        RolesAllowed policy = method.getAnnotation(RolesAllowed.class);
        assertNotNull(policy, method.getName() + " must declare @RolesAllowed");
        assertArrayEquals(new String[]{"ADMIN"}, policy.value(),
                method.getName() + " must be restricted to ADMIN only");
    }
}
