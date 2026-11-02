package sa.datamine.invoice.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;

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

    @GetMapping("/edit/{id}")
    public String edit(@PathVariable Integer id, Model model) {
        model.addAttribute("currency", currencyService.findById(id));
        return "currency/form";
    }

    @PostMapping("/save")
    public String save(@ModelAttribute Currency currency) {
        boolean creating = currency.getIdCurrency() == null;
        Currency old = creating ? null : currencyService.findById(currency.getIdCurrency());
        Currency saved = currencyService.save(currency);
        auditService.record(creating ? "CREATE" : "UPDATE", "Currency", saved.getIdCurrency(),
                creating ? "Currency created" : "Currency updated",
                old == null ? null : AuditSnapshot.currency(old), AuditSnapshot.currency(saved), "SUCCESS", null);
        return "redirect:/currencies";
    }

    @GetMapping("/delete/{id}")
    public String delete(@PathVariable Integer id) {
        Currency old = currencyService.findById(id);
        currencyService.delete(id);
        auditService.record("DELETE", "Currency", id, "Currency deleted", AuditSnapshot.currency(old), null, "SUCCESS", null);
        return "redirect:/currencies";
    }
}