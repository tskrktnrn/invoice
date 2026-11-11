package sa.datamine.invoice.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.service.DashboardService;

/** The dashboard of a period: the current month by default. */
@Controller
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/")
    public String home() {
        return "redirect:/dashboard";
    }

    @GetMapping("/dashboard")
    public String dashboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Model model) {
        LocalDate today = LocalDate.now();
        LocalDate first = from != null ? from : today.withDayOfMonth(1);
        LocalDate last = to != null ? to : today;
        if (first.isAfter(last)) {
            LocalDate swap = first;
            first = last;
            last = swap;
        }
        model.addAttribute("dashboard", dashboardService.load(first, last));
        model.addAttribute("periods", List.of(
                new Period("This month", today.withDayOfMonth(1), today),
                new Period("Last month", today.minusMonths(1).withDayOfMonth(1), today.withDayOfMonth(1).minusDays(1)),
                new Period("Last 3 months", today.minusMonths(2).withDayOfMonth(1), today),
                new Period("This year", today.withDayOfYear(1), today)));
        return "dashboard/dashboard";
    }

    /** A ready-made period of the filter row. */
    @Getter
    @AllArgsConstructor
    public static class Period {
        private final String label;
        private final LocalDate from;
        private final LocalDate to;
    }
}
