package sa.datamine.invoice.controller;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ClientGroupDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.ClientLinkService;

/** Linking clients (client list, after a confirmation) and unlinking one (client form). Written to the audit log. */
@Controller
@RequestMapping("/clients")
@RequiredArgsConstructor
public class ClientLinkController {

    private final ClientLinkService linkService;
    private final AuditService auditService;

    /** Content of the confirmation dialog of the client list: the group the chosen clients will make. */
    @GetMapping("/link/preview")
    public String preview(@RequestParam(required = false) List<Integer> ids, Model model) {
        model.addAttribute("plan", linkService.plan(ids == null ? List.of() : ids));
        return "client/link-preview";
    }

    @PostMapping("/link")
    public String link(@RequestParam(required = false) List<Integer> ids, RedirectAttributes redirectAttributes) {
        try {
            ClientGroupDto group = linkService.link(ids == null ? List.of() : ids);
            auditService.record("LINK", "Client", group.getIdLink(), "Clients linked",
                    null, Map.of("clients", clientIds(group)), "SUCCESS", null);
            Flash.success(redirectAttributes, group.getClients().size() + " clients linked: " + group.getNames() + ".");
        } catch (BusinessException exception) {
            Flash.error(redirectAttributes, exception.getMessage());
        }
        return "redirect:/clients";
    }

    @PostMapping("/edit/{id}/unlink")
    public String unlink(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        try {
            ClientGroupDto group = linkService.unlink(id);
            auditService.record("UNLINK", "Client", id, "Client unlinked",
                    Map.of("clients", clientIds(group)), null, "SUCCESS", null);
            Flash.success(redirectAttributes, "Client unlinked.");
        } catch (BusinessException exception) {
            Flash.error(redirectAttributes, exception.getMessage());
        }
        return "redirect:/clients/edit/" + id;
    }

    private static List<Integer> clientIds(ClientGroupDto group) {
        return group.getClients().stream().map(Client::getIdClient).toList();
    }
}
