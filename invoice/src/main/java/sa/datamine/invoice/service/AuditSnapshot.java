package sa.datamine.invoice.service;

import java.util.LinkedHashMap;
import java.util.Map;

import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;

public final class AuditSnapshot {
    private AuditSnapshot() {}

    public static Map<String, Object> client(Client value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", value.getIdClient());
        result.put("name", value.getName());
        result.put("billingAddress", value.getBillingAddress());
        result.put("accountNumber", value.getAccountNumber());
        result.put("country", value.getCountry() == null ? null : value.getCountry().getName());
        return result;
    }

    public static Map<String, Object> currency(Currency value) {
        return Map.of("id", value.getIdCurrency(), "code", value.getCode(), "value", value.getValue());
    }

    public static Map<String, Object> payment(Payment value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", value.getIdPayment());
        result.put("invoiceId", value.getInvoiceId());
        result.put("description", value.getDescription());
        result.put("invoiceAmount", value.getInvoiceAmount());
        result.put("receivedAmount", value.getReceivedAmount());
        result.put("dateAdd", value.getDateAdd());
        result.put("client", value.getClient() == null ? null : value.getClient().getName());
        return result;
    }

    public static Map<String, Object> detail(PaymentDetails value) {
        return Map.of("id", value.getIdPaymentDetails(), "gpId", value.getGpId(),
                "amount", value.getAmount(), "currency", value.getCurrency().getCode());
    }
}
