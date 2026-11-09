package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.PaymentAttachments;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PaymentAttachmentsRepository extends JpaRepository<PaymentAttachments, Integer> {
    
    void deleteByPayment_IdPayment(Integer idPayment);

    List<PaymentAttachments> findByPayment_IdPaymentOrderByDateAddDesc(Integer idPayment);
}