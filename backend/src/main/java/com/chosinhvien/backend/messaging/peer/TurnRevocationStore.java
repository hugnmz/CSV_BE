package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.peer.model.TurnRevocationCommand;
import com.chosinhvien.backend.messaging.repository.TurnCredentialLeaseRepository;
import com.chosinhvien.backend.messaging.repository.TurnRevocationEventRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.peer.turn-control-enabled", havingValue = "true")
public class TurnRevocationStore {

    private final TurnCredentialLeaseRepository leases;
    private final TurnRevocationEventRepository events;

    @Transactional(timeout = 10)
    public void issued(UUID credential, Instant expiry) {
        leases.record(credential, expiry);
    }

    @Transactional(timeout = 10, propagation = Propagation.REQUIRES_NEW)
    public void revoke(UUID credential) {
        events.enqueue(credential);
    }

    @Transactional(timeout = 10)
    public void reconcile() {
        events.enqueuePreviousLeases();
    }

    @Transactional(readOnly = true)
    public List<TurnRevocationCommand> due() {
        return events.findDue(PageRequest.of(0, 8)).stream()
                .map(event -> new TurnRevocationCommand(
                        event.getCredentialId(),
                        event.getDenyUntil(),
                        event.getAttempts()
                ))
                .toList();
    }

    @Transactional(timeout = 10)
    public void acknowledged(TurnRevocationCommand command) {
        if (events.deleteAcknowledged(command.credential(), command.until()) > 0) {
            leases.deleteAcknowledged(command.credential(), command.until());
        }
    }

    @Transactional(timeout = 10)
    public void retry(TurnRevocationCommand command) {
        long delay = Math.min(60, 1L << Math.min(command.attempts(), 6));
        events.retry(command.credential(), Instant.now().plusSeconds(delay));
    }

    @Transactional(timeout = 10)
    public void prune() {
        events.prune();
        leases.prune();
    }
}
