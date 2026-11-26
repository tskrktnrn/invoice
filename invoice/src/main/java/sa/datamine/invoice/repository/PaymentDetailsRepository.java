package sa.datamine.invoice.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.PaymentDetails;

public interface PaymentDetailsRepository extends JpaRepository<PaymentDetails, Integer> {

    /** One statement for every GP invoice link of the payment (instead of one per link). */
    @Modifying(flushAutomatically = true)
    @Query("delete from PaymentDetails d where d.payment.idPayment = :idPayment")
    void deleteByPayment_IdPayment(@Param("idPayment") Integer idPayment);

    /** GP invoices linked to the payments dated in [from, to) (one link per GP invoice). */
    @Query("select count(d) from PaymentDetails d where d.payment.datePayment >= :from and d.payment.datePayment < :to")
    long countInPeriod(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /**
     * Total of the GP invoices linked to the payments dated in [from, to) that have an invoice amount, per invoice
     * currency of the payment (a GP invoice in another currency is added as it is: no exchange rate yet).
     */
    @Query("select s.invoiceCurrency.code as code, sum(d.gpInvoice.amount) as amount from PaymentDetails d"
            + " join d.payment s where s.invoiceAmount is not null and" + PaymentRepository.IN_PERIOD
            + "group by s.invoiceCurrency.code")
    List<PaymentRepository.CurrencyAmount> sumAllocatedByCurrency(@Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /** GP invoice links of the payments of the Excel report, in the order they were made. */
    @Query("select d from PaymentDetails d join fetch d.gpInvoice g join fetch g.currency join fetch g.status join d.payment s where "
            + PaymentRepository.GROUP_IN_PERIOD + " order by d.idPaymentDetails")
    List<PaymentDetails> findForReport(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @EntityGraph(attributePaths = {"payment", "gpInvoice", "gpInvoice.currency", "gpInvoice.status"})
    List<PaymentDetails> findByPayment_IdPaymentIn(Collection<Integer> idPayments);

    /** The link (and its payment) of a GP invoice, if it is assigned: a GP invoice belongs to one payment. */
    @EntityGraph(attributePaths = {"payment", "payment.client"})
    Optional<PaymentDetails> findFirstByGpInvoice_IdGpInvoice(Integer idGpInvoice);

    /** The links of several GP invoices (one page of the GP invoice list), with their payment. */
    @EntityGraph(attributePaths = {"payment", "payment.client"})
    List<PaymentDetails> findByGpInvoice_IdGpInvoiceIn(Collection<Integer> idGpInvoices);

    /** The amounts of the GP invoices linked to the payments of each client, per GP currency, whatever their date. */
    @Query("select c.idClient as idClient, cur.code as code, sum(g.amount) as amount from PaymentDetails d"
            + " join d.payment s join s.client c join d.gpInvoice g join g.currency cur"
            + " where c.idClient in :clientIds group by c.idClient, cur.code")
    List<PaymentRepository.ClientCurrencyTotal> sumGpByClient(
            @Param("clientIds") Collection<Integer> clientIds);
}
