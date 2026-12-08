package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.TurnCredentialLease;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.UUID;

public interface TurnCredentialLeaseRepository extends Repository<TurnCredentialLease, UUID> {
    @Modifying @Query(value = """
            INSERT INTO turn_credential_leases(credential_id,expires_at) VALUES (:credential,:expiry)
            ON CONFLICT(credential_id) DO UPDATE SET expires_at=greatest(turn_credential_leases.expires_at,excluded.expires_at)
            """, nativeQuery = true)
    void record(@Param("credential") UUID credential, @Param("expiry") Instant expiry);
    @Modifying @Query(value = "DELETE FROM turn_credential_leases WHERE credential_id=:credential AND expires_at+interval '600 seconds'<=:until", nativeQuery = true)
    void deleteAcknowledged(@Param("credential") UUID credential, @Param("until") Instant until);
    @Modifying @Query(value = "DELETE FROM turn_credential_leases WHERE expires_at+interval '600 seconds'<=now()", nativeQuery = true)
    void prune();
}
