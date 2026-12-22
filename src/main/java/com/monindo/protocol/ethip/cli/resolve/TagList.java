package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.json.Json;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import com.monindo.protocol.ethip.cli.output.Csv;
import com.monindo.protocol.ethip.cli.output.Text;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A list of tags, as CSV ({@code name,type,count}) or JSON ({@code ethip-cli/tags/1}). The type is a data type such
 * as {@code DINT}, or {@code STRUCT}. The count is the number of elements, empty when it is not known.
 *
 * @param tags the tags in the order of the file
 * @param problems what is wrong, with the line or entry
 */
public record TagList(List<Entry> tags, List<String> problems) {

    /** The schema of the JSON form. */
    public static final String SCHEMA = "ethip-cli/tags/1";

    /** One tag; {@code count} is 0 when it is not known. */
    public record Entry(String name, String type, int count) {
    }

    /** Copies the lists. */
    public TagList {
        tags = List.copyOf(tags);
        problems = List.copyOf(problems);
    }

    /** Reads a file; a JSON file starts with <code>{</code>. */
    public static TagList read(Path file) {
        String text;
        try {
            text = SecureFiles.read(file, Limits.FILE_BYTES);
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, file + ": " + SecureFiles.reason(e));
        }
        return text.stripLeading().startsWith("{") ? json(text, file.toString()) : csv(text);
    }

    private static TagList csv(String text) {
        List<Entry> tags = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<String> lines = text.lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank() || i == 0 && line.strip().startsWith("name,")) {
                continue;
            }
            String where = "line " + (i + 1);
            List<String> f;
            try {
                f = Csv.parse(line);
            } catch (IllegalArgumentException e) {
                problems.add(where + ": " + e.getMessage());
                continue;
            }
            if (f.size() < 2 || f.size() > 3) {
                problems.add(where + ": expected name,type,count");
                continue;
            }
            add(tags, problems, seen, where, f.get(0), f.get(1), f.size() < 3 ? "" : f.get(2));
        }
        return new TagList(tags, problems);
    }

    private static TagList json(String text, String file) {
        List<Entry> tags = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Map<String, Object> doc;
        try {
            doc = JsonReader.readObject(text);
        } catch (JsonException e) {
            throw new CliException(ExitCode.USAGE, file + ": not valid JSON: " + e.getMessage());
        }
        if (!SCHEMA.equals(doc.get("schema")) || !(doc.get("tags") instanceof List<?> list)) {
            throw new CliException(ExitCode.USAGE, file + ": not a " + SCHEMA + " document");
        }
        for (int i = 0; i < list.size(); i++) {
            String where = "entry " + (i + 1);
            if (list.get(i) instanceof Map<?, ?> m && m.get("name") instanceof String name
                    && m.get("type") instanceof String type) {
                Object count = m.get("count");
                add(tags, problems, seen, where, name, type, count == null ? "" : String.valueOf(count));
            } else {
                problems.add(where + ": expected an object with name and type");
            }
        }
        return new TagList(tags, problems);
    }

    private static void add(List<Entry> tags, List<String> problems, Set<String> seen, String where, String name,
            String type, String count) {
        try {
            new TagName(name).segments();
        } catch (IllegalArgumentException e) {
            problems.add(where + ": not a tag name: " + Text.oneLine(name));
            return;
        }
        String t = com.monindo.protocol.ethip.cli.Ascii.lower(type).equals("struct") ? "STRUCT" : null;
        if (t == null) {
            try {
                t = Values.type(type).name();
            } catch (CliException e) {
                problems.add(where + ": unknown data type " + Text.oneLine(type));
                return;
            }
        }
        int n = 0;
        if (!count.isBlank()) {
            n = ClassNames.number(count.strip(), 0xFFFF).orElse(-1);
            if (n < 0) {
                problems.add(where + ": the count is not a number from 0 to 65535");
                return;
            }
        }
        if (!seen.add(com.monindo.protocol.ethip.cli.Ascii.lower(name))) {
            problems.add(where + ": the tag is already in the list: " + Text.oneLine(name));
            return;
        }
        tags.add(new Entry(name, t, n));
    }

    /** The CSV form. */
    public String toCsv() {
        StringBuilder sb = new StringBuilder("name,type,count\r\n");
        for (Entry e : tags) {
            sb.append(Csv.line(java.util.Arrays.asList(e.name(), e.type(), e.count() == 0 ? "" : e.count())));
        }
        return sb.toString();
    }

    /** The entries as JSON objects. */
    public List<Object> entries() {
        List<Object> out = new ArrayList<>();
        for (Entry e : tags) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", e.name());
            m.put("type", e.type());
            m.put("count", e.count() == 0 ? null : e.count());
            out.add(m);
        }
        return out;
    }

    /** The JSON document. */
    public String toJson() {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("schema", SCHEMA);
        doc.put("tags", entries());
        return Json.write(doc, true) + "\n";
    }
}
