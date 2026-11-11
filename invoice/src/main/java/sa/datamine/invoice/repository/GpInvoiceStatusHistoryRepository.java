package sa.datamine.invoice.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.GpInvoiceStatusHistory;

public interface GpInvoiceStatusHistoryRepository extends JpaRepository<GpInvoiceStatusHistory, Integer> {

    /** History of one GP invoice, newest first, with the status and the author loaded in the same query. */
    @EntityGraph(attributePaths = {"status", "changedBy"})
    Page<GpInvoiceStatusHistory> findByGpInvoice_IdGpInvoiceOrderByDateAddDescIdGpInvoiceStatusHistoryDesc(
            Integer idGpInvoice, Pageable pageable);

    void deleteByGpInvoice_IdGpInvoice(Integer idGpInvoice);
}
