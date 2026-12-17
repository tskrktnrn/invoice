package sa.datamine.invoice.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentGroupDto;
import sa.datamine.invoice.dto.PaymentLinkPlanDto;
import sa.datamine.invoice.dto.PaymentMatchingDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;

/**
 * Links payments together (same id_link) and unlinks them.
 * <ul>
 *   <li>Linking needs two rows at least (a payment alone, or a group of linked payments). None linked yet: a new
 *       link id (dbo.seq_id_link). One group among them: the others join it. Several groups: they are merged
 *       under a new link id.</li>
 *   <li>Linked payments have one client, or clients linked together (see ClientLinkService). A payment without
 *       client receives the client of the others when they have one only; with several clients it is refused (the
 *       client is chosen first). Clients that are not linked together are refused.</li>
 *   <li>The GP invoice links of a group are carried by its oldest payment (smallest id): the others' move to it.</li>
 *   <li>Unlinking one payment of three or more: it keeps no GP invoice link (it becomes NOT MATCHED); when it carried
 *       the links, they move to the oldest payment still linked. In a group of two, or "unlink all": the group is
 *       dissolved and its GP invoice links are removed (every payment becomes NOT MATCHED).</li>
 * </ul>
 * Every payment concerned gets a history entry with the status of its group.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentLinkService {

    private final PaymentRepository paymentRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentHistoryRepository historyRepository;
    private final PaymentMatchingService matchingService;

    /** What linking the chosen payments will do; nothing is saved. */
    @Transactional(readOnly = true)
    public PaymentLinkPlanDto plan(Collection<Integer> ids) {
        // A chosen payment brings the payments already linked with it.
        Map<Integer, PaymentGroupDto> existingGroups = new TreeMap<>();
        Map<Integer, Payment> involved = new TreeMap<>();
        long rows = 0;
        for (Payment payment : paymentRepository.findAllById(ids)) {
            if (payment.getIdLink() == null) {
                involved.put(payment.getIdPayment(), payment);
                rows++;
            } else if (!existingGroups.containsKey(payment.getIdLink())) {
                List<Payment> members = paymentRepository.findByIdLinkOrderByDatePaymentAscIdPaymentAsc(payment.getIdLink());
                existingGroups.put(payment.getIdLink(), new PaymentGroupDto(payment.getIdLink(), members));
                members.forEach(member -> involved.put(member.getIdPayment(), member));
                rows++;
            }
        }
        String atLeastTwo = "These payments cannot be linked: choose at least two payments "
                + "(a group of linked payments counts as one).";
        if (involved.isEmpty()) {
            return new PaymentLinkPlanDto(null, List.of(), List.of(), List.of(), atLeastTwo);
        }
        List<Payment> payments = involved.values().stream()
                .sorted(Comparator.comparing(Payment::getDatePayment).thenComparing(Payment::getIdPayment))
                .toList();
        List<PaymentDetails> details = detailsRepository.findByPayment_IdPaymentIn(involved.keySet()).stream()
                .sorted(Comparator.comparing(PaymentDetails::getDateAdd).thenComparing(PaymentDetails::getIdPaymentDetails))
                .toList();

        PaymentGroupDto chosen = new PaymentGroupDto(null, payments);
        List<Client> clients = chosen.getClients();
        String error = null;
        if (rows < 2) {
            error = atLeastTwo;
        } else if (!chosen.isClientsCompatible()) {
            error = "These payments cannot be linked: they belong to different clients that are not linked together ("
                    + chosen.getClientNames() + "). Choose payments of one client, or link the clients first.";
        } else if (clients.size() > 1 && payments.stream().anyMatch(payment -> payment.getClient() == null)) {
            error = "These payments cannot be linked: some have no client while the others belong to several clients ("
                    + chosen.getClientNames() + "). Choose a client for them first.";
        }

        PaymentMatchingDto matching = matchingService.summarize(payments, details);
        Integer carrierId = matching.getGroup().getCarrier().getIdPayment();
        return new PaymentLinkPlanDto(
                matching,
                clients.isEmpty() ? List.of() : payments.stream().filter(payment -> payment.getClient() == null).toList(),
                List.copyOf(existingGroups.values()),
                details.stream().filter(detail -> !detail.getPayment().getIdPayment().equals(carrierId)).toList(),
                error);
    }

    /** Links the chosen payments (see the rules of the class) and returns the group they make. */
    public PaymentGroupDto link(Collection<Integer> ids, Integer userId) {
        PaymentLinkPlanDto plan = plan(ids);
        if (plan.getError() != null) {
            throw new BusinessException(plan.getError());
        }
        PaymentGroupDto group = plan.getMatching().getGroup();
        Integer idLink = plan.getExistingGroups().size() == 1
                ? plan.getExistingGroups().get(0).getIdLink()
                : paymentRepository.nextLinkId();
        group.getPayments().forEach(payment -> payment.setIdLink(idLink));
        plan.getClientGivenTo().forEach(payment -> payment.setClient(group.getClient()));
        Payment carrier = group.getCarrier();
        plan.getMovedLinks().forEach(detail -> detail.setPayment(carrier));

        matchingService.writeHistory(ids(group.getPayments()), "Linked: " + group.getLabels(), userId);
        return new PaymentGroupDto(idLink, group.getPayments());
    }

    /**
     * Unlinks one payment: it keeps no GP invoice link. When it carried the links of the group, they move to the
     * oldest payment still linked. In a group of two, the group is dissolved.
     */
    public PaymentGroupDto unlink(Integer idPayment, Integer userId) {
        PaymentMatchingDto group = linkedGroup(idPayment);
        if (group.getPayments().size() == 2) {
            dissolve(group, userId);
            return group.getGroup();
        }
        Payment payment = group.getPayments().stream()
                .filter(member -> member.getIdPayment().equals(idPayment)).findFirst().orElseThrow();
        List<Payment> others = group.getPayments().stream().filter(member -> member != payment).toList();
        Payment carrier = new PaymentGroupDto(payment.getIdLink(), others).getCarrier();
        payment.setIdLink(null);
        group.getDetails().stream()
                .filter(detail -> detail.getPayment().getIdPayment().equals(idPayment))
                .forEach(detail -> detail.setPayment(carrier));

        matchingService.writeHistory(List.of(idPayment), "Unlinked from: "
                + new PaymentGroupDto(null, others).getLabels(), userId);
        matchingService.writeHistory(ids(others), "Payment " + payment.getLabel() + " unlinked", userId);
        return group.getGroup();
    }

    /** Dissolves the group of the payment: every payment is unlinked and the GP invoice links are removed. */
    public PaymentGroupDto unlinkAll(Integer idPayment, Integer userId) {
        PaymentMatchingDto group = linkedGroup(idPayment);
        dissolve(group, userId);
        return group.getGroup();
    }

    private PaymentMatchingDto linkedGroup(Integer idPayment) {
        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        if (!group.getGroup().isLinked()) {
            throw new BusinessException("This payment cannot be unlinked: it is not linked to other payments.");
        }
        return group;
    }

    private void dissolve(PaymentMatchingDto group, Integer userId) {
        String note = group.getGpAmounts().isEmpty() ? "Unlinked: the group is dissolved"
                : "Unlinked: GP invoices " + String.join(", ", group.getGpAmounts().keySet()) + " are no longer linked";
        if (!group.getDetails().isEmpty()) {
            historyRepository.detachFromPaymentDetails(
                    group.getDetails().stream().map(PaymentDetails::getIdPaymentDetails).toList());
            detailsRepository.deleteAll(group.getDetails());
        }
        group.getPayments().forEach(payment -> payment.setIdLink(null));
        matchingService.writeHistory(group.getPaymentIds(), note, userId);
    }

    private static List<Integer> ids(List<Payment> payments) {
        return payments.stream().map(Payment::getIdPayment).toList();
    }

}
