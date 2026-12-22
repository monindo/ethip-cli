package com.monindo.protocol.ethip.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.monindo.protocol.ethip.cli.TestSite;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** The opt-in of {@code sim} and {@code serve} for clients that send extra octets with a write. */
@Timeout(60)
class ExtraDataTest {

    @TempDir
    private Path dir;

    @Test
    void simAndServeTakeTheSetting() throws IOException {
        Files.writeString(dir.resolve("tags.csv"), "name,type,count\nCounter,DINT,1\n");
        Files.writeString(dir.resolve("serve.yaml"), """
                device: { vendor-id: 65534, serial: 1, name: Test }
                network: { bind: 127.0.0.1 }
                writes: { accept-extra-data: true }
                tags:
                  - { name: Counter, type: DINT }
                """);
        int port;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = s.getLocalPort();
        }
        try (TestSite site = new TestSite(dir)) {
            assertThat(site.run("serve", dir.resolve("serve.yaml").toString(), "--check").code()).isZero();
            assertThat(site.run("--originator", "65534:1", "sim", "--tags", dir.resolve("tags.csv").toString(),
                    "--bind", "127.0.0.1:" + port, "--accept-extra-data", "--duration", "1s").code()).isZero();
        }
    }
}
