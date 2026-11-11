package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.entity.PaymentStatus;

/**
 * Matching group: a payment alone, or the payments linked together, with the GP invoice links they carry.
 * Opening any payment of the group shows the same group, and the status is shared by all of them.
 */
@Getter
@AllArgsConstructor
public class PaymentMatchingDto {

    private final List<Payment> payments;

    private final List<PaymentDetails> details;

    /** One amount per GP invoice (by GP ID), in the order of the links. */
    private final Map<String, BigDecimal> gpAmounts;

    /** Sum of the invoice amounts of the payments; null while one of them has no invoice amount yet. */
    private final BigDecimal invoiceTotal;

    private final BigDecimal gpTotal;

    private final PaymentStatus status;

    /** The payments as a group: first date, client, totals, and the payment that carries the GP invoice links. */
    public PaymentGroupDto getGroup() {
        return new PaymentGroupDto(payments.get(0).getIdLink(), payments);
    }

    public Set<Integer> getPaymentIds() {
        return payments.stream()
                .map(Payment::getIdPayment)
                .collect(Collectors.toSet());
    }

    /** Code of the currency of the GP invoices when they all use the same one; "Mixed" otherwise. */
    public String getGpCurrency() {
        List<String> codes = details.stream().map(detail -> detail.getCurrency().getCode()).distinct().toList();
        return codes.size() == 1 ? codes.get(0) : "Mixed";
    }

    public boolean hasDetails() {
        return !details.isEmpty();
    }

    /** No invoice amount yet: GP invoices can be linked, but the matching waits (the status stays NOT MATCHED). */
    public boolean isInvoiceAmountMissing() {
        return invoiceTotal == null;
    }

    /** Invoice amount not yet covered by GP invoices (PARTIAL). */
    public BigDecimal getUnallocated() {
        return invoiceTotal.subtract(gpTotal).max(BigDecimal.ZERO);
    }

    /** GP amount above the invoice amount (the payment is NOT RESOLVED). */
    public BigDecimal getExcess() {
        return gpTotal.subtract(invoiceTotal).max(BigDecimal.ZERO);
    }

    public boolean canAddGp() {
        return isInvoiceAmountMissing() || gpTotal.compareTo(invoiceTotal) < 0;
    }

    /** GP total above the invoice amount: NOT RESOLVED, only update and delete of GP invoices are possible. */
    public boolean isOverAllocated() {
        return !isInvoiceAmountMissing() && gpTotal.compareTo(invoiceTotal) > 0;
    }

    /** Number of colours available; GP invoices beyond it share the neutral "other" colour. */
    private static final int PALETTE_SIZE = 8;

    /**
     * CSS class of the colour of a GP invoice: its position in creation order, so the colour follows the invoice
     * and adding another GP invoice never repaints the existing ones.
     */
    public String colorClass(String gpId) {
        int index = new ArrayList<>(gpAmounts.keySet()).indexOf(gpId);
        return index >= 0 && index < PALETTE_SIZE ? "gp-c" + index : "gp-other";
    }
}
