package sa.datamine.invoice.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;

/** What linking the chosen payments will do, shown for confirmation before anything is saved. */
@Getter
@AllArgsConstructor
public class PaymentLinkPlanDto {

    /** The group as it will be: its payments (the "mother"), its GP invoice links and the status it will have. */
    private final PaymentMatchingDto matching;

    /** Payments without a client that receive the client of the others. */
    private final List<Payment> clientGivenTo;

    /** Groups of linked payments involved: one = the others join it; several = they are merged under a new link. */
    private final List<PaymentGroupDto> existingGroups;

    /** GP invoice links that move to the payment that carries them (the oldest one). */
    private final List<PaymentDetails> movedLinks;

    /** Why linking is refused; null when it can be done. */
    private final String error;

    public boolean isMerging() {
        return existingGroups.size() > 1;
    }
}
