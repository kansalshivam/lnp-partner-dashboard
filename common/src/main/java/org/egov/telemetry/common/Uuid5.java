package org.egov.telemetry.common;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * Name-based UUID version 5 (RFC 9562 §5.5): SHA-1 of namespace bytes + name bytes.
 * The same namespace and name always give the same UUID, which is what makes a resent
 * or reprocessed event carry the same ID.
 */
public final class Uuid5 {

    /** Fixed namespace for event IDs. Changing it would give every event a new ID. */
    public static final UUID EVENT_NAMESPACE = UUID.fromString("b4eb1aa8-8861-4ef6-89a3-efa286877864");

    private Uuid5() {
    }

    public static UUID of(UUID namespace, String name) {
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(toBytes(namespace));
            sha1.update(name.getBytes(StandardCharsets.UTF_8));
            byte[] hash = sha1.digest();
            hash[6] &= 0x0f;
            hash[6] |= 0x50; // version 5
            hash[8] &= 0x3f;
            hash[8] |= (byte) 0x80; // IETF variant
            ByteBuffer buffer = ByteBuffer.wrap(hash, 0, 16);
            return new UUID(buffer.getLong(), buffer.getLong());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 not available", e);
        }
    }

    /** Namespace for application keys, derived from the per-instance secret (never leaves the instance). */
    public static UUID secretNamespace(String instanceSecret) {
        return of(EVENT_NAMESPACE, "application-key|" + instanceSecret);
    }

    private static byte[] toBytes(UUID uuid) {
        return ByteBuffer.allocate(16)
                .putLong(uuid.getMostSignificantBits())
                .putLong(uuid.getLeastSignificantBits())
                .array();
    }
}
