package org.shopwise.com.repository;

import org.shopwise.com.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxRepository  extends JpaRepository<OutboxEvent, String> {
}
