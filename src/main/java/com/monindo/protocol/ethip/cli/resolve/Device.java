package com.monindo.protocol.ethip.cli.resolve;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipPath;
import com.monindo.protocol.ethip.Route;
import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.output.Text;
import com.monindo.protocol.ethip.client.EthipTarget;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * A device as the command line names it: {@code host[:port]}, optionally followed by a route
 * ({@code /port,link[,port,link...]}).
 *
 * @param spec the text of the address and route, after the aliases
 * @param target the address and route for the client
 */
public record Device(String spec, EthipTarget target) {

    /** The text that a user sees. */
    @Override
    public String toString() {
        return spec;
    }

    /**
     * Reads a device specification.
     *
     * @param spec {@code host[:port][/port,link...]}; an IPv6 address is in brackets
     * @param slot a backplane slot to add to the route
     * @throws CliException with {@link ExitCode#USAGE} for a specification that does not read
     */
    public static Device parse(String spec, OptionalInt slot) {
        int slash = spec.indexOf('/');
        String address = slash < 0 ? spec : spec.substring(0, slash);
        InetSocketAddress at = address(address, EthipTarget.DEFAULT_PORT);
        List<CipPath.Port> hops = new ArrayList<>();
        if (slash >= 0) {
            String[] parts = spec.substring(slash + 1).split(",", -1);
            if (parts.length % 2 != 0 || parts.length > 2 * Route.MAX_HOPS) {
                throw bad(spec, "a route is pairs of port and link, for example /1,0");
            }
            for (int i = 0; i < parts.length; i += 2) {
                int port = number(parts[i], 1, 0xFFFF, spec);
                int link = number(parts[i + 1], 0, 255, spec);
                hops.add(new CipPath.Port(port, CipData.of(new byte[] {(byte) link})));
            }
        }
        if (slot.isPresent()) {
            if (!hops.isEmpty()) {
                throw bad(spec, "give a route or --slot, not both");
            }
            if (slot.getAsInt() < 0 || slot.getAsInt() > 255) {
                throw bad(spec, "a slot is 0 to 255");
            }
            hops.addAll(Route.backplane(slot.getAsInt()).hops());
        }
        String shown = slot.isPresent() ? spec + "/1," + slot.getAsInt() : spec;
        return new Device(shown, new EthipTarget(at, new Route(hops)));
    }

    /** A {@code host[:port]} as a socket address. */
    public static InetSocketAddress address(String text, int defaultPort) {
        String host = text;
        String port = null;
        if (text.startsWith("[")) {
            int end = text.indexOf(']');
            if (end < 0) {
                throw bad(text, "a '[' has no ']'");
            }
            host = text.substring(1, end);
            String rest = text.substring(end + 1);
            if (!rest.isEmpty()) {
                if (!rest.startsWith(":")) {
                    throw bad(text, "after ']' comes ':port'");
                }
                port = rest.substring(1);
            }
        } else if (text.indexOf(':') >= 0 && text.indexOf(':') == text.lastIndexOf(':')) {
            host = text.substring(0, text.indexOf(':'));
            port = text.substring(text.indexOf(':') + 1);
        }
        if (host.isBlank()) {
            throw bad(text, "the host is missing");
        }
        InetSocketAddress a = new InetSocketAddress(host, port == null ? defaultPort : number(port, 1, 0xFFFF, text));
        if (a.isUnresolved()) {
            throw bad(text, "the host name is unknown");
        }
        return a;
    }

    private static int number(String text, int min, int max, String spec) {
        try {
            int n = Integer.parseInt(text.strip());
            if (n >= min && n <= max) {
                return n;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw bad(spec, "'" + text + "' is not a number from " + min + " to " + max);
    }

    private static CliException bad(String spec, String why) {
        return new CliException(ExitCode.USAGE, "device '" + Text.oneLine(spec) + "': " + why);
    }
}
