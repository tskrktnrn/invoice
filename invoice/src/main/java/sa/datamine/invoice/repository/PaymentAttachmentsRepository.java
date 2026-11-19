package sa.datamine.invoice.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.PaymentAttachments;

public interface PaymentAttachmentsRepository extends JpaRepository<PaymentAttachments, Integer> {

    /** One statement for every attachment of the payment (PaymentService.delete deletes their files). */
    @Modifying(flushAutomatically = true)
    @Query("delete from PaymentAttachments a where a.payment.idPayment = :idPayment")
    void deleteByPayment_IdPayment(@Param("idPayment") Integer idPayment);

    List<PaymentAttachments> findByPayment_IdPaymentInOrderByDateAddDesc(Collection<Integer> idPayments);
}