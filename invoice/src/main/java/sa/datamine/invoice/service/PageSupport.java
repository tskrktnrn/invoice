package sa.datamine.invoice.service;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * Pagination helpers shared by the services. Pages are numbered from 0; a page number outside the
 * available range falls back to the nearest valid page instead of showing an empty table.
 */
public final class PageSupport {

    private PageSupport() {
    }

    /** One page of a database query. */
    public static <T> Page<T> query(int page, int size, Function<Pageable, Page<T>> fetch) {
        Page<T> result = fetch.apply(PageRequest.of(Math.max(page, 0), size));
        if (result.getTotalPages() > 0 && result.getNumber() >= result.getTotalPages()) {
            result = fetch.apply(PageRequest.of(result.getTotalPages() - 1, size));
        }
        return result;
    }

    /**
     * LIKE pattern of a "contains" search, in lower case (to compare with lower(column)), or null when the
     * text is blank, so that an empty search bar is ignored. The characters that mean something in LIKE are
     * escaped with '!': the query must say {@code escape '!'}.
     */
    public static String containsPattern(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String escaped = text.trim().toLowerCase()
                .replace("!", "!!").replace("%", "!%").replace("_", "!_").replace("[", "![");
        return "%" + escaped + "%";
    }

    /** One page of a list that is already in memory (for example a computed matching group). */
    public static <T> Page<T> of(List<T> items, int page, int size) {
        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) size));
        int safePage = Math.min(Math.max(page, 0), totalPages - 1);
        int from = safePage * size;
        int to = Math.min(from + size, items.size());
        return new PageImpl<>(items.subList(from, to), PageRequest.of(safePage, size), items.size());
    }
}
