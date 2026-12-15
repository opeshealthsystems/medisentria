package com.opeshealth.medisentria;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Transaction-local scope, never session-global; reject changing the scope of a joined transaction. */
public final class DatabaseScope {
    private DatabaseScope() {}
    public static void bind(JdbcTemplate db, Scope scope) {
        if (!TransactionSynchronizationManager.isActualTransactionActive() || scope == null
                || !valid(scope.tenantId()) || !valid(scope.facilityId()) || !Scope.validActor(scope.actor())) {
            throw new AccessDeniedException("Active scoped transaction required");
        }
        // An active transaction on another DataSource must not authorize this JDBC connection.
        // Synchronization alone may bind an auto-commit connection to the thread.
        var dataSource=db.getDataSource();
        if (dataSource==null || !TransactionSynchronizationManager.hasResource(dataSource)
                || !Boolean.TRUE.equals(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>)
                    connection -> !connection.getAutoCommit()))) {
            throw new AccessDeniedException("Active scoped JDBC transaction required");
        }
        String tenant=scope.tenantId().toString(), facility=scope.facilityId().toString();
        String oldTenant=db.queryForObject("select nullif(current_setting('medisentria.tenant_id',true),'')",String.class);
        String oldFacility=db.queryForObject("select nullif(current_setting('medisentria.facility_id',true),'')",String.class);
        String oldActor=db.queryForObject("select nullif(current_setting('medisentria.actor',true),'')",String.class);
        boolean unbound=oldTenant==null && oldFacility==null && oldActor==null;
        boolean sameScope=tenant.equals(oldTenant) && facility.equals(oldFacility) && scope.actor().equals(oldActor);
        if (!unbound && !sameScope) {
            throw new AccessDeniedException("Transaction scope cannot change");
        }
        db.queryForObject("select set_config('medisentria.tenant_id',?,true)",String.class,tenant);
        db.queryForObject("select set_config('medisentria.facility_id',?,true)",String.class,facility);
        db.queryForObject("select set_config('medisentria.actor',?,true)",String.class,scope.actor());
    }
    private static boolean valid(UUID id) { return id!=null && !id.equals(new UUID(0,0)); }
}
