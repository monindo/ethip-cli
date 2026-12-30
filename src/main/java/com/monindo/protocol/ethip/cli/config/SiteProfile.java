package com.monindo.protocol.ethip.cli.config;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The settings of one site, from {@code <config>/sites/<name>.yaml}.
 *
 * @param name the name of the profile
 * @param broadcast the broadcast address of the subnet
 * @param originator {@code vendor:serial}
 * @param timeout the request timeout
 * @param readOnly whether the profile refuses every change
 * @param devices the device aliases
 * @param writable the {@code device/name} entries that an agent may write
 * @param description one line about the site
 */
public record SiteProfile(String name, Optional<String> broadcast, Optional<String> originator,
        Optional<String> timeout, boolean readOnly, Map<String, String> devices, List<String> writable,
        Optional<String> description) {

    /** The most characters of a description. */
    public static final int MAX_DESCRIPTION = 200;

    /** Checks and copies the values. */
    public SiteProfile {
        Objects.requireNonNull(name, "name");
        devices = Map.copyOf(devices);
        writable = List.copyOf(writable);
        description.ifPresent(d -> {
            if (d.isBlank() || d.length() > MAX_DESCRIPTION || d.codePoints().anyMatch(SiteProfile::control)) {
                throw new CliException(ExitCode.USAGE, "a description is one line of 1 to " + MAX_DESCRIPTION
                        + " characters, without control characters");
            }
        });
    }

    private static boolean control(int c) {
        return Character.isISOControl(c) || c == 0x2028 || c == 0x2029;
    }

    /** Reads a profile from the text of its file. */
    public static SiteProfile read(String name, String text, String file) {
        Yaml.YamlMap m = Yaml.readMap(text, file);
        Map<String, String> devices = new java.util.LinkedHashMap<>();
        m.map("devices").ifPresent(d -> {
            for (String key : d.keys()) {
                devices.put(key, d.value(key).orElseThrow().text());
            }
        });
        java.util.List<String> writable = new java.util.ArrayList<>();
        m.map("mcp").ifPresent(mcp -> {
            for (Yaml.YamlValue v : mcp.list("writable")) {
                writable.add(v.text());
            }
            mcp.noOtherKeys();
        });
        SiteProfile p = new SiteProfile(name, m.text("broadcast"), m.text("originator"), m.text("timeout"),
                m.bool("read-only").orElse(false), devices, writable, m.text("description"));
        m.noOtherKeys();
        return p;
    }

    /** The YAML text of the profile. */
    public String write() {
        StringBuilder sb = new StringBuilder();
        description.ifPresent(v -> sb.append("description: ").append(quote(v)).append('\n'));
        broadcast.ifPresent(v -> sb.append("broadcast: ").append(quote(v)).append('\n'));
        originator.ifPresent(v -> sb.append("originator: ").append(quote(v)).append('\n'));
        timeout.ifPresent(v -> sb.append("timeout: ").append(quote(v)).append('\n'));
        if (readOnly) {
            sb.append("read-only: true\n");
        }
        if (!devices.isEmpty()) {
            sb.append("devices:\n");
            new java.util.TreeMap<>(devices).forEach((k, v) -> sb.append("  ").append(quote(k)).append(": ")
                    .append(quote(v)).append('\n'));
        }
        if (!writable.isEmpty()) {
            sb.append("mcp:\n  writable:\n");
            writable.forEach(w -> sb.append("    - ").append(quote(w)).append('\n'));
        }
        return sb.toString();
    }

    static String quote(String v) {
        return '"' + v.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
