package com.monindo.protocol.ethip.cli;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.safety.Confirmer;
import com.monindo.protocol.ethip.server.AssemblyObject;
import com.monindo.protocol.ethip.server.EthipServer;
import com.monindo.protocol.ethip.server.WritePolicy;
import com.monindo.protocol.ethip.server.logix.StructureDefinition;
import com.monindo.protocol.ethip.server.logix.TagStore;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/** A device on loopback and a computer with its own directories, for command tests. */
public final class TestSite implements AutoCloseable {

    public final TagStore tags = new TagStore();
    public final AssemblyObject assembly = new AssemblyObject(100, 4);
    public final AtomicInteger resets = new AtomicInteger();
    public final List<String> questions = new ArrayList<>();
    public Optional<Boolean> answer = Optional.empty();
    public final Path directory;
    private final EthipServer server;
    private final Map<String, String> environment = new HashMap<>();
    private Path current;

    public TestSite(Path directory) {
        this.directory = directory;
        this.current = directory;
        environment.put("ETHIP_CONFIG_DIR", directory.resolve("config").toString());
        environment.put("ETHIP_STATE_DIR", directory.resolve("state").toString());
        tags.define("Counter", CipType.DINT);
        tags.define("Speed", CipType.REAL);
        tags.define("Run", CipType.BOOL);
        tags.define("Arr", CipType.INT, 4);
        tags.define("Text", StructureDefinition.STRING, 1);
        tags.define("Program:Main.Level", CipType.DINT);
        tags.set("Counter", TagValue.of(CipType.DINT, 7));
        server = EthipServer.builder().bindAddress(new InetSocketAddress("127.0.0.1", 0))
                .identity(new DeviceIdentity(1, 14, 54, 20, 11, 0, 99, "Test PLC", 3))
                .tags(tags).assembly(assembly)
                .policy(WritePolicy.builder().allowAllTags().allowAssembly(100).allowReset().build())
                .onReset(resets::incrementAndGet).build();
        server.start();
    }

    /** The device as the command line names it. */
    public String device() {
        return "127.0.0.1:" + server.address().getPort();
    }

    /** The current directory of the next runs. */
    public TestSite directory(Path path) {
        current = path;
        return this;
    }

    /** Sets an environment variable of the next runs. */
    public TestSite environment(String name, String value) {
        environment.put(name, value);
        return this;
    }

    /** The home directory of this computer. */
    public Path home() {
        return directory;
    }

    /** Runs a command on this computer. */
    public CliRun run(String... args) {
        return run(false, args);
    }

    /** Runs a command as if a person reads its output on a terminal. */
    public CliRun onTerminal(String... args) {
        return run(true, args);
    }

    private CliRun run(boolean terminal, String... args) {
        Confirmer confirmer = question -> {
            questions.add(question);
            return answer;
        };
        Host host = new Host(environment, directory, "Linux", confirmer,
                Clock.systemUTC(), current);
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        int code = Main.run(args, new PrintWriter(out, true), new PrintWriter(err, true), terminal, host);
        return new CliRun(code, out.toString(), err.toString());
    }

    /** A host of this computer whose standard input is {@code in}, for a command that reads it. */
    public Host host(InputStream in) {
        return new Host(environment, directory, "Linux",
                question -> Optional.empty(), Clock.systemUTC(), current, in, "cli");
    }

    /** The value of a tag as the device holds it. */
    public long integer(String name) {
        return ((CipValue.Integral) tags.get(name).elements().get(0)).value();
    }

    @Override
    public void close() {
        server.close();
    }
}
