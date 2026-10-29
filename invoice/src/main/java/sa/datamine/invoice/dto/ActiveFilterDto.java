package sa.datamine.invoice.dto;

/** One active filter of a list, shown as a chip; removeUrl is the list URL without this filter. */
public record ActiveFilterDto(String label, String removeUrl) {
}
