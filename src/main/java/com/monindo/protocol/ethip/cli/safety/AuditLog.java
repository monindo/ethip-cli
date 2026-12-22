package com.monindo.protocol.ethip.cli.safety;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.json.JsonException;
import com.monindo.protocol.ethip.cli.json.JsonReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Reads the audit trail. */
public final class AuditLog {

    private AuditLog() {
    }

    /**
     * The lines of the current file and of the file before it, oldest first. A line that does not read is left out.
     *
     * @param file the current file of the trail
     * @return the lines
     */
    public static List<Map<String, Object>> read(Path file) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Path p : List.of(file.resolveSibling("audit.1.jsonl"), file)) {
            if (!Files.exists(p)) {
                continue;
            }
            String text;
            try {
                text = SecureFiles.read(p, Math.toIntExact(Limits.AUDIT_BYTES));
            } catch (IOException e) {
                throw new CliException(ExitCode.INTERNAL, p + ": " + SecureFiles.reason(e));
            }
            text.lines().forEach(line -> {
                try {
                    out.add(JsonReader.readObject(line));
                } catch (JsonException e) {
                    // A line cut by a stop of the program is left out.
                }
            });
        }
        return out;
    }
}
