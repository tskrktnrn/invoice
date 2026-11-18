package sa.datamine.invoice.service;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The only files accepted as a payment attachment. A file is known by its extension and must start with the
 * signature of its type (a renamed web page is refused). PDF and images open in the browser; the others download.
 */
public enum AttachmentType {
    PDF("application/pdf", true, bytes('%', 'P', 'D', 'F'), ".pdf"),
    PNG("image/png", true, bytes(0x89, 'P', 'N', 'G'), ".png"),
    JPEG("image/jpeg", true, bytes(0xFF, 0xD8, 0xFF), ".jpg", ".jpeg"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", false, bytes('P', 'K', 3, 4), ".xlsx"),
    XLS("application/vnd.ms-excel", false, bytes(0xD0, 0xCF, 0x11, 0xE0), ".xls"),
    DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", false, bytes('P', 'K', 3, 4),
            ".docx"),
    DOC("application/msword", false, bytes(0xD0, 0xCF, 0x11, 0xE0), ".doc"),
    /** Plain text: no signature, but never a byte 0 nor a page or a script ("<" first). */
    CSV("text/csv", false, null, ".csv");

    /** Bytes read at the start of a file to check its type. */
    public static final int HEAD_LENGTH = 512;

    /** Listed in the refusal message and in the help of the form. */
    public static final String ACCEPTED = "PDF, PNG, JPG, Excel, Word or CSV";

    private final String contentType;
    private final boolean inline;
    private final byte[] signature;
    private final List<String> extensions;

    AttachmentType(String contentType, boolean inline, byte[] signature, String... extensions) {
        this.contentType = contentType;
        this.inline = inline;
        this.signature = signature;
        this.extensions = List.of(extensions);
    }

    /** The type of a file name (its extension, in any case), or empty when the type is not accepted. */
    public static Optional<AttachmentType> of(String fileName) {
        if (fileName == null || !fileName.contains(".")) {
            return Optional.empty();
        }
        String extension = fileName.substring(fileName.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(type -> type.extensions.contains(extension)).findFirst();
    }

    /** True when the first bytes of the file (up to HEAD_LENGTH) are those of this type. */
    public boolean matches(byte[] head) {
        if (signature == null) {
            for (byte value : head) {
                if (value == 0) {
                    return false;
                }
            }
            return head.length == 0 || head[0] != '<';
        }
        return head.length >= signature.length
                && Arrays.equals(Arrays.copyOf(head, signature.length), signature);
    }

    public String getContentType() {
        return contentType;
    }

    public boolean isInline() {
        return inline;
    }

    private static byte[] bytes(int... values) {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = (byte) values[i];
        }
        return bytes;
    }
}
