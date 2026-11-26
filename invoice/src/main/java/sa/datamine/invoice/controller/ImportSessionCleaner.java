package sa.datamine.invoice.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * A previewed import file waits in the session until its import (PaymentController, ClientController). Leaving the
 * import page for any other page forgets it, so an abandoned preview does not keep its file (up to 20 MB) in memory
 * until the session ends. Registered by WebConfig, without the static files (the import page loads them).
 */
@Component
public class ImportSessionCleaner implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!path.startsWith("/payments/import")) {
            session.removeAttribute(PaymentController.IMPORT_FILE);
            session.removeAttribute(PaymentController.IMPORT_NAME);
        }
        if (!path.startsWith("/clients/import")) {
            session.removeAttribute(ClientController.IMPORT_FILE);
            session.removeAttribute(ClientController.IMPORT_NAME);
        }
        return true;
    }
}
