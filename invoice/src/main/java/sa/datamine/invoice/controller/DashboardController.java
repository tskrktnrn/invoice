package sa.datamine.invoice.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.service.DashboardService;
import sa.datamine.invoice.service.PaymentReportService;

/** The dashboard of a period: the current month by default; "All time" covers every payment. */
@Controller
@RequiredArgsConstructor
public class DashboardController {

    private static final MediaType EXCEL =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final DashboardService dashboardService;
    private final PaymentReportService reportService;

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
        LocalDate[] allTime = dashboardService.allTime(today);
        model.addAttribute("periods", List.of(
                new Period("This month", today.withDayOfMonth(1), today),
                new Period("Last month", today.minusMonths(1).withDayOfMonth(1), today.withDayOfMonth(1).minusDays(1)),
                new Period("Last 3 months", today.minusMonths(2).withDayOfMonth(1), today),
                new Period("This year", today.withDayOfYear(1), today),
                new Period("All time", allTime[0], allTime[1])));
        return "dashboard/dashboard";
    }

    /** The Excel report of the payments dated from the first to the last day, both included. */
    @GetMapping("/dashboard/report")
    public ResponseEntity<byte[]> report(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok()
                .contentType(EXCEL)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("payment-report-" + from + "-to-" + to + ".xlsx").build().toString())
                .body(reportService.build(from, to));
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
