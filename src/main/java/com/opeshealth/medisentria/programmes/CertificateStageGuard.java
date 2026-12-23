package com.opeshealth.medisentria.programmes;

import java.util.List;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** One key, one stage: start-up is refused when the configured key has already signed certificates of the other stage in this database. The database refuses it too (cert_key_stage). */
@Component
@DependsOn("runtimeDatabaseGuard")
class CertificateStageGuard implements InitializingBean {
    private final JdbcTemplate db;
    private final CertificateSigner signer;
    CertificateStageGuard(JdbcTemplate db, CertificateSigner signer) { this.db = db; this.signer = signer; }

    @Override public void afterPropertiesSet() {
        if (!signer.configured()) return;
        List<String> used = db.queryForList("select stage from cert_key_stage where key_id=?", String.class, signer.keyId());
        if (!used.isEmpty() && !used.getFirst().equals(signer.stage().name()))
            throw new IllegalStateException(signer.live() ? "This key has already signed test certificates. Live vaccination certificates need a key of their own" : "This key has already signed live certificates, so it cannot sign tests");
    }
}
