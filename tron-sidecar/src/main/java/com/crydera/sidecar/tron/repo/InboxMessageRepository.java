package com.crydera.sidecar.tron.repo;

import com.crydera.sidecar.tron.domain.InboxMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface InboxMessageRepository extends JpaRepository<InboxMessage, UUID> {
    Optional<InboxMessage> findByCommandId(UUID commandId);
    boolean existsByCommandId(UUID commandId);
}
