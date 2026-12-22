package com.monindo.protocol.ethip.cli.serve;

import com.monindo.protocol.ethip.CipType;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.server.IpNetwork;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * A {@code serve} configuration.
 *
 * @param identity the identity of the device
 * @param bind the address to listen on
 * @param allowFrom the networks whose writes are accepted; empty: every write is refused
 * @param acceptExtraData whether a write with extra octets after its values is accepted
 * @param stateDir where accepted writes are kept
 * @param items the tags and assemblies
 */
public record ServeConfig(DeviceIdentity identity, InetSocketAddress bind, List<IpNetwork> allowFrom,
        boolean acceptExtraData, Optional<Path> stateDir, List<Item> items) {

    /** Copies the lists. */
    public ServeConfig {
        allowFrom = List.copyOf(allowFrom);
        items = List.copyOf(items);
    }

    /**
     * A tag or an assembly.
     *
     * @param name the tag name, or {@code assembly/N}
     * @param type the data type of a tag, {@code null} for an assembly
     * @param count the elements of a tag, or the octets of an assembly
     * @param instance the assembly instance, 0 for a tag
     * @param writable whether clients may write it
     * @param source where its value comes from
     * @param onWrite what runs for a write
     * @param statusTag a BOOL tag that is 0 while the source fails
     */
    public record Item(String name, CipType type, int count, int instance, boolean writable, Optional<Source> source,
            Optional<OnWrite> onWrite, Optional<String> statusTag) {

        /** Whether the item is an assembly. */
        public boolean assembly() {
            return type == null;
        }

        /** The octets of the value. */
        public int size() {
            return assembly() ? count : type.size() * count;
        }
    }

    /** Where a value comes from. */
    public sealed interface Source {

        /** The period, empty for a source that is not polled. */
        default Optional<Duration> every() {
            return Optional.empty();
        }

        /** A fixed value. */
        record Static(List<String> values) implements Source {
            /** Copies the values. */
            public Static {
                values = List.copyOf(values);
            }
        }

        /** The standard output of a program. */
        record Exec(List<String> argv, Duration period, Duration timeout) implements Source {
            /** Copies the arguments. */
            public Exec {
                argv = List.copyOf(argv);
            }

            @Override
            public Optional<Duration> every() {
                return Optional.of(period);
            }
        }

        /** The content of a file: text for a tag, raw octets for an assembly. */
        record FileRead(Path file, Duration period) implements Source {
            @Override
            public Optional<Duration> every() {
                return Optional.of(period);
            }
        }

        /** The body of an HTTP GET, or one value of a JSON body. */
        record Http(URI uri, Optional<String> pointer, Duration period, Duration timeout) implements Source {
            @Override
            public Optional<Duration> every() {
                return Optional.of(period);
            }
        }

        /** JSON lines on standard input. */
        record Stdin() implements Source {
        }

        /** A generated signal. */
        record Generated(Generator generator, double min, double max, int steps, Duration period) implements Source {
            @Override
            public Optional<Duration> every() {
                return Optional.of(period);
            }
        }
    }

    /** The signals of a generator. */
    public enum Generator {
        /** A sine between min and max. */
        SINE,
        /** From min to max, then from min again. */
        RAMP,
        /** Random values between min and max. */
        RANDOM,
        /** Min, max, min, max. */
        TOGGLE
    }

    /** The program that runs for a write; with {@code revert}, a failure refuses the write. */
    public record OnWrite(List<String> argv, Duration timeout, boolean revert) {
        /** Copies the arguments. */
        public OnWrite {
            argv = List.copyOf(argv);
        }
    }
}
