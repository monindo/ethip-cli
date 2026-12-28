package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.server.IpNetwork;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Addresses and networks written as numbers, as the allow-lists take them: a name is never looked up. */
public final class Networks {

    private static final Pattern IPV4 = Pattern.compile(
            "((25[0-5]|2[0-4][0-9]|1?[0-9]?[0-9])\\.){3}(25[0-5]|2[0-4][0-9]|1?[0-9]?[0-9])");
    private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");

    private Networks() {
    }

    /** The IP address that the text writes, or nothing. */
    public static Optional<InetAddress> address(String text) {
        if (!IPV4.matcher(text).matches() && !IPV6.matcher(text).matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(InetAddress.getByName(text));
        } catch (UnknownHostException e) {
            return Optional.empty();
        }
    }

    /** An address, or a network such as {@code 192.0.2.0/24}; nothing for any other text. */
    public static Optional<IpNetwork> network(String text) {
        int slash = text.indexOf('/');
        return address(slash < 0 ? text : text.substring(0, slash)).flatMap(a -> {
            int bits = a.getAddress().length * 8;
            try {
                return Optional.of(new IpNetwork(a, slash < 0 ? bits : Integer.parseInt(text.substring(slash + 1))));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        });
    }

    /**
     * The networks of a repeatable allow-list option. A wrong value, too many values and a value that holds a shared
     * address are usage errors.
     */
    public static List<IpNetwork> option(String name, List<String> values, SharedAddresses shared) {
        if (values.size() > Limits.MAX_ALLOWED_NETWORKS) {
            throw new CliException(ExitCode.USAGE, name + ": at most " + Limits.MAX_ALLOWED_NETWORKS + " addresses");
        }
        return values.stream().map(v -> {
            IpNetwork n = network(v).orElseThrow(() -> new CliException(ExitCode.USAGE, name + ": '"
                    + Text.oneLine(v) + "' is not an IP address or a network, for example 192.0.2.0/24"));
            shared.refusal(v).ifPresent(reason -> {
                throw new CliException(ExitCode.USAGE, name + ": " + reason);
            });
            return n;
        }).toList();
    }
}
