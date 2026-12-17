package sa.datamine.invoice.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.PaymentHistory;

public interface PaymentHistoryRepository extends JpaRepository<PaymentHistory, Integer> {

    /**
     * Condition on an entry h: it is the latest entry of its payment (newest date, then highest id), so its status
     * is the current status of the payment. Shared by every query on the current status.
     */
    String LATEST = """
            h.idPaymentHistory = (
                select max(same.idPaymentHistory) from PaymentHistory same
                where same.payment = h.payment
                  and same.dateAdd = (select max(latest.dateAdd) from PaymentHistory latest
                                      where latest.payment = h.payment))
            """;

    /** Number of payments of the period per current status. */
    interface StatusCount {
        String getCode();

        long getPayments();
    }

    /** Latest entry of each of the given payments, with its status. */
    @EntityGraph(attributePaths = "paymentStatus")
    @Query("select h from PaymentHistory h where h.payment.idPayment in :idPayments and " + LATEST)
    List<PaymentHistory> findLatestByPaymentIds(@Param("idPayments") Collection<Integer> idPayments);

    /** Latest entry of each payment of the Excel report, with its status. */
    @EntityGraph(attributePaths = "paymentStatus")
    @Query("select h from PaymentHistory h join h.payment s where " + PaymentRepository.GROUP_IN_PERIOD
            + " and " + LATEST)
    List<PaymentHistory> findLatestForReport(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Payments dated in [from, to) per current status (a payment without history has no row: NOT MATCHED). */
    @Query("select h.paymentStatus.code as code, count(h) as payments from PaymentHistory h"
            + " where h.payment.datePayment >= :from and h.payment.datePayment < :to and " + LATEST
            + " group by h.paymentStatus.code")
    List<StatusCount> countCurrentStatuses(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** History of one payment, newest first. */
    @EntityGraph(attributePaths = {"paymentStatus", "user", "paymentDetails"})
    Page<PaymentHistory> findByPayment_IdPaymentOrderByDateAddDescIdPaymentHistoryDesc(
            Integer idPayment, Pageable pageable);

    /** One statement for every entry of the payment (instead of one per entry). */
    @Modifying(flushAutomatically = true)
    @Query("delete from PaymentHistory h where h.payment.idPayment = :idPayment")
    void deleteByPayment_IdPayment(@Param("idPayment") Integer idPayment);

    /**
     * Before GP invoice links are deleted: their history entries are kept (status changes, notes), only their link to
     * the deleted GP invoice link is removed. One statement for all of them.
     */
    @Modifying(flushAutomatically = true)
    @Query("update PaymentHistory h set h.paymentDetails = null"
            + " where h.paymentDetails.idPaymentDetails in :idDetails")
    void detachFromPaymentDetails(@Param("idDetails") Collection<Integer> idDetails);
}
