package sa.datamine.invoice.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import sa.datamine.invoice.entity.PaymentHistory;

@Repository
public interface PaymentHistoryRepository extends JpaRepository<PaymentHistory, Integer> {

    void deleteByPayment_IdPayment(Integer idPayment);

    void deleteByPaymentDetails_IdPaymentDetails(Integer idPaymentDetails);

    /** Latest history entry = current status of the payment. */
    @EntityGraph(attributePaths = {"paymentStatus", "user"})
    Optional<PaymentHistory> findFirstByPayment_IdPaymentOrderByDateAddDescIdPaymentHistoryDesc(
            Integer idPayment);

    /** History of one payment, newest first. */
    @EntityGraph(attributePaths = {"paymentStatus", "user", "paymentDetails"})
    Page<PaymentHistory> findByPayment_IdPaymentOrderByDateAddDescIdPaymentHistoryDesc(
            Integer idPayment, Pageable pageable);
}
