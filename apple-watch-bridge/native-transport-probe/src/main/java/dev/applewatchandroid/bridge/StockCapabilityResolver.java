package dev.applewatchandroid.bridge;

import java.util.Objects;

/** Independent capability evidence, not a radio transport or authentication result. */
final class StockCapabilityResolver {
    enum Fact { YES, NO, UNKNOWN }
    enum Status { API_UNAVAILABLE, NOT_AUTHORIZED, PEER_INCOMPATIBLE,
        TEST_FAILED, EVIDENCE_REQUIRED, VERIFIED }
    record Evidence(Fact api, Fact authorization, Fact peer, Fact outcome) {
        Evidence {
            Objects.requireNonNull(api);
            Objects.requireNonNull(authorization);
            Objects.requireNonNull(peer);
            Objects.requireNonNull(outcome);
        }
        Status status() {
            if (api == Fact.NO) return Status.API_UNAVAILABLE;
            if (authorization == Fact.NO) return Status.NOT_AUTHORIZED;
            if (peer == Fact.NO) return Status.PEER_INCOMPATIBLE;
            if (outcome == Fact.NO) return Status.TEST_FAILED;
            if (api == Fact.YES && authorization == Fact.YES &&
                    peer == Fact.YES && outcome == Fact.YES) return Status.VERIFIED;
            return Status.EVIDENCE_REQUIRED;
        }
    }
    private StockCapabilityResolver() {}
}
