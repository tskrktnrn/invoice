package sa.datamine.invoice.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.GpInvoice;

public interface GpInvoiceRepository extends JpaRepository<GpInvoice, Integer> {

    /**
     * Filter of the GP invoice list: reference (GP ID) contains the pattern, and status
     * (each null = not filtered). The pattern comes from PageSupport.containsPattern.
     */
    String SEARCH_FILTER = """
            where (:referencePattern is null or lower(g.reference) like :referencePattern escape '!')
              and (:statusId is null or g.status.idGpInvoiceStatus = :statusId)
              and (:used is null
                   or (:used = true and exists (select d from PaymentDetails d where d.gpInvoice = g))
                   or (:used = false and not exists (select d from PaymentDetails d where d.gpInvoice = g)))
            """;

    /** One page of the GP invoices that match the search, newest first. */
    @EntityGraph(attributePaths = {"currency", "status"})
    @Query(value = "select g from GpInvoice g " + SEARCH_FILTER + " order by g.dateAdd desc, g.idGpInvoice desc",
           countQuery = "select count(g) from GpInvoice g " + SEARCH_FILTER)
    Page<GpInvoice> search(
            @Param("referencePattern") String referencePattern,
            @Param("statusId") Integer statusId,
            @Param("used") Boolean used,
            Pageable pageable);

    /** Every GP invoice not linked to any payment, whatever its date, newest first: the Excel report. */
    @EntityGraph(attributePaths = {"currency", "status"})
    @Query("select g from GpInvoice g where not exists (select d from PaymentDetails d where d.gpInvoice = g)"
            + " order by g.dateAdd desc, g.idGpInvoice desc")
    List<GpInvoice> findNotLinked();

    @EntityGraph(attributePaths = {"currency", "status"})
    Optional<GpInvoice> findWithReferencesByIdGpInvoice(Integer idGpInvoice);

    /** The GP invoice with this reference, whatever its case. */
    Optional<GpInvoice> findFirstByReferenceIgnoreCase(String reference);

    /** Every GP ID in lower case: the import skips a credit whose GP ID already exists. */
    @Query("select lower(g.reference) from GpInvoice g")
    List<String> findAllReferencesLowerCase();

    /** Every GP invoice, for the list of the payment view. */
    @EntityGraph(attributePaths = "currency")
    List<GpInvoice> findAllByOrderByReferenceAsc();
}
