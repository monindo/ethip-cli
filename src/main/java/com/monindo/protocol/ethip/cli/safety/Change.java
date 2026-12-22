package com.monindo.protocol.ethip.cli.safety;

import java.util.Objects;

/**
 * One change that a command sends.
 *
 * @param device the device, as the user named it
 * @param service the CIP service or operation, for example {@code write-tag}
 * @param target what is changed, for example a tag name
 * @param before the value before, in JSON form, or {@code null} when it was not read
 * @param value the value sent, in JSON form, or {@code null}
 */
public record Change(String device, String service, String target, Object before, Object value) {

    /** Checks the values. */
    public Change {
        Objects.requireNonNull(device, "device");
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(target, "target");
    }
}
