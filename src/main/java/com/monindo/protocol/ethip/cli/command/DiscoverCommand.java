package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.cli.CliException;
import com.monindo.protocol.ethip.cli.Context;
import com.monindo.protocol.ethip.cli.ExitCode;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.Limits;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.output.Table;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.client.DiscoveredDevice;
import com.monindo.protocol.ethip.client.EthipTarget;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/** {@code ethip discover}: ListIdentity to a broadcast address. */
@Command(name = "discover", description = "Find the devices of a subnet with ListIdentity. Needs --broadcast or a "
        + "site profile.")
public final class DiscoverCommand extends BaseCommand {

    @Option(names = "--wait", paramLabel = "DURATION", description = "How long to collect answers, at most 60s. "
            + "Default: 3s.")
    private String wait;

    /** Makes the command. */
    public DiscoverCommand(Context context) {
        super(context, "discover");
    }

    /** The broadcast address of the run. */
    static InetSocketAddress broadcast(Context context) {
        String text = context.options().broadcast() != null ? context.options().broadcast()
                : context.session().profile().flatMap(SiteProfile::broadcast).orElse(null);
        if (text == null) {
            throw new CliException(ExitCode.USAGE, "discovery needs the broadcast address of your subnet: give "
                    + "--broadcast 192.0.2.255, or set 'broadcast' in the site profile.");
        }
        return Device.address(text, EthipTarget.DEFAULT_PORT);
    }

    @Override
    public Integer call() {
        format();
        Duration window = Limits.DISCOVER_WAIT;
        if (wait != null) {
            window = Durations.parse(wait).filter(d -> !d.isZero() && d.compareTo(Duration.ofSeconds(60)) <= 0)
                    .orElseThrow(() -> new CliException(ExitCode.USAGE, "--wait is a duration up to 60s"));
        }
        InetSocketAddress to = broadcast(context);
        List<DiscoveredDevice> found = await(context.session().client().discover(to, window));
        Table table = new Table("ADDRESS", "VENDOR", "TYPE", "CODE", "REVISION", "SERIAL", "PRODUCT");
        List<Object> list = new ArrayList<>();
        for (DiscoveredDevice d : found) {
            String address = d.source().getAddress().getHostAddress();
            var i = d.identity();
            table.row(address, i.vendorId(), i.deviceType(), i.productCode(),
                    i.revisionMajor() + "." + i.revisionMinor(), i.serialNumber(), i.productName());
            Map<String, Object> m = map("address", address);
            m.putAll(Identities.json(i));
            list.add(m);
        }
        emitTable(map("devices", list), table);
        if (found.isEmpty()) {
            context.note("note: no device answered in " + Durations.format(window) + ".");
        }
        return ExitCode.SUCCESS.code();
    }
}
