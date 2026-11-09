package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.PaymentDetails;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PaymentDetailsRepository extends JpaRepository<PaymentDetails, Integer> {

    void deleteByPayment_IdPayment(Integer idPayment);

    @EntityGraph(attributePaths = {"payment", "currency"})
    List<PaymentDetails> findByPayment_IdPaymentIn(Collection<Integer> idPayments);

    @EntityGraph(attributePaths = {"payment", "currency"})
    List<PaymentDetails> findByGpIdIn(Collection<String> gpIds);

    /** The payment that already uses this GP invoice id, whatever the case of the id. */
    @EntityGraph(attributePaths = {"payment"})
    Optional<PaymentDetails> findFirstByGpIdIgnoreCase(String gpId);
}