package sa.datamine.invoice.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Brute force protection of the login: too many failed logins for one email, or from one IP address, within
 * {@link #WINDOW} block the login for that email or IP address until the window ends. A successful login forgets
 * the failures of its email. Kept in memory: a restart forgets everything, and each server counts its own logins.
 */
@Service
public class LoginAttemptService {

    /** Failed logins allowed for one email within the window. */
    private static final int MAX_PER_EMAIL = 5;

    /** Failed logins allowed from one IP address within the window (several users may share it). */
    private static final int MAX_PER_IP = 20;

    /** Time counted from the first failure; the block lasts until it ends. */
    private static final Duration WINDOW = Duration.ofMinutes(15);

    /** Above this number of counted keys, the ended windows are removed (the map cannot grow without end). */
    private static final int CLEANUP_SIZE = 10_000;

    private final Map<String, Attempts> byEmail = new ConcurrentHashMap<>();
    private final Map<String, Attempts> byIp = new ConcurrentHashMap<>();

    /** True when the email or the IP address has used all its failed logins of the current window. */
    public boolean isBlocked(String email, String ip) {
        Instant now = Instant.now();
        return reached(byEmail, key(email), MAX_PER_EMAIL, now) || reached(byIp, ip, MAX_PER_IP, now);
    }

    public void failed(String email, String ip) {
        Instant now = Instant.now();
        count(byEmail, key(email), now);
        count(byIp, ip, now);
    }

    public void succeeded(String email) {
        if (email != null) {
            byEmail.remove(key(email));
        }
    }

    /** Same key as the login: the email is looked up trimmed and in lower case. */
    private static String key(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }

    private static boolean reached(Map<String, Attempts> map, String key, int max, Instant now) {
        if (key == null) {
            return false;
        }
        Attempts attempts = map.get(key);
        return attempts != null && !attempts.ended(now) && attempts.failures >= max;
    }

    private static void count(Map<String, Attempts> map, String key, Instant now) {
        if (key == null) {
            return;
        }
        if (map.size() > CLEANUP_SIZE) {
            map.values().removeIf(attempts -> attempts.ended(now));
        }
        map.compute(key, (k, attempts) -> attempts == null || attempts.ended(now)
                ? new Attempts(now, 1) : new Attempts(attempts.start, attempts.failures + 1));
    }

    private record Attempts(Instant start, int failures) {
        boolean ended(Instant now) {
            return now.isAfter(start.plus(WINDOW));
        }
    }
}
