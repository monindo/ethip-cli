package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.Host;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.server.IpNetwork;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The addresses that more than one client can have, because a gateway or a proxy puts its own address in place of
 * theirs. The environment variable {@link #ENV} gives them. An allow-list selects clients by address, so an entry that
 * holds one of these addresses would allow clients that nobody named: it is a configuration error.
 */
public final class SharedAddresses {

    /** The environment variable: addresses and networks, with commas between them. Not set or empty: none. */
    public static final String ENV = "ETHIP_SHARED_ADDRESSES";

    /** No shared address: every entry passes. */
    public static final SharedAddresses NONE = new SharedAddresses(List.of());

    private final List<Block> blocks;

    /** A network as it is written, with its first part as an address. */
    private record Block(String text, InetAddress address, IpNetwork network) {

        static Optional<Block> of(String text) {
            int slash = text.indexOf('/');
            return Networks.network(text).map(n -> new Block(text,
                    Networks.address(slash < 0 ? text : text.substring(0, slash)).orElseThrow(), n));
        }

        /** Two networks have a common address exactly when one of them holds the address of the other. */
        boolean overlaps(Block other) {
            return network.contains(other.address) || other.network.contains(address);
        }
    }

    private SharedAddresses(List<Block> blocks) {
        this.blocks = List.copyOf(blocks);
    }

    /**
     * Reads the variable of a computer.
     *
     * @param host the computer
     * @return its shared addresses
     * @throws CliException a usage error, if the variable holds something else than addresses and networks
     */
    public static SharedAddresses of(Host host) {
        Optional<String> value = host.env(ENV);
        if (value.isEmpty()) {
            return NONE;
        }
        List<Block> blocks = new ArrayList<>();
        for (String part : value.get().split(",", -1)) {
            blocks.add(Block.of(part.strip()).orElseThrow(() -> new CliException(ExitCode.USAGE, ENV + ": '"
                    + Text.oneLine(part) + "' is not an IP address or a network, for example 192.0.2.0/24")));
        }
        return new SharedAddresses(blocks);
    }

    /**
     * Says why an allow-list cannot hold an entry.
     *
     * @param entry a valid address or network, as it is written in the allow-list
     * @return the reason, or nothing if the entry holds no shared address
     */
    public Optional<String> refusal(String entry) {
        Block wanted = Block.of(entry).orElseThrow(() -> new IllegalArgumentException("not a network"));
        return blocks.stream().filter(wanted::overlaps).findFirst().map(b -> "'" + entry + "' holds addresses of "
                + b.text() + " in " + ENV + ": clients behind a gateway or a proxy share them, so the entry can allow "
                + "clients that you did not name");
    }
}
