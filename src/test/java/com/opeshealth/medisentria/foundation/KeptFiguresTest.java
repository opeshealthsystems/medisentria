package com.opeshealth.medisentria.foundation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.medisentria.Scope;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class KeptFiguresTest {
    private static Principal of(UUID tenant) { return new Principal(new Scope(tenant, UUID.randomUUID(), "someone"), "j", Instant.now(), Instant.now(), Set.of(), "d"); }
    private final Principal one = of(UUID.randomUUID()), two = of(UUID.randomUUID());
    private final AtomicInteger counted = new AtomicInteger();

    @AfterEach void live() { KeptFigures.use("0"); }

    @Test void countsEveryTimeUnlessAskedToKeep() {
        KeptFigures.use("0");
        assertThat(KeptFigures.read(one, "a", counted::incrementAndGet)).isEqualTo(1);
        assertThat(KeptFigures.read(one, "a", counted::incrementAndGet)).isEqualTo(2);
    }
    @Test void keepsATotalForItsOrganisationAndQuestionOnly() {
        KeptFigures.use("600");
        var first = KeptFigures.at(one, "a", counted::incrementAndGet);
        assertThat(KeptFigures.at(one, "a", counted::incrementAndGet)).isEqualTo(first);
        assertThat(KeptFigures.read(one, "b", counted::incrementAndGet)).isEqualTo(2);
        assertThat(KeptFigures.read(two, "a", counted::incrementAndGet)).isEqualTo(3);
    }
    @Test void aFailedCountIsNotKept() {
        KeptFigures.use("600");
        assertThatThrownBy(() -> KeptFigures.read(one, "a", () -> { throw new IllegalStateException("no"); })).hasMessage("no");
        assertThat(KeptFigures.read(one, "a", counted::incrementAndGet)).isEqualTo(1);
    }
    @Test void anUnusableSettingStopsTheStart() {
        for (String bad : new String[] { "-1", "soon", "86401", "" }) assertThatThrownBy(() -> KeptFigures.use(bad)).hasMessageContaining("MEDISENTRIA_FIGURES_KEEP_SECONDS");
    }
}
