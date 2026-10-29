package sa.datamine.invoice.controller;

import java.util.Optional;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.service.ClientService;

@Controller
@RequestMapping("/clients")
@RequiredArgsConstructor
public class ClientController {

    private final ClientService clientService;

    @GetMapping
    public String list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            Model model) {
        var result = clientService.findPage(q, page);

        model.addAttribute("page", result);
        model.addAttribute("clients", result.getContent());
        model.addAttribute("q", q);

        // Pager links keep the search text.
        String base = UriComponentsBuilder.fromPath("/clients")
                .queryParamIfPresent("q", Optional.ofNullable(q).filter(text -> !text.isBlank()))
                .build().encode().toUriString();
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));
        return "client/list";
    }

    @GetMapping("/new")
    public String createForm(Model model) {
        model.addAttribute("client", new Client());
        model.addAttribute("countries",clientService.getCountries());

        return "client/form";
    }


    @GetMapping("/edit/{id}")
    public String edit(@PathVariable Integer id,Model model) {

        model.addAttribute(
                "client",clientService.findById(id)
        );

        model.addAttribute(
                "countries",
                clientService.getCountries()
        );

        return "client/form";
    }

    @GetMapping("/delete/{id}")
    public String delete(
            @PathVariable Integer id
    ) {
        clientService.delete(id);
        return "redirect:/clients";
    }

    @PostMapping("/save")
    public String save(@ModelAttribute Client client,
            BindingResult result, Model model) {

        if(result.hasErrors()) {

            model.addAttribute(
                "countries",
                clientService.getCountries()
            );

            return "client/form";
        }

        clientService.save(client);

        return "redirect:/clients";
    }
}