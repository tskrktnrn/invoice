package sa.datamine.invoice.service;

import java.util.LinkedHashMap;
import java.util.Map;

import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.GpInvoice;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;

public final class AuditSnapshot {
    private AuditSnapshot() {}

    public static Map<String, Object> client(Client value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", value.getIdClient());
        result.put("name", value.getName());
        result.put("billingAddress", value.getBillingAddress());
        result.put("cid", value.getCid());
        result.put("country", value.getCountry() == null ? null : value.getCountry().getName());
        result.put("idLink", value.getIdLink());
        return result;
    }

    public static Map<String, Object> currency(Currency value) {
        return Map.of("id", value.getIdCurrency(), "code", value.getCode(), "value", value.getValue());
    }

    public static Map<String, Object> payment(Payment value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", value.getIdPayment());
        result.put("description", value.getDescription());
        result.put("invoiceAmount", value.getInvoiceAmount());
        result.put("invoiceCurrency", value.getInvoiceCurrency() == null ? null : value.getInvoiceCurrency().getCode());
        result.put("receivedAmount", value.getReceivedAmount());
        result.put("receivedCurrency", value.getReceivedCurrency().getCode());
        result.put("whtAmount", value.getWhtAmount());
        result.put("datePayment", value.getDatePayment());
        result.put("client", value.getClient() == null ? null : value.getClient().getName());
        return result;
    }

    public static Map<String, Object> detail(PaymentDetails value) {
        return Map.of("id", value.getIdPaymentDetails(), "gpInvoiceId", value.getGpInvoice().getIdGpInvoice(),
                "gpId", value.getGpId(), "amount", value.getAmount(), "currency", value.getCurrency().getCode());
    }

    public static Map<String, Object> gpInvoice(GpInvoice value) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", value.getIdGpInvoice());
        result.put("reference", value.getReference());
        result.put("amount", value.getAmount());
        result.put("currency", value.getCurrency().getCode());
        result.put("dateInvoice", value.getDateInvoice());
        result.put("status", value.getStatus().getValue());
        result.put("statusCode", value.getStatus().getCode());
        return result;
    }

}
