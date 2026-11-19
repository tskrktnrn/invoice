package sa.datamine.invoice.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ClientImportDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CountryRepository;

/**
 * Imports the clients of the customer list of the internal system (Excel). The sheet read is the one whose first
 * row has the eight headers below, in any order (the other sheets are not read). A row gives:
 * <ul>
 *   <li>Customer Number: the CID (required, once in the file);</li>
 *   <li>Customer Name: the client (a row without it is ignored);</li>
 *   <li>Address 1, Address 2, Address 3, City, State: the billing address, the texts given joined by ", "
 *       (null when none);</li>
 *   <li>Country: the country of the list with that name, whatever its case and accents; null when the file gives
 *       none or one that is not in the list.</li>
 * </ul>
 * A CID that a client already has updates that client (name, billing address, country; its links stay); any other
 * CID creates a client. {@link #preview} reads the file without saving; {@link #importFile} reads it the same way
 * and saves (all or nothing).
 */
@Service
@RequiredArgsConstructor
public class ClientImportService {

    private static final List<String> HEADERS = List.of("Customer Number", "Customer Name",
            "Address 1", "Address 2", "Address 3", "City", "State", "Country");

    /** Positions, in HEADERS, of the CID, the name, the first and last parts of the address and the country. */
    private static final int CID = 0;
    private static final int NAME = 1;
    private static final int ADDRESS_FIRST = 2;
    private static final int ADDRESS_LAST = 6;
    private static final int COUNTRY = 7;

    private final ClientRepository clientRepository;
    private final CountryRepository countryRepository;

    /** Reads an Excel (.xls, .xlsx) customer list and returns the clients it gives, without saving them. */
    public ClientImportDto preview(String fileName, byte[] content) throws IOException {
        return read(fileName, content, clientsByCid());
    }

    /** Reads the file exactly like the preview, then creates or updates every client it gives (all or nothing). */
    @Transactional
    public ClientImportDto importFile(String fileName, byte[] content) throws IOException {
        Map<String, Client> existing = clientsByCid();
        ClientImportDto result = read(fileName, content, existing);
        clientRepository.saveAll(result.getClientRows().stream().map(row -> {
            Client client = row.isUpdate() ? existing.get(key(row.cid())) : new Client();
            client.setCid(row.cid());
            client.setName(row.name());
            client.setBillingAddress(row.billingAddress());
            client.setCountry(row.country());
            return client;
        }).toList());
        return result;
    }

    private ClientImportDto read(String fileName, byte[] content, Map<String, Client> existing) throws IOException {
        if (content == null || content.length == 0) {
            throw new BusinessException(
                    "The file cannot be imported: it is empty. Choose an Excel file that contains clients.");
        }
        String lowerName = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (!lowerName.endsWith(".xlsx") && !lowerName.endsWith(".xls")) {
            throw new BusinessException("The file cannot be imported: only .xls and .xlsx files are accepted.");
        }
        DataFormatter formatter = new DataFormatter();
        Map<String, Country> countries = countryRepository.findAll().stream()
                .collect(Collectors.toMap(country -> normalize(country.getName()), Function.identity()));

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            for (Sheet sheet : workbook) {
                int[] columns = columns(sheet.getRow(sheet.getFirstRowNum()), formatter);
                if (columns != null) {
                    return readSheet(fileName, sheet, columns, formatter, countries, existing);
                }
            }
        }
        throw new BusinessException("The file cannot be imported: no sheet has the header of a customer list ("
                + String.join(", ", HEADERS) + ") in its first row. Choose the customer list of the internal system.");
    }

    private static ClientImportDto readSheet(String fileName, Sheet sheet, int[] columns, DataFormatter formatter,
                                             Map<String, Country> countries, Map<String, Client> existing) {
        List<ClientImportDto.Row> rows = new ArrayList<>();
        Map<String, String> positions = new HashMap<>();
        for (Row row : sheet) {
            if (row.getRowNum() == sheet.getFirstRowNum()) {
                continue;
            }
            List<String> values = new ArrayList<>();
            for (int column : columns) {
                values.add(cellText(row.getCell(column), formatter));
            }
            // An empty row is not counted as read.
            if (String.join("", values).isEmpty()) {
                continue;
            }
            String name = values.get(NAME);
            if (name.isEmpty()) {
                rows.add(new ClientImportDto.Row(values, null, null, null, null, null));
                continue;
            }
            String position = "Excel row " + (row.getRowNum() + 1) + " in sheet " + sheet.getSheetName();
            String cid = values.get(CID);
            String address = values.subList(ADDRESS_FIRST, ADDRESS_LAST + 1).stream()
                    .filter(part -> !part.isEmpty()).collect(Collectors.joining(", "));
            if (cid.isEmpty()) {
                throw rowError(position, "no customer number");
            }
            checkLength(position, cid, 100, "customer number");
            checkLength(position, name, 150, "customer name");
            checkLength(position, address, 500, "billing address (Address 1 to State)");
            String earlier = positions.putIfAbsent(key(cid), position);
            if (earlier != null) {
                throw rowError(position, "customer number " + cid + ", already given in " + earlier);
            }
            Client client = existing.get(key(cid));
            rows.add(new ClientImportDto.Row(values, cid, name, address.isEmpty() ? null : address,
                    countries.get(normalize(values.get(COUNTRY))), client == null ? null : client.getName()));
        }
        return new ClientImportDto(fileName, sheet.getSheetName(), HEADERS, rows);
    }

    /** Position of each of the HEADERS in this header row; null when one is missing (not a customer list). */
    private static int[] columns(Row header, DataFormatter formatter) {
        if (header == null) {
            return null;
        }
        Map<String, Integer> found = new HashMap<>();
        for (Cell cell : header) {
            found.putIfAbsent(normalize(cellText(cell, formatter)), cell.getColumnIndex());
        }
        int[] columns = new int[HEADERS.size()];
        for (int index = 0; index < columns.length; index++) {
            Integer column = found.get(normalize(HEADERS.get(index)));
            if (column == null) {
                return null;
            }
            columns[index] = column;
        }
        return columns;
    }

    /** The clients that have a CID, by CID whatever its case (the unique index ignores the case too). */
    private Map<String, Client> clientsByCid() {
        return clientRepository.findAll().stream().filter(client -> client.getCid() != null)
                .collect(Collectors.toMap(client -> key(client.getCid()), Function.identity()));
    }

    private static String key(String cid) {
        return cid.toLowerCase(Locale.ROOT);
    }

    /** A name compared whatever its case, its accents and its spaces ("Cote d'Ivoire" = "C\u00F4te d'ivoire"). */
    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private static String cellText(Cell cell, DataFormatter formatter) {
        return cell == null ? "" : formatter.formatCellValue(cell).replace('\u00A0', ' ').trim();
    }

    private static void checkLength(String position, String text, int max, String field) {
        if (text.length() > max) {
            throw rowError(position, "a " + field + " longer than " + max + " characters");
        }
    }

    /** A row that stops the import: where it is, what is wrong ("has no customer name") and what to do. */
    private static BusinessException rowError(String position, String problem) {
        return new BusinessException("The file cannot be imported: " + position + " has " + problem
                + ". Fix the file and import it again.");
    }
}
