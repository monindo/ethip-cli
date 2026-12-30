package com.monindo.protocol.ethip.cli;

import com.monindo.protocol.ethip.cli.config.Dirs;
import com.monindo.protocol.ethip.cli.config.Durations;
import com.monindo.protocol.ethip.cli.config.Profiles;
import com.monindo.protocol.ethip.cli.config.SiteProfile;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.safety.AuditTrail;
import com.monindo.protocol.ethip.client.ClientLimits;
import com.monindo.protocol.ethip.client.EthipClient;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * The settings of one run and its client: the site profile, the originator, the timeout and the audit trail. Made at
 * the first use; the client is made only by a command that talks to a device.
 */
public final class Session implements AutoCloseable {

    /** An originator identity. */
    public record Originator(int vendorId, long serial) {
    }

    private final Context context;
    private final Dirs dirs;
    private Optional<SiteProfile> profile;
    private EthipClient client;
    private AuditTrail audit;

    Session(Context context) {
        this.context = context;
        this.dirs = Dirs.of(context.host());
    }

    /** The directories of the CLI. */
    public Dirs dirs() {
        return dirs;
    }

    /** The site profiles. */
    public Profiles profiles() {
        return new Profiles(dirs);
    }

    /**
     * The profile of the run: {@code --site}, else {@code ETHIP_SITE}, else the default site. An empty {@code --site}
     * means no site, also when there is a default one.
     */
    public Optional<SiteProfile> profile() {
        if (profile == null) {
            String name = context.options().site() != null ? context.options().site()
                    : context.host().env("ETHIP_SITE").orElseGet(() -> profiles().defaultName().orElse(null));
            profile = name == null || name.isEmpty() ? Optional.empty() : Optional.of(profiles().load(name));
        }
        return profile;
    }

    /** Why the run is read-only whatever its site is, if it is: the option, the variable or the lock of the host. */
    public Optional<String> runLock() {
        if (context.options().readOnly()) {
            return Optional.of("--read-only is given");
        }
        if (context.host().env("ETHIP_READ_ONLY").filter("1"::equals).isPresent()) {
            return Optional.of("ETHIP_READ_ONLY=1 is set");
        }
        return context.host().lock();
    }

    /** Why the run is read-only, if it is. */
    public Optional<String> readOnlyReason() {
        Optional<String> run = runLock();
        if (run.isPresent()) {
            return run;
        }
        if (profile().filter(SiteProfile::readOnly).isPresent()) {
            return Optional.of("the site profile '" + profile().orElseThrow().name() + "' says read-only");
        }
        return Optional.empty();
    }

    /** The device of a specification or of a profile alias. */
    public Device device(String spec, OptionalInt slot) {
        String resolved = profile().map(p -> p.devices().get(spec)).orElse(null);
        int slash = spec.indexOf('/');
        if (resolved == null && slash > 0) {
            String head = profile().map(p -> p.devices().get(spec.substring(0, slash))).orElse(null);
            resolved = head == null ? null : head + spec.substring(slash);
        }
        return Device.parse(resolved == null ? spec : resolved, slot);
    }

    /** The originator identity, from {@code --originator} or the profile. */
    public Optional<Originator> originator() {
        String text = context.options().originator() != null ? context.options().originator()
                : profile().flatMap(SiteProfile::originator).orElse(null);
        if (text == null) {
            return Optional.empty();
        }
        String[] p = text.split(":", -1);
        try {
            if (p.length == 2) {
                int vendor = Integer.decode(p[0].strip());
                long serial = Long.decode(p[1].strip());
                if (vendor >= 0 && vendor <= 0xFFFF && serial >= 0 && serial <= 0xFFFF_FFFFL) {
                    return Optional.of(new Originator(vendor, serial));
                }
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new CliException(ExitCode.USAGE, "the originator is vendor:serial, for example 1234:1");
    }

    /** The originator, or a usage error that says why a command needs one. */
    public Originator requireOriginator(String what) {
        return originator().orElseThrow(() -> new CliException(ExitCode.USAGE, what + " needs your originator "
                + "identity: give --originator vendor:serial (your ODVA vendor id), or set 'originator' in the site "
                + "profile."));
    }

    /** The request timeout: {@code --timeout}, else the profile, else the library default. */
    public Duration timeout() {
        String text = context.options().timeout() != null ? context.options().timeout()
                : profile().flatMap(SiteProfile::timeout).orElse(null);
        if (text == null) {
            return ClientLimits.defaults().requestTimeout();
        }
        Duration d = Durations.parse(text).orElse(null);
        if (d == null || !Durations.within(d, Duration.ofMillis(100), Duration.ofSeconds(60))) {
            throw new CliException(ExitCode.USAGE, "--timeout is a duration from 100ms to 60s");
        }
        return d;
    }

    /** The connected client of the run. */
    public EthipClient client() {
        if (client == null) {
            ClientLimits d = ClientLimits.defaults();
            EthipClient.Builder b = EthipClient.builder()
                    .limits(new ClientLimits(d.requestsInFlightPerConnection(), d.queuedRequestsPerConnection(),
                            timeout(), d.reassemblyOctets(), d.tagsPerBrowse(), d.cachedTemplates(),
                            d.discoveryEntries()))
                    .anomalyReports(context.options().anomalyReports())
                    .diagnostics(context::libraryEvent);
            originator().ifPresent(o -> b.originator(o.vendorId(), o.serial()));
            client = b.build();
            client.connect();
        }
        return Objects.requireNonNull(client);
    }

    /** The audit trail of the run. */
    public AuditTrail audit() {
        if (audit == null) {
            audit = new AuditTrail(dirs.state(), UUID.randomUUID().toString(), context.host().clock());
        }
        return audit;
    }

    @Override
    public void close() {
        if (client != null) {
            client.close();
        }
    }
}
