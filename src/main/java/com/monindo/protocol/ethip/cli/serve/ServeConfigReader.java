package com.monindo.protocol.ethip.cli.serve;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.cli.Ascii;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SecureFiles;
import com.monindo.protocol.ethip.cli.config.Yaml;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.server.IpNetwork;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Reads a {@code serve} configuration. Each error says where it is. Relative paths are relative to the file. */
public final class ServeConfigReader {

    private static final Pattern IPV4 = Pattern.compile(
            "((25[0-5]|2[0-4][0-9]|1?[0-9]?[0-9])\\.){3}(25[0-5]|2[0-4][0-9]|1?[0-9]?[0-9])");
    private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");
    private static final Duration MAX_SCRIPT = Duration.ofSeconds(50);

    private final Path base;
    private final Set<String> names = new HashSet<>();

    private ServeConfigReader(Path base) {
        this.base = base;
    }

    /** Reads the file. */
    public static ServeConfig read(Path file) {
        String text;
        try {
            text = SecureFiles.read(file, Limits.MAX_CONFIG_BYTES);
        } catch (IOException e) {
            throw new CliException(ExitCode.USAGE, file + ": " + SecureFiles.reason(e));
        }
        Path parent = file.toAbsolutePath().getParent();
        return new ServeConfigReader(parent).config(Yaml.readMap(text, file.toString()));
    }

    private ServeConfig config(Yaml.YamlMap m) {
        DeviceIdentity identity = identity(required(m, "device"));
        Yaml.YamlMap network = required(m, "network");
        String bind = network.text("bind").orElseThrow(() -> network.error("'bind' is missing"));
        InetSocketAddress at = new InetSocketAddress(literal(bind, network),
                network.integer("port", 0, 65535).orElse(44818));
        network.noOtherKeys();
        List<IpNetwork> allow = new ArrayList<>();
        AtomicBoolean extra = new AtomicBoolean();
        m.map("writes").ifPresent(w -> {
            extra.set(w.bool("accept-extra-data").orElse(false));
            for (Yaml.YamlValue v : w.list("allow-from")) {
                allow.add(network(v));
            }
            w.noOtherKeys();
        });
        Optional<Path> state = m.text("state-dir").map(this::path);
        List<ServeConfig.Item> items = new ArrayList<>();
        for (Yaml.YamlValue v : m.list("tags")) {
            items.add(tag(v.map()));
        }
        for (Yaml.YamlValue v : m.list("assemblies")) {
            items.add(assembly(v.map()));
        }
        m.noOtherKeys();
        if (items.isEmpty() || items.size() > Limits.MAX_SERVE_ITEMS) {
            throw m.error("give 1 to " + Limits.MAX_SERVE_ITEMS + " tags and assemblies");
        }
        for (ServeConfig.Item i : items) {
            i.statusTag().ifPresent(s -> {
                if (!names.add(Ascii.lower(s))) {
                    throw m.error("the status-tag " + s + " is the name of another tag");
                }
            });
        }
        return new ServeConfig(identity, at, allow, extra.get(), state, items);
    }

    private static Yaml.YamlMap required(Yaml.YamlMap m, String key) {
        return m.map(key).orElseThrow(() -> m.error("'" + key + "' is missing"));
    }

    private static DeviceIdentity identity(Yaml.YamlMap d) {
        int vendor = d.integer("vendor-id", 0, 0xFFFF).orElseThrow(() -> d.error("'vendor-id' is missing: give your "
                + "ODVA vendor id"));
        int type = d.integer("device-type", 0, 0xFFFF).orElse(12);
        int code = d.integer("product-code", 0, 0xFFFF).orElse(1);
        String[] revision = d.text("revision").orElse("1.0").split("\\.", -1);
        int serial = d.integer("serial", 0, Integer.MAX_VALUE).orElseThrow(() -> d.error("'serial' is missing"));
        String name = d.text("name").orElse("ethip serve");
        d.noOtherKeys();
        try {
            if (revision.length != 2) {
                throw new IllegalArgumentException("the revision is major.minor");
            }
            return new DeviceIdentity(vendor, type, code, Integer.parseInt(revision[0]),
                    Integer.parseInt(revision[1]), 0, serial, name, 3);
        } catch (IllegalArgumentException e) {
            throw d.error("device: " + e.getMessage());
        }
    }

