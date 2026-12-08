package org.egov.telemetry.dashboard;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Reads the .sql files: queries/ (the figures) and posthog/ (the stored copies). A file may start with
 * {@code -- name: value} lines; those and all other comments are taken out before the text goes to PostHog.
 */
final class QueryFiles {

    private static final Pattern PART = Pattern.compile("\\{([a-z_]+)}");
    private static final Pattern BUSINESS_DAYS = Pattern.compile("\\{business_days: (.+?) to (.+?)}");

    private QueryFiles() {
    }

    record SqlFile(String name, String text) {

        /** The value of a {@code -- key: value} line, or null. */
        String header(String key) {
            Matcher m = Pattern.compile("(?m)^-- " + key + ": (.+)$").matcher(text);
            return m.find() ? m.group(1).trim() : null;
        }

        /** The query on one line, without comments. */
        String sql() {
            return text.replaceAll("--[^\\n]*", "").replaceAll("\\s+", " ").trim();
        }
    }

    static SqlFile read(String path) {
        return read(new ClassPathResource(path));
    }

    /** Every .sql file in a folder, in name order. */
    static List<SqlFile> folder(String path) {
        try {
            Resource[] found = new PathMatchingResourcePatternResolver().getResources("classpath:" + path + "/*.sql");
            return Arrays.stream(found).map(QueryFiles::read).sorted(Comparator.comparing(SqlFile::name)).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Puts queries/parts/name.sql in place of {name}, and writes out {business_days: a to b}. */
    static String withParts(String sql) {
        Matcher m = PART.matcher(sql);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            ClassPathResource part = new ClassPathResource("queries/parts/" + m.group(1) + ".sql");
            // A name without a file is a setting: Figures fills it in for each request.
            m.appendReplacement(out, Matcher.quoteReplacement(part.exists() ? withParts(read(part).sql()) : m.group()));
        }
        m.appendTail(out);
        return BUSINESS_DAYS.matcher(out).replaceAll(d -> Matcher.quoteReplacement(businessDays(d.group(1), d.group(2))));
    }

    /** Monday to Friday days after the date of a, up to and including the date of b. Same day = 0; empty if either is. */
    private static String businessDays(String a, String b) {
        return ("if(A IS NULL OR B IS NULL, NULL, length(arrayFilter(d -> toDayOfWeek(d) < 6, "
                + "arrayMap(i -> addDays(toDate(A), i + 1), "
                + "range(toInt(greatest(dateDiff('day', toDate(A), toDate(B)), 0)))))))")
                .replaceAll("\\bA\\b", Matcher.quoteReplacement(a)).replaceAll("\\bB\\b", Matcher.quoteReplacement(b));
    }

    private static SqlFile read(Resource r) {
        try {
            return new SqlFile(r.getFilename(), r.getContentAsString(StandardCharsets.UTF_8).replace("\r", ""));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
