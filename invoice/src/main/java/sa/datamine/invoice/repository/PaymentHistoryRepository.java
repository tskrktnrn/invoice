package sa.datamine.invoice.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.PaymentHistory;

public interface PaymentHistoryRepository extends JpaRepository<PaymentHistory, Integer> {

    void deleteByPayment_IdPayment(Integer idPayment);

    void deleteByPaymentDetails_IdPaymentDetails(Integer idPaymentDetails);

    /** Latest history entry = current status of the payment. */
    @EntityGraph(attributePaths = "paymentStatus")
    Optional<PaymentHistory> findFirstByPayment_IdPaymentOrderByDateAddDescIdPaymentHistoryDesc(
            Integer idPayment);

    /** Latest history entry (same order as above: newest date, then highest id) of each of the given payments. */
    @EntityGraph(attributePaths = "paymentStatus")
    @Query("""
            select h from PaymentHistory h
            where h.payment.idPayment in :idPayments
              and h.idPaymentHistory = (
                select max(same.idPaymentHistory) from PaymentHistory same
                where same.payment = h.payment
                  and same.dateAdd = (select max(latest.dateAdd) from PaymentHistory latest
                                      where latest.payment = h.payment))
            """)
    List<PaymentHistory> findLatestByPaymentIds(@Param("idPayments") Collection<Integer> idPayments);

    /** History of one payment, newest first. */
    @EntityGraph(attributePaths = {"paymentStatus", "user", "paymentDetails"})
    Page<PaymentHistory> findByPayment_IdPaymentOrderByDateAddDescIdPaymentHistoryDesc(
            Integer idPayment, Pageable pageable);
}