    private ServeConfig.Item tag(Yaml.YamlMap m) {
        String name = m.text("name").orElseThrow(() -> m.error("'name' is missing"));
        try {
            new TagName(name).segments();
        } catch (IllegalArgumentException e) {
            throw m.error("not a tag name: " + name);
        }
        if (!names.add(Ascii.lower(name))) {
            throw m.error("the tag " + name + " is given twice");
        }
        CipType type;
        try {
            type = Values.type(m.text("type").orElseThrow(() -> m.error("'type' is missing")));
        } catch (CliException e) {
            throw m.error(e.getMessage());
        }
        int count = m.integer("count", 1, 4_000).orElse(1);
        return item(m, name, type, count, 0);
    }

    private ServeConfig.Item assembly(Yaml.YamlMap m) {
        int instance = m.integer("instance", 1, 0xFFFF).orElseThrow(() -> m.error("'instance' is missing"));
        int size = m.integer("size", 1, 500).orElseThrow(() -> m.error("'size' is missing"));
        String name = "assembly/" + instance;
        if (!names.add(name)) {
            throw m.error("assembly " + instance + " is given twice");
        }
        return item(m, name, null, size, instance);
    }

    private ServeConfig.Item item(Yaml.YamlMap m, String name, CipType type, int count, int instance) {
        boolean writable = m.bool("writable").orElse(false);
        Optional<ServeConfig.Source> source = m.map("source").map(s -> source(s, type));
        Optional<ServeConfig.OnWrite> onWrite = m.map("on-write").map(this::onWrite);
        Optional<String> status = m.text("status-tag");
        m.noOtherKeys();
        if (writable && source.filter(s -> !(s instanceof ServeConfig.Source.Static)).isPresent()) {
            throw m.error(name + ": a writable item takes no source, or a static one");
        }
        if (onWrite.isPresent() && !writable) {
            throw m.error(name + ": on-write needs writable: true");
        }
        if (status.isPresent() && source.isEmpty()) {
            throw m.error(name + ": status-tag needs a source");
        }
        return new ServeConfig.Item(name, type, count, instance, writable, source, onWrite, status);
    }

