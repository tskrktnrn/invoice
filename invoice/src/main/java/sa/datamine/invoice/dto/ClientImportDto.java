package sa.datamine.invoice.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Country;

/** What a customer list contains (shown as it is in the preview) and the client each row gives (saved at import). */
@Getter
@AllArgsConstructor
public class ClientImportDto {

    private final String fileName;

    /** The sheet read: the one whose first row is the header of a customer list. */
    private final String sheetName;

    /** The columns read, with the names of the file. */
    private final List<String> headers;

    /** Data rows read (the header and the empty rows are not included). */
    private final List<Row> rows;

    /**
     * A row of the file: its values as they are, and the client it gives. {@code name} is null for a row ignored
     * (no customer name); {@code country} is null when the file gives none or one that is not in the list;
     * {@code existingName} is the client that already has the CID (updated by the import), null for a new client.
     */
    public record Row(List<String> values, String cid, String name, String billingAddress, Country country,
                      String existingName) {

        public boolean isIgnored() {
            return name == null;
        }

        public boolean isUpdate() {
            return existingName != null;
        }

        /** A client row whose country is written in the file but not found in the list. */
        public boolean isCountryNotFound() {
            return !isIgnored() && country == null && !values.get(values.size() - 1).isEmpty();
        }
    }

    public int getRowsRead() {
        return rows.size();
    }

    /** The rows that give a client (the others are ignored). */
    public List<Row> getClientRows() {
        return rows.stream().filter(row -> !row.isIgnored()).toList();
    }

    public long getCreated() {
        return getClientRows().stream().filter(row -> !row.isUpdate()).count();
    }

    public long getUpdated() {
        return getClientRows().stream().filter(Row::isUpdate).count();
    }

    public long getIgnored() {
        return rows.stream().filter(Row::isIgnored).count();
    }

    public long getWithoutCountry() {
        return getClientRows().stream().filter(row -> row.country() == null).count();
    }
}
