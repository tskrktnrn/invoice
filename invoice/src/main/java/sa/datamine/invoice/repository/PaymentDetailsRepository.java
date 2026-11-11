package sa.datamine.invoice.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.PaymentDetails;

public interface PaymentDetailsRepository extends JpaRepository<PaymentDetails, Integer> {

    void deleteByPayment_IdPayment(Integer idPayment);

    @EntityGraph(attributePaths = {"payment", "gpInvoice", "gpInvoice.currency", "gpInvoice.status"})
    List<PaymentDetails> findByPayment_IdPaymentIn(Collection<Integer> idPayments);

    @EntityGraph(attributePaths = {"payment", "gpInvoice", "gpInvoice.currency", "gpInvoice.status"})
    List<PaymentDetails> findByGpInvoice_ReferenceIn(Collection<String> references);

    /** The link (and its payment) of a GP invoice, if it is assigned: a GP invoice belongs to one payment. */
    @EntityGraph(attributePaths = {"payment", "payment.client"})
    Optional<PaymentDetails> findFirstByGpInvoice_IdGpInvoice(Integer idGpInvoice);

    /** The links of several GP invoices (one page of the GP invoice list), with their payment. */
    @EntityGraph(attributePaths = {"payment", "payment.client"})
    List<PaymentDetails> findByGpInvoice_IdGpInvoiceIn(Collection<Integer> idGpInvoices);
}