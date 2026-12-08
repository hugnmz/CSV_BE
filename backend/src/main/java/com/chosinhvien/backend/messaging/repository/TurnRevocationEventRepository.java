package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.TurnRevocationEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.*;

public interface TurnRevocationEventRepository extends Repository<TurnRevocationEvent, UUID> {
    @Modifying @Query(value = """
            INSERT INTO turn_revocation_outbox(credential_id,deny_until)
              SELECT credential_id,greatest(expires_at,now())+interval '600 seconds'
              FROM turn_credential_leases WHERE credential_id=:credential
            ON CONFLICT(credential_id) DO UPDATE SET deny_until=greatest(turn_revocation_outbox.deny_until,excluded.deny_until),next_attempt_at=now()
            """, nativeQuery = true)
    void enqueue(@Param("credential") UUID credential);
    @Modifying @Query(value = """
            INSERT INTO turn_revocation_outbox(credential_id,deny_until)
              SELECT credential_id,greatest(expires_at,now())+interval '600 seconds' FROM turn_credential_leases
              WHERE expires_at+interval '600 seconds'>now()
            ON CONFLICT(credential_id) DO UPDATE SET deny_until=greatest(turn_revocation_outbox.deny_until,excluded.deny_until),next_attempt_at=now()
            """, nativeQuery = true)
    void enqueuePreviousLeases();
    @Query("select e from TurnRevocationEvent e where e.nextAttemptAt<=CURRENT_TIMESTAMP order by e.nextAttemptAt")
    List<TurnRevocationEvent> findDue(Pageable page);
    @Modifying @Query("delete from TurnRevocationEvent e where e.credentialId=:credential and e.denyUntil<=:until")
    int deleteAcknowledged(@Param("credential") UUID credential, @Param("until") Instant until);
    @Modifying @Query(value = "UPDATE turn_revocation_outbox SET attempts=least(attempts+1,1000000),next_attempt_at=:retryAt WHERE credential_id=:credential", nativeQuery = true)
    void retry(@Param("credential") UUID credential, @Param("retryAt") Instant retryAt);
    @Modifying @Query("delete from TurnRevocationEvent e where e.denyUntil<=CURRENT_TIMESTAMP")
    void prune();
}
