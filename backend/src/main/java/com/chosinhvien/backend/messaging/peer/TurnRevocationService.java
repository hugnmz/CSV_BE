package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.model.OwnerGoneEvent;
import com.chosinhvien.backend.messaging.peer.model.TurnCredentialAbandonedEvent;
import com.chosinhvien.backend.messaging.peer.model.TurnCredentialIssuedEvent;
import com.chosinhvien.backend.messaging.peer.model.TurnRevocationCommand;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.chat.peer.turn-control-enabled", havingValue = "true")
public class TurnRevocationService implements ApplicationRunner {

    private final TurnRevocationStore store;
    private final TurnControlClient client;
    private volatile boolean ready;

    public TurnRevocationService(TurnRevocationStore store, PeerProperties properties) {
        if (!properties.isEnabled()
                || properties.getTurnSharedSecret() == null
                || properties.getTurnSharedSecret().length() < 32) {
            throw new IllegalArgumentException(
                    "TURN control requires peer chat and a shared secret of at least 32 characters"
            );
        }

        this.store = store;
        this.client = new TurnControlClient(properties);
    }

    @Override
    public void run(ApplicationArguments arguments) {
        store.reconcile();
        ready = true;
    }

    @EventListener
    public void issued(TurnCredentialIssuedEvent event) {
        if (!ready) {
            throw PeerCommandException.conflict("TURN_CONTROL_STARTING");
        }

        store.issued(event.credential(), event.expiry());
    }

    @EventListener
    public void abandoned(TurnCredentialAbandonedEvent event) {
        store.revoke(event.credential());
    }

    @EventListener
    public void ownerGone(OwnerGoneEvent event) {
        store.revoke(event.session().id());
    }

    @Scheduled(fixedDelay = 1000, scheduler = "turnControlScheduler")
    public void dispatch() {
        if (!ready) {
            return;
        }

        store.prune();

        for (TurnRevocationCommand command : store.due()) {
            try {
                if (client.revoke(command.credential(), command.until())) {
                    store.acknowledged(command);
                } else {
                    store.retry(command);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception unavailable) {
                store.retry(command);
            }
        }
    }
}
