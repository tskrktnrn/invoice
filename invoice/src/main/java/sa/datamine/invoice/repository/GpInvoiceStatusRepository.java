package sa.datamine.invoice.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.GpInvoiceStatus;

public interface GpInvoiceStatusRepository extends JpaRepository<GpInvoiceStatus, Integer> {

    Optional<GpInvoiceStatus> findByCode(String code);

    List<GpInvoiceStatus> findAllByOrderByIdGpInvoiceStatusAsc();
}
