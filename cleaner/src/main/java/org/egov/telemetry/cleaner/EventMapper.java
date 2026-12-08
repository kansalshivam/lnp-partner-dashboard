package org.egov.telemetry.cleaner;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import org.egov.telemetry.common.Uuid5;

/**
 * Maps product messages to cleaned telemetry events.
 * Only the fields listed per event are written; everything else is dropped by construction.
 * Pure function of (message, settings): the same message always gives the same events.
 */
public class EventMapper {

    public enum Source { CERTIFICATE, PAYMENT, ACCOUNT }

    private static final Pattern ACCOUNT_FORMAT = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]{0,62}$");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_INSTANT;

    /** Allow-list per event: the only properties that may be written (besides the common ones). */
    static final Map<String, Set<String>> ALLOWED = Map.ofEntries(
            Map.entry("application_submitted", Set.of("account_id", "certificate_type_code", "initial_status", "application_key")),
            Map.entry("application_status_changed", Set.of("account_id", "certificate_type_code", "lifecycle_event", "status", "moved_by", "application_key")),
            Map.entry("certificate_issued", Set.of("account_id", "certificate_type_code", "is_documents_complete", "application_key")),
            Map.entry("payment_completed", Set.of("account_id", "business_service_code", "payment_mode", "application_key")),
            Map.entry("payment_cancelled", Set.of("account_id", "business_service_code", "application_key")),
            Map.entry("account_created", Set.of("account_id", "org_country_code")),
            Map.entry("account_status_changed", Set.of("account_id", "is_active")),
            Map.entry("account_deleted", Set.of("account_id")));

    static final Set<String> COMMON = Set.of("schema_version", "partner_id", "instance_id", "environment",
            "product_version", "producer", "count", "$process_person_profile", "$geoip_disable");

    private final ObjectMapper json = new ObjectMapper();
    private final TelemetrySettings settings;
    private final UUID applicationKeyNamespace;
    private final Set<String> licenceCodes;

    public final AtomicLong unreadable = new AtomicLong();
    public final AtomicLong dropped = new AtomicLong();
    public final AtomicLong written = new AtomicLong();
    public final AtomicLong rejectedByAllowList = new AtomicLong();
    /** Matching mode: payments sent because their application is a licence application. */
    public final AtomicLong paymentsMatched = new AtomicLong();
    /** Matching mode: payments dropped because no licence application with that key appeared in time. */
    public final AtomicLong paymentsNotLicence = new AtomicLong();

    private final boolean matchPayments;

    public EventMapper(TelemetrySettings settings) {
        this.settings = settings;
        this.applicationKeyNamespace = Uuid5.secretNamespace(settings.instanceSecret);
        this.licenceCodes = settings.licenceCodes();
        this.matchPayments = settings.matchPayments();
    }

    /** True when payments are matched to licence applications instead of filtered by a list of codes. */
    public boolean matchPayments() {
        return matchPayments;
    }

    /** Returns zero or more cleaned events as JSON strings. Never throws; never logs message content. */
    public List<String> map(Source source, String value) {
        JsonNode msg;
        try {
            msg = json.readTree(value);
        } catch (Exception e) {
            unreadable.incrementAndGet();
            return List.of();
        }
        if (msg == null || !msg.isObject()) {
            unreadable.incrementAndGet();
            return List.of();
        }
        List<ObjectNode> events = switch (source) {
            case CERTIFICATE -> mapCertificate(msg);
            case PAYMENT -> mapPayment(msg);
            case ACCOUNT -> mapAccount(msg);
        };
        // In matching mode a payment is only a candidate here; it is counted as written when the matcher sends it.
        boolean countNow = !(matchPayments && source == Source.PAYMENT);
        List<String> out = new ArrayList<>();
        for (ObjectNode e : events) {
            if (passesAllowList(e)) {
                out.add(e.toString());
                if (countNow) {
                    written.incrementAndGet();
                }
            } else {
                rejectedByAllowList.incrementAndGet();
            }
        }
        if (events.isEmpty()) {
            dropped.incrementAndGet();
        }
        return out;
    }

    // ---- certificate-lifecycle-events ---------------------------------------------------------

    private List<ObjectNode> mapCertificate(JsonNode m) {
        String type = text(m, "event");
        String account = text(m, "tenantId");
        String service = text(m, "certificateTypeCode");
        String status = upper(text(m, "status"));
        String certificateId = text(m, "certificateId");
        String applicationNumber = text(m, "applicationNumber");
        String certificateNumber = text(m, "certificateNumber");
        long ts = m.path("ts").asLong(0);
        if (type == null || account == null || service == null || certificateId == null || ts == 0) {
            return List.of();
        }
        String sourceKey = certificateId + "|" + type + "|" + status + "|" + ts;
        ObjectNode p;
        String name;
        switch (type) {
            case "CERTIFICATE_APPLIED" -> {
                name = "application_submitted";
                p = base(account);
                p.put("certificate_type_code", service);
                p.put("initial_status", switch (status) {
                    case "IN_PROGRESS" -> "in_progress";
                    case "PENDING_VERIFICATION" -> "pending_verification";
                    case "PAYMENT_SETUP_PENDING" -> "payment_setup_pending";
                    default -> "other";
                });
            }
            case "CERTIFICATE_TRANSITIONED", "CERTIFICATE_UPDATED", "CERTIFICATE_SUSPENDED",
                 "CERTIFICATE_REVOKED", "CERTIFICATE_REINSTATED" -> {
                boolean issuance = type.equals("CERTIFICATE_TRANSITIONED")
                        && (status.equals("APPROVED") || status.equals("ISSUED_DOCUMENT_PENDING"))
                        && certificateNumber != null && !certificateNumber.isBlank();
                p = base(account);
                p.put("certificate_type_code", service);
                if (issuance) {
                    name = "certificate_issued";
                    p.put("is_documents_complete", status.equals("APPROVED"));
                } else {
                    name = "application_status_changed";
                    p.put("lifecycle_event", switch (type) {
                        case "CERTIFICATE_TRANSITIONED" -> "transitioned";
                        case "CERTIFICATE_UPDATED" -> "updated";
                        case "CERTIFICATE_SUSPENDED" -> "suspended";
                        case "CERTIFICATE_REVOKED" -> "revoked";
                        case "CERTIFICATE_REINSTATED" -> "reinstated";
                        default -> "other";
                    });
                    p.put("status", switch (status) {
                        case "IN_PROGRESS" -> "in_progress";
                        case "PAYMENT_SETUP_PENDING" -> "payment_setup_pending";
                        case "REJECTED" -> "rejected";
                        case "SUSPENDED" -> "suspended";
                        case "REVOKED" -> "revoked";
                        case "APPROVED" -> "approved";
                        default -> "other";
                    });
                    String userId = text(m, "userId");
                    p.put("moved_by", "kafka-consumer".equals(userId) ? "payment" : (userId != null ? "officer" : "other"));
                }
            }
            default -> {
                return List.of();
            }
        }
        if (applicationNumber != null) {
            p.put("application_key", Uuid5.of(applicationKeyNamespace, applicationNumber).toString());
        } else {
            return List.of();
        }
        return List.of(envelope(name, sourceKey, Instant.ofEpochMilli(ts), p));
    }

    // ---- billing-create-payment ---------------------------------------------------------------

    private List<ObjectNode> mapPayment(JsonNode m) {
        if (!"PAYMENT_CREATE".equals(text(m, "eventType"))) {
            return List.of();
        }
        String account = text(m, "tenantId");
        JsonNode data = m.path("data");
        String paymentId = text(data, "id");
        String status = upper(text(data, "paymentStatus"));
        if (account == null || paymentId == null) {
            return List.of();
        }
        boolean completed = Set.of("DEPOSITED", "RECONCILED", "NEW").contains(status);
        boolean cancelled = Set.of("CANCELLED", "DISHONOURED").contains(status);
        if (!completed && !cancelled) {
            return List.of();
        }
        long eventTime = m.path("eventTime").asLong(0);
        Instant when = eventTime > 0 ? Instant.ofEpochMilli(eventTime) : Instant.now();
        List<ObjectNode> out = new ArrayList<>();
        for (JsonNode detail : data.path("paymentDetails")) {
            String business = text(detail, "businessServiceCode");
            String consumerCode = text(detail.path("bill"), "consumerCode");
            boolean wanted = matchPayments || licenceCodes.contains("*") || licenceCodes.contains(business);
            if (business == null || consumerCode == null || !wanted) {
                continue;
            }
            ObjectNode p = base(account);
            p.put("business_service_code", business);
            if (completed) {
                p.put("payment_mode", (status.equals("DEPOSITED") || status.equals("RECONCILED")) ? "online" : "offline");
            }
            p.put("application_key", Uuid5.of(applicationKeyNamespace, consumerCode).toString());
            String name = completed ? "payment_completed" : "payment_cancelled";
            out.add(envelope(name, paymentId + "|" + status + "|" + consumerCode, when, p));
        }
        return out;
    }

    // ---- account service: account-create-tenant / -update-tenant / -delete-tenant ------------------
    // The account service's message:
    // {"eventType":"CREATE|UPDATE|DELETE","tenantId":"<account code>","eventTime":<ms>,"userId":..,"traceId":..,
    //  "data":{"tenantId":"<internal id>","tenantCode":..,"name":..,"email":..,"isActive":..}}
    // Every UPDATE carries the account's current isActive (a rename sends it too). Name, email, user and the
    // internal id are not kept.

    private List<ObjectNode> mapAccount(JsonNode m) {
        String type = upper(text(m, "eventType"));
        JsonNode data = m.path("data");
        String account = firstText(m, "tenantId");
        if (account == null) {
            account = text(data, "tenantCode");
        }
        long ts = m.path("eventTime").asLong(0);
        if (account == null || ts == 0) {
            return List.of();
        }
        String name = switch (type) {
            case "CREATE" -> "account_created";
            case "DELETE" -> "account_deleted";
            case "UPDATE" -> data.path("isActive").isBoolean() ? "account_status_changed" : null;
            default -> null;
        };
        if (name == null) {
            return List.of();
        }
        ObjectNode p = base(account);
        if (name.equals("account_status_changed")) {
            p.put("is_active", data.path("isActive").asBoolean());
        }
        String id = text(data, "tenantId");
        return List.of(envelope(name, (id != null ? id : account) + "|" + type + "|" + ts, Instant.ofEpochMilli(ts), p));
    }

    // ---- helpers ------------------------------------------------------------------------------

    private ObjectNode base(String account) {
        ObjectNode p = json.createObjectNode();
        p.put("account_id", ACCOUNT_FORMAT.matcher(account).matches() ? account : "unknown_account");
        return p;
    }

    private ObjectNode envelope(String name, String sourceKey, Instant when, ObjectNode props) {
        props.put("schema_version", 1);
        props.put("partner_id", settings.partnerId);
        props.put("instance_id", settings.instanceId);
        props.put("environment", settings.environment);
        props.put("product_version", settings.productVersion);
        props.put("producer", "telemetry_cleaner");
        props.put("count", 1);
        props.put("$process_person_profile", false);
        props.put("$geoip_disable", true); // no location from the sender's IP: server events have no use for it
        ObjectNode e = json.createObjectNode();
        e.put("event", name);
        e.put("distinct_id", "instance:" + settings.instanceId);
        e.put("uuid", Uuid5.of(Uuid5.CONTRACT_NAMESPACE, name + "|" + settings.instanceId + "|" + sourceKey).toString());
        e.put("timestamp", ISO.format(when.truncatedTo(ChronoUnit.MILLIS)));
        e.set("properties", props);
        return e;
    }

    private static boolean passesAllowList(ObjectNode e) {
        Set<String> allowed = ALLOWED.get(e.path("event").asText());
        if (allowed == null) {
            return false;
        }
        var names = e.path("properties").fieldNames();
        while (names.hasNext()) {
            String f = names.next();
            if (!allowed.contains(f) && !COMMON.contains(f)) {
                return false;
            }
        }
        return true;
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return (v == null || v.isNull() || v.asText().isBlank()) ? null : v.asText();
    }

    private static String firstText(JsonNode n, String... fields) {
        for (String f : fields) {
            String v = text(n, f);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static String upper(String s) {
        return s == null ? "" : s.toUpperCase(Locale.ROOT);
    }
}
