package org.shopwise.com.repository;

import org.shopwise.com.entity.CustomerOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderRepository  extends JpaRepository<CustomerOrder, Long> {
}
