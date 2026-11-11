package sa.datamine.invoice.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import sa.datamine.invoice.entity.GpInvoiceStatus;

@Repository
public interface GpInvoiceStatusRepository extends JpaRepository<GpInvoiceStatus, Integer> {

    Optional<GpInvoiceStatus> findByCode(String code);

    List<GpInvoiceStatus> findAllByOrderByIdGpInvoiceStatusAsc();
}
