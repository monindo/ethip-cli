package com.monindo.protocol.ethip.cli.snapshot;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a device held at one time: its identity and its tags with their values.
 *
 * @param time when it was taken, ISO-8601
 * @param device the device, as the user named it
 * @param identity the identity fields
 * @param tags the tags
 * @param tagError why the tags could not be read, or {@code null}; {@code tags} is then empty and says nothing
 *     about the device
 */
public record Snapshot(String time, String device, Map<String, Object> identity, List<Tag> tags,
        String tagError) {

    /** The schema of the file. */
    public static final String SCHEMA = "ethip-cli/snapshot/1";

    /**
     * One tag.
     *
     * @param name the tag name
     * @param type the data type, or {@code STRUCT}
     * @param count 1, or 0 for an array of unknown size
     * @param value the value in JSON form, or {@code null} when it was not read
     */
    public record Tag(String name, String type, int count, Object value) {
    }

    /** Copies the collections. */
    public Snapshot {
        identity = Collections.unmodifiableMap(new LinkedHashMap<>(identity));
        tags = List.copyOf(tags);
    }

    /** The document. */
    public Map<String, Object> toMap() {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("schema", SCHEMA);
        doc.put("time", time);
        doc.put("device", device);
        doc.put("identity", identity);
        List<Object> list = new ArrayList<>();
        for (Tag t : tags) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t.name());
            m.put("type", t.type());
            m.put("count", t.count() == 0 ? null : t.count());
            m.put("value", t.value());
            list.add(m);
        }
        doc.put("tags", list);
        doc.put("tagError", tagError);
        return doc;
    }

    /** The file content. */
    public String toJson() {
        return Json.write(toMap(), true) + "\n";
    }

    /** Reads a file. */
    public static Snapshot read(Path file) {
        Map<String, Object> doc;
        try {
            doc = JsonReader.readObject(SecureFiles.read(file, Limits.FILE_BYTES));
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, file + ": " + SecureFiles.reason(e));
        } catch (JsonException e) {
            throw new CliException(ExitCode.USAGE, file + ": not valid JSON: " + e.getMessage());
        }
        if (!SCHEMA.equals(doc.get("schema")) || !(doc.get("identity") instanceof Map<?, ?> identity)
                || !(doc.get("tags") instanceof List<?> list)) {
            throw new CliException(ExitCode.USAGE, file + ": not a " + SCHEMA + " document");
        }
        Map<String, Object> id = new LinkedHashMap<>();
        identity.forEach((k, v) -> id.put(String.valueOf(k), v));
        List<Tag> tags = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m && m.get("name") instanceof String name
                    && m.get("type") instanceof String type)) {
                throw new CliException(ExitCode.USAGE, file + ": a tag has no name or type");
            }
            tags.add(new Tag(name, type, m.get("count") == null ? 0 : 1, m.get("value")));
        }
        return new Snapshot(String.valueOf(doc.get("time")), String.valueOf(doc.get("device")), id, tags,
                doc.get("tagError") instanceof String error ? error : null);
    }
}
