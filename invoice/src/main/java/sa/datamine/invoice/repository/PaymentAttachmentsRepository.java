package sa.datamine.invoice.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.PaymentAttachments;

public interface PaymentAttachmentsRepository extends JpaRepository<PaymentAttachments, Integer> {

    void deleteByPayment_IdPayment(Integer idPayment);

    List<PaymentAttachments> findByPayment_IdPaymentOrderByDateAddDesc(Integer idPayment);

    List<PaymentAttachments> findByPayment_IdPaymentInOrderByDateAddDesc(Collection<Integer> idPayments);
}