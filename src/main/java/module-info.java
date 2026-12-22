/**
 * The {@code ethip} command. The module exports no package: its reference is the command reference, which
 * {@code ethip describe} gives in JSON. The command classes are open to picocli only, which sets their options.
 */
module com.monindo.protocol.ethip.cli {
    requires com.monindo.protocol.ethip.client;
    requires com.monindo.protocol.ethip.server;
    requires java.logging;
    requires java.net.http;
    requires jdk.httpserver;
    requires jdk.unsupported;
    requires info.picocli;
    requires org.snakeyaml.engine;

    opens com.monindo.protocol.ethip.cli to info.picocli;
    opens com.monindo.protocol.ethip.cli.command to info.picocli;
}