    private ServeConfig.Source source(Yaml.YamlMap s, CipType type) {
        ServeConfig.Source out;
        if (s.has("value")) {
            out = new ServeConfig.Source.Static(s.list("value").stream().map(Yaml.YamlValue::text).toList());
        } else if (s.has("exec")) {
            out = new ServeConfig.Source.Exec(argv(s, "exec"), period(s), timeout(s));
        } else if (s.has("file")) {
            out = new ServeConfig.Source.FileRead(path(s.text("file").orElseThrow()), period(s));
        } else if (s.has("http")) {
            URI uri;
            try {
                uri = URI.create(s.text("http").orElseThrow());
            } catch (IllegalArgumentException e) {
                throw s.error("not a URL");
            }
            if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme()) || uri.getHost() == null) {
                throw s.error("an http source needs an http or https URL");
            }
            Optional<String> pointer = s.text("pointer");
            if (pointer.filter(p -> !JsonPointer.valid(p)).isPresent()) {
                throw s.error("'pointer' is a JSON pointer, for example /sensors/0/value");
            }
            out = new ServeConfig.Source.Http(uri, pointer, period(s), timeout(s));
        } else if (s.has("stdin")) {
            s.bool("stdin");
            out = new ServeConfig.Source.Stdin();
        } else if (s.has("generator")) {
            if (type == null) {
                throw s.error("an assembly has no generator");
            }
            String wanted = s.text("generator").orElseThrow();
            ServeConfig.Generator kind = java.util.Arrays.stream(ServeConfig.Generator.values())
                    .filter(g -> Ascii.lower(g.name()).equals(wanted)).findFirst()
                    .orElseThrow(() -> s.error("'generator' is sine, ramp, random or toggle"));
            double min = number(s, "min", 0);
            double max = number(s, "max", type == CipType.BOOL ? 1 : 100);
            if (!(min <= max)) {
                throw s.error("min is above max");
            }
            out = new ServeConfig.Source.Generated(kind, min, max, s.integer("steps", 2, 100_000).orElse(20),
                    period(s));
        } else {
            throw s.error("a source has one of value, exec, file, http, stdin, generator");
        }
        s.noOtherKeys();
        return out;
    }

    private ServeConfig.OnWrite onWrite(Yaml.YamlMap m) {
        List<String> argv = argv(m, "exec");
        Duration timeout = timeout(m);
        String failure = m.text("on-failure").orElse("revert");
        m.noOtherKeys();
        if (!failure.equals("revert") && !failure.equals("keep")) {
            throw m.error("'on-failure' is revert or keep");
        }
        return new ServeConfig.OnWrite(argv, timeout, failure.equals("revert"));
    }

    private List<String> argv(Yaml.YamlMap m, String key) {
        List<String> argv = m.list(key).stream().map(Yaml.YamlValue::text).toList();
        if (argv.isEmpty()) {
            throw m.error("'" + key + "' is the program and its arguments, as a list");
        }
        List<String> out = new ArrayList<>(argv);
        out.set(0, path(argv.get(0)).toString());
        return out;
    }

    private static Duration period(Yaml.YamlMap m) {
        Duration d = duration(m, "every", Duration.ofSeconds(10));
        if (d.compareTo(Limits.MIN_SOURCE_PERIOD) < 0) {
            throw m.error("'every' is at least 1s");
        }
        return d;
    }

    private static Duration timeout(Yaml.YamlMap m) {
        Duration d = duration(m, "timeout", Duration.ofSeconds(5));
        if (d.isZero() || d.compareTo(MAX_SCRIPT) > 0) {
            throw m.error("'timeout' is from 1ms to 50s");
        }
        return d;
    }

    private static Duration duration(Yaml.YamlMap m, String key, Duration fallback) {
        Optional<String> text = m.text(key);
        return text.isEmpty() ? fallback : Durations.parse(text.get())
                .orElseThrow(() -> m.error("'" + key + "' is a duration, for example 30s"));
    }

    private static double number(Yaml.YamlMap m, String key, double fallback) {
        Optional<String> text = m.text(key);
        if (text.isEmpty()) {
            return fallback;
        }
        try {
            double d = Double.parseDouble(text.get());
            if (Double.isFinite(d)) {
                return d;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw m.error("'" + key + "' is a number");
    }

    private Path path(String text) {
        return base.resolve(text).normalize();
    }

    /** An address written as numbers: a name is never looked up. */
    private static InetAddress literal(String text, Yaml.YamlMap where) {
        InetAddress a = literal(text);
        if (a == null) {
            throw where.error("'" + text + "' is not an IP address");
        }
        return a;
    }

    private static InetAddress literal(String text) {
        if (!IPV4.matcher(text).matches() && !IPV6.matcher(text).matches()) {
            return null;
        }
        try {
            return InetAddress.getByName(text);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private static IpNetwork network(Yaml.YamlValue v) {
        String text = v.text();
        int slash = text.indexOf('/');
        InetAddress a = literal(slash < 0 ? text : text.substring(0, slash));
        if (a != null) {
            int bits = a.getAddress().length * 8;
            try {
                return new IpNetwork(a, slash < 0 ? bits : Integer.parseInt(text.substring(slash + 1)));
            } catch (IllegalArgumentException e) {
                throw v.error("not a network: " + text);
            }
        }
        throw v.error("'allow-from' holds addresses or networks, for example 192.0.2.0/24");
    }
}
