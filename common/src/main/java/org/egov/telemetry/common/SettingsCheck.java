package org.egov.telemetry.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Start-up check of settings. Collects every problem and fails once, naming each variable, so an install with a
 * missing or wrong value stops at start-up instead of sending events the contract would reject.
 * The identity rules are the contract's (envelope.v1.json).
 */
public final class SettingsCheck {

    /** partner_id / instance_id rule from the contract. */
    public static final Pattern ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}$");
    /** environment values from the contract. */
    public static final Set<String> ENVIRONMENTS = Set.of("production", "uat", "sandbox");

    private final String service;
    private final List<String> problems = new ArrayList<>();

    public SettingsCheck(String service) {
        this.service = service;
    }

    public SettingsCheck required(String name, String value) {
        if (value == null || value.isBlank()) {
            problems.add(name + " is required");
        }
        return this;
    }

    public SettingsCheck id(String name, String value) {
        if (value != null && !value.isBlank() && !ID.matcher(value).matches()) {
            problems.add(name + " must be lower-case letters, digits and '-' (2 to 63 characters), got '" + value + "'");
        }
        return this;
    }

    public SettingsCheck environment(String name, String value) {
        if (value != null && !value.isBlank() && !ENVIRONMENTS.contains(value)) {
            problems.add(name + " must be one of " + ENVIRONMENTS + ", got '" + value + "'");
        }
        return this;
    }

    public SettingsCheck maxLength(String name, String value, int max) {
        if (value != null && value.length() > max) {
            problems.add(name + " must be at most " + max + " characters");
        }
        return this;
    }

    public SettingsCheck that(boolean ok, String problem) {
        if (!ok) {
            problems.add(problem);
        }
        return this;
    }

    public List<String> problems() {
        return List.copyOf(problems);
    }

    /** Throws if anything was wrong. */
    public void done() {
        if (!problems.isEmpty()) {
            throw new IllegalStateException(service + " settings are not valid:\n  - " + String.join("\n  - ", problems));
        }
    }
}
