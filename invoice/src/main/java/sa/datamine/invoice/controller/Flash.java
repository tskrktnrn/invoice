package sa.datamine.invoice.controller;

import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Page messages (CONVENTIONS.md, "Messages"): the only way a controller gives a message to the page, shown by
 * fragments/messages :: flash. A success or an error after a redirect, or an error on a form shown again.
 */
final class Flash {

    private static final String SUCCESS = "success";
    private static final String ERROR = "error";
    private static final String ERROR_LINK_URL = "errorLinkUrl";
    private static final String ERROR_LINK_LABEL = "errorLinkLabel";

    private Flash() {
    }

    /** What was done: "Client Acme deleted." */
    static void success(RedirectAttributes attributes, String message) {
        attributes.addFlashAttribute(SUCCESS, message);
    }

    /** A refusal or a failure, with its reason and what to do. */
    static void error(RedirectAttributes attributes, String message) {
        attributes.addFlashAttribute(ERROR, message);
    }

    /** An error with a link to what it is about; the label starts with "Open". */
    static void error(RedirectAttributes attributes, String message, String linkUrl, String linkLabel) {
        error(attributes, message);
        attributes.addFlashAttribute(ERROR_LINK_URL, linkUrl);
        attributes.addFlashAttribute(ERROR_LINK_LABEL, linkLabel);
    }

    /** A form shown again: the error is above its fields. */
    static void error(Model model, String message) {
        model.addAttribute(ERROR, message);
    }
}
