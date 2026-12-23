package com.queueless.appointment.repository;

import com.queueless.appointment.entity.ServiceOffering;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ServiceOfferingRepository extends JpaRepository<ServiceOffering, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ServiceOffering s WHERE s.id = :id")
    Optional<ServiceOffering> findByIdForUpdate(@Param("id") Long id);

    List<ServiceOffering> findByIsActiveTrue(Sort sort);

    Optional<ServiceOffering> findByIdAndIsActiveTrue(Long id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
