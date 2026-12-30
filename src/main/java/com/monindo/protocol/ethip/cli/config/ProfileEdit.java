package com.monindo.protocol.ethip.cli.config;

import com.monindo.protocol.ethip.cli.CliException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.snakeyaml.engine.v2.common.FlowStyle;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.Node;
import org.snakeyaml.engine.v2.nodes.NodeTuple;
import org.snakeyaml.engine.v2.nodes.ScalarNode;

/**
 * Changes the values of a site profile in the text of its file: every other character stays, with the comments and the
 * order of the keys. The result is read again and compared, so a form that this class does not know gives no result
 * and never a wrong file.
 */
final class ProfileEdit {

    /** One replacement, with places in code points. */
    private record Piece(int from, int to, String text) {
    }

    private final String text;
    private final List<Piece> pieces = new ArrayList<>();
    private final StringBuilder end = new StringBuilder();

    private ProfileEdit(String text) {
        this.text = text;
    }

    /**
     * The text of the file with new values.
     *
     * @param text the text of the file
     * @param now the values of the file
     * @param next the values that it must have
     * @return the new text, or empty when the file has a form that needs a new file
     */
    static Optional<String> apply(String text, SiteProfile now, SiteProfile next) {
        try {
            Optional<MappingNode> root = Yaml.nodes(text, now.name());
            if (root.isPresent() && root.get().getFlowStyle() == FlowStyle.FLOW) {
                return Optional.empty();
            }
            String done = new ProfileEdit(text).edit(root.orElse(null), now, next);
            return SiteProfile.read(next.name(), done, next.name()).equals(next) ? Optional.of(done)
                    : Optional.empty();
        } catch (CliException | IndexOutOfBoundsException e) {
            return Optional.empty();
        }
    }

    private String edit(MappingNode root, SiteProfile now, SiteProfile next) {
        Map<String, NodeTuple> keys = tuples(root);
        scalar(keys, "description", now.description(), next.description());
        scalar(keys, "broadcast", now.broadcast(), next.broadcast());
        scalar(keys, "originator", now.originator(), next.originator());
        scalar(keys, "timeout", now.timeout(), next.timeout());
        if (now.readOnly() != next.readOnly()) {
            put(keys.get("read-only"), "read-only", next.readOnly() ? "true" : null, "", end);
        }
        if (!now.devices().equals(next.devices())) {
            devices(keys.get("devices"), now, next);
        }
        StringBuilder out = new StringBuilder();
        int at = 0;
        pieces.sort(Comparator.comparingInt(Piece::from));
        for (Piece p : pieces) {
            out.append(cut(at, p.from())).append(p.text());
            at = p.to();
        }
        out.append(cut(at, text.codePointCount(0, text.length())));
        if (!end.isEmpty() && !out.isEmpty() && out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
        return out.append(end).toString();
    }

    private void scalar(Map<String, NodeTuple> keys, String key, Optional<String> now, Optional<String> next) {
        if (!now.equals(next)) {
            put(keys.get(key), key, next.map(SiteProfile::quote).orElse(null), "", end);
        }
    }

    /** Replaces a value, removes its line, or adds a line. */
    private void put(NodeTuple old, String key, String value, String indent, StringBuilder added) {
        if (old == null) {
            if (value != null) {
                added.append(indent).append(key).append(": ").append(value).append('\n');
            }
        } else if (value == null) {
            pieces.add(line(old));
        } else {
            pieces.add(new Piece(start(old.getValueNode()), stop(old.getValueNode()), value));
        }
    }

    private void devices(NodeTuple old, SiteProfile now, SiteProfile next) {
        Map<String, String> wanted = new TreeMap<>(next.devices());
        boolean block = old != null && old.getValueNode() instanceof MappingNode m && !m.getValue().isEmpty()
                && m.getFlowStyle() == FlowStyle.BLOCK;
        if (!block || wanted.isEmpty()) {
            if (old != null) {
                pieces.add(line(old));
            }
            if (!wanted.isEmpty()) {
                end.append("devices:\n");
                wanted.forEach((k, v) -> end.append("  ").append(SiteProfile.quote(k)).append(": ")
                        .append(SiteProfile.quote(v)).append('\n'));
            }
            return;
        }
        Map<String, NodeTuple> rows = tuples((MappingNode) old.getValueNode());
        NodeTuple last = null;
        for (Map.Entry<String, NodeTuple> e : rows.entrySet()) {
            String value = wanted.remove(e.getKey());
            last = e.getValue();
            if (!java.util.Objects.equals(value, now.devices().get(e.getKey()))) {
                put(last, e.getKey(), value == null ? null : SiteProfile.quote(value), "", end);
            }
        }
        if (!wanted.isEmpty() && last != null) {
            int column = last.getKeyNode().getStartMark().orElseThrow().getColumn();
            StringBuilder rest = new StringBuilder();
            wanted.forEach((k, v) -> put(null, SiteProfile.quote(k), SiteProfile.quote(v), " ".repeat(column), rest));
            int after = line(last).to();
            boolean open = after > 0 && !cut(after - 1, after).equals("\n");
            // After the piece of the last row, when that row goes away: the sort is stable.
            pieces.add(new Piece(after, after, (open ? "\n" : "") + rest));
        }
    }

    /** The lines of a key and its value, to the start of the next line. */
    private Piece line(NodeTuple t) {
        int from = start(t.getKeyNode()) - t.getKeyNode().getStartMark().orElseThrow().getColumn();
        int length = text.codePointCount(0, text.length());
        int to = Math.max(stop(t.getValueNode()), start(t.getValueNode()));
        // The end of a block mapping is already at the start of a line, after the comments that follow it.
        if (!(t.getValueNode() instanceof ScalarNode)) {
            to = lastScalar(t.getValueNode());
        }
        while (to < length && !cut(to, to + 1).equals("\n")) {
            to++;
        }
        return new Piece(from, Math.min(length, to + 1), "");
    }

    private static int lastScalar(Node n) {
        return n instanceof MappingNode m && !m.getValue().isEmpty() ? lastScalar(m.getValue().getLast().getValueNode())
                : stop(n);
    }

    private static Map<String, NodeTuple> tuples(MappingNode m) {
        Map<String, NodeTuple> out = new LinkedHashMap<>();
        if (m != null) {
            m.getValue().forEach(t -> out.put(((ScalarNode) t.getKeyNode()).getValue(), t));
        }
        return out;
    }

    private static int start(Node n) {
        return n.getStartMark().orElseThrow().getIndex();
    }

    private static int stop(Node n) {
        return n.getEndMark().orElseThrow().getIndex();
    }

    private String cut(int from, int to) {
        return text.substring(text.offsetByCodePoints(0, from), text.offsetByCodePoints(0, to));
    }
}
