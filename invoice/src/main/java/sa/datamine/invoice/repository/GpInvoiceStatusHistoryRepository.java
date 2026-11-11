package sa.datamine.invoice.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.GpInvoiceStatusHistory;

public interface GpInvoiceStatusHistoryRepository extends JpaRepository<GpInvoiceStatusHistory, Integer> {

    /** History of one GP invoice, newest first, with the status and the author loaded in the same query. */
    @EntityGraph(attributePaths = {"status", "changedBy"})
    Page<GpInvoiceStatusHistory> findByGpInvoice_IdGpInvoiceOrderByDateAddDescIdGpInvoiceStatusHistoryDesc(
            Integer idGpInvoice, Pageable pageable);

    /** One statement for the whole history of the GP invoice. */
    @Modifying(flushAutomatically = true)
    @Query("delete from GpInvoiceStatusHistory h where h.gpInvoice.idGpInvoice = :idGpInvoice")
    void deleteByGpInvoice_IdGpInvoice(@Param("idGpInvoice") Integer idGpInvoice);
}
