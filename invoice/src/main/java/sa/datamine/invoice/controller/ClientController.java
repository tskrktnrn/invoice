package sa.datamine.invoice.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.service.ClientService;

@Controller
@RequestMapping("/clients")
@RequiredArgsConstructor
public class ClientController {

    private final ClientService clientService;

    @GetMapping
    public String list(Model model) {
        model.addAttribute("clients",clientService.findAll());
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