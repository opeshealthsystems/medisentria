package com.opeshealth.medisentria.workflow;

import com.opeshealth.medisentria.foundation.access.AccessService;
import java.util.Set;

/** The roles a workflow transition may name: only roles the access service knows, so a definition cannot invent authority. */
final class AccessServiceRoles {
    private AccessServiceRoles() {}
    static final Set<String> ROLES = AccessService.ROLES;
}
