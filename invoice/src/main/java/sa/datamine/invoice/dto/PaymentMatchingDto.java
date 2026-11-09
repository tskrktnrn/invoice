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
 * Matching group: every payment and GP invoice connected through payment_details.
 * Opening any payment of the group shows the same group, and the status is shared by all of them.
 */
@Getter
@AllArgsConstructor
public class PaymentMatchingDto {

    private final List<Payment> payments;

    private final List<PaymentDetails> details;

    /** One amount per distinct GP id: a GP invoice is counted once even when linked to several payments. */
    private final Map<String, BigDecimal> gpAmounts;

    private final BigDecimal receivedTotal;

    private final BigDecimal gpTotal;

    private final PaymentStatus status;

    public Set<Integer> getPaymentIds() {
        return payments.stream()
                .map(Payment::getIdPayment)
                .collect(Collectors.toSet());
    }

    public boolean contains(Integer idPayment) {
        return getPaymentIds().contains(idPayment);
    }

    public boolean hasDetails() {
        return !details.isEmpty();
    }

    /** Received amount not yet covered by GP invoices (PARTIAL). */
    public BigDecimal getUnallocated() {
        return receivedTotal.subtract(gpTotal).max(BigDecimal.ZERO);
    }

    /** GP amount above the received amount (the payment is NOT RESOLVED). */
    public BigDecimal getExcess() {
        return gpTotal.subtract(receivedTotal).max(BigDecimal.ZERO);
    }

    public boolean canAddGp() {
        return gpTotal.compareTo(receivedTotal) < 0;
    }

    /** GP total above the received amount: NOT RESOLVED, only update and delete of GP invoices are possible. */
    public boolean isOverAllocated() {
        return gpTotal.compareTo(receivedTotal) > 0;
    }

    /** Number of categorical colours available; GP invoices beyond it share the neutral "other" colour. */
    public static final int PALETTE_SIZE = 8;

    /**
     * Colour slot of a GP invoice: its position in creation order, so the colour follows the invoice
     * and adding another GP invoice never repaints the existing ones. -1 means "other".
     */
    public int colorSlot(String gpId) {
        int index = new ArrayList<>(gpAmounts.keySet()).indexOf(gpId);
        return index >= 0 && index < PALETTE_SIZE ? index : -1;
    }

    public String colorClass(String gpId) {
        int slot = colorSlot(gpId);
        return slot < 0 ? "gp-other" : "gp-c" + slot;
    }
}
