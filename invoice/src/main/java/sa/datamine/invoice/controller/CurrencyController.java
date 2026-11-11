package sa.datamine.invoice.controller;

import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;
import sa.datamine.invoice.service.CurrencyService;

@Controller
@RequestMapping("/currencies")
@RequiredArgsConstructor
public class CurrencyController {

    private final CurrencyService currencyService;
    private final AuditService auditService;

    @GetMapping
    public String list(@RequestParam(defaultValue = "0") int page, Model model) {
        var result = currencyService.findPage(page);

        model.addAttribute("page", result);
        model.addAttribute("currencies", result.getContent());
        model.addAttribute("pageBase", "/currencies?");
        return "currency/list";
    }

    @GetMapping("/new")
    public String create(Model model) {
        model.addAttribute("currency", new Currency());
        return "currency/form";
    }

    /** USD is never edited: back to the list. */
    @GetMapping("/edit/{id}")
    public String edit(@PathVariable Integer id, Model model) {
        Currency currency = currencyService.findById(id);
        if (CurrencyService.isUsd(currency)) {
            return "redirect:/currencies";
        }
        model.addAttribute("currency", currency);
        return "currency/form";
    }

    @PostMapping("/save")
    public String save(@ModelAttribute Currency currency, RedirectAttributes redirectAttributes) {
        try {
            // The "before" values are read before the save: the save updates the loaded currency in place.
            boolean creating = currency.getIdCurrency() == null;
            Map<String, Object> before = creating ? null : AuditSnapshot.currency(currencyService.findById(currency.getIdCurrency()));
            Currency saved = currencyService.save(currency);
            auditService.record(creating ? "CREATE" : "UPDATE", "Currency", saved.getIdCurrency(),
                    creating ? "Currency created" : "Currency updated",
                    before, AuditSnapshot.currency(saved), "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success",
                    "Currency " + saved.getCode() + (creating ? " created" : " updated"));
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return "redirect:/currencies";
    }

    /** POST (with the CSRF token), not GET: deleting a currency is not a link that can be followed by accident. */
    @PostMapping("/delete/{id}")
    public String delete(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        Map<String, Object> before = AuditSnapshot.currency(currencyService.findById(id));
        try {
            currencyService.delete(id);
            auditService.record("DELETE", "Currency", id, "Currency deleted", before, null, "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "Currency " + before.get("code") + " deleted");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        } catch (DataIntegrityViolationException exception) {
            // Still used by payments or GP invoices: the foreign keys refuse the deletion.
            redirectAttributes.addFlashAttribute("error", "Currency " + before.get("code")
                    + " cannot be deleted: it is used by payments or GP invoices.");
        }
        return "redirect:/currencies";
    }
}
