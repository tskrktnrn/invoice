package sa.datamine.invoice.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import sa.datamine.invoice.entity.AuditLog;
import sa.datamine.invoice.repository.AuditLogRepository;
import sa.datamine.invoice.security.CustomUserDetails;

/**
 * Writes one row of the audit log, in its own transaction, with the current user, IP address and browser.
 * Times are stored in UTC; keys that look like secrets (password, token...) are never written.
 */
@Service
@RequiredArgsConstructor
public class AuditService {
    private final AuditLogRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String entityName, Object entityId, String description,
                       Object oldValues, Object newValues, String status, Map<String, ?> additionalData) {
        AuditLog log = new AuditLog();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof CustomUserDetails principal) {
            log.setUserId(principal.getId());
            log.setUsername(principal.getUsername());
        } else if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof String principal) {
            log.setUsername(principal);
        }
        HttpServletRequest request = currentRequest();
        log.setAction(action);
        log.setEntityName(entityName);
        log.setEntityId(entityId == null ? null : String.valueOf(entityId));
        log.setDescription(description);
        log.setOldValues(toJson(sanitize(oldValues)));
        log.setNewValues(toJson(sanitize(newValues)));
        log.setAdditionalData(toJson(sanitize(additionalData)));
        log.setIpAddress(request == null ? null : clientIp(request));
        log.setUserAgent(request == null ? null : truncate(request.getHeader("User-Agent"), 1000));
        log.setTimestamp(LocalDateTime.now(ZoneOffset.UTC));
        log.setStatus(status);
        repository.saveAndFlush(log);
    }

    private Object sanitize(Object value) {
        if (value == null) return null;
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> safe = new LinkedHashMap<>();
            map.forEach((key, item) -> {
                String name = String.valueOf(key).toLowerCase();
                if (!name.contains("password") && !name.contains("token")
                        && !name.contains("secret") && !name.contains("credential")) {
                    safe.put(String.valueOf(key), sanitize(item));
                }
            });
            return safe;
        }
        return value;
    }

    /** JSON text of a value (null stays null: no JSON written in the column). */
    private String toJson(Object value) {
        if (value == null) return null;
        if (value instanceof Map<?, ?> map) {
            return map.entrySet().stream()
                    .map(entry -> quote(String.valueOf(entry.getKey())) + ":" + toJson(entry.getValue()))
                    .collect(Collectors.joining(",", "{", "}"));
        }
        if (value instanceof Iterable<?> values) {
            return StreamSupport.stream(values.spliterator(), false)
                    .map(this::toJson).collect(Collectors.joining(",", "[", "]"));
        }
        if (value instanceof Number || value instanceof Boolean) return String.valueOf(value);
        return quote(String.valueOf(value));
    }

    private String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\r", "\\r").replace("\n", "\\n") + "\"";
    }

    private HttpServletRequest currentRequest() {
        var attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servletAttributes
                ? servletAttributes.getRequest() : null;
    }

    /**
     * The address that reached the server. X-Forwarded-For is never read here: any browser can send it. Behind the
     * Azure App Service front end, the RemoteIpValve of Tomcat (profile prod) puts the real address in getRemoteAddr.
     */
    private String clientIp(HttpServletRequest request) {
        return truncate(request.getRemoteAddr(), 100);
    }

    private String truncate(String value, int length) {
        return value == null ? null : value.substring(0, Math.min(value.length(), length));
    }
}
