package sa.datamine.invoice.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.PaymentStatus;

public interface PaymentStatusRepository extends JpaRepository<PaymentStatus, Integer> {

    Optional<PaymentStatus> findByCode(String code);
}