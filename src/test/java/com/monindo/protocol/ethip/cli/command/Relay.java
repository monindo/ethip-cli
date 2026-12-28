package com.monindo.protocol.ethip.cli.command;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.CopyOnWriteArrayList;

/** Loopback TCP between the command and a server: it notes each CIP service, and can cut the network. */
final class Relay implements Closeable {

    /** What happens to the reply of a request. */
    enum Reply {
        /** It goes to the command. */
        PASS,
        /** The connection closes in its place. */
        CUT,
        /** The connection closes in its place, and no other one opens. */
        DEAD
    }

    /** Decides for each request, by its service code. */
    interface Rule {
        /** The fate of the reply. */
        Reply of(int service);
    }

    /** The code of each CIP request, also those inside a Multiple Service Packet. */
    final Set<Integer> services = new ConcurrentSkipListSet<>();
    /** The packet intervals of each Forward_Open, in microseconds: to the device, from the device. */
    final List<List<Integer>> intervals = new CopyOnWriteArrayList<>();
    private final ServerSocket socket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    private final int port;
    private final Rule rule;

    Relay(String device, Rule rule) throws IOException {
        this.port = Integer.parseInt(device.substring(device.indexOf(':') + 1));
        this.rule = rule;
        Thread.ofPlatform().daemon().start(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket client = socket.accept();
                    Thread.ofPlatform().daemon().start(() -> relay(client));
                } catch (IOException e) {
                    return;
                }
            }
        });
    }

    String address() {
        return "127.0.0.1:" + socket.getLocalPort();
    }

    private void relay(Socket client) {
        try (client; Socket server = new Socket(InetAddress.getLoopbackAddress(), port)) {
            DataInputStream requests = new DataInputStream(client.getInputStream());
            DataInputStream replies = new DataInputStream(server.getInputStream());
            while (true) {
                byte[] request = message(requests);
                int service = service(request);
                server.getOutputStream().write(request);
                if (request[0] == 0x66) {
                    return;
                }
                byte[] reply = message(replies);
                Reply fate = service < 0 ? Reply.PASS : rule.of(service);
                if (fate == Reply.DEAD) {
                    socket.close();
                }
                if (fate != Reply.PASS) {
                    return;
                }
                client.getOutputStream().write(reply);
            }
        } catch (IOException e) {
            // One side is gone.
        }
    }

    private static byte[] message(DataInputStream in) throws IOException {
        byte[] head = new byte[24];
        in.readFully(head);
        byte[] data = new byte[little(head).getShort(2) & 0xFFFF];
        in.readFully(data);
        byte[] all = Arrays.copyOf(head, head.length + data.length);
        System.arraycopy(data, 0, all, head.length, data.length);
        return all;
    }

    /** The service of a request, or -1 for a message of the encapsulation. */
    private int service(byte[] message) {
        // Header, interface handle, timeout, item count, then the address item and the data item.
        int at = switch (message[0]) {
            case 0x6F -> 40;
            // A connected message has a connection id and a sequence number more.
            case 0x70 -> 46;
            default -> -1;
        };
        if (at < 0) {
            return at;
        }
        note(Arrays.copyOfRange(message, at, message.length));
        return message[at] & 0xFF;
    }

    private void note(byte[] request) {
        int service = request[0] & 0xFF;
        services.add(service);
        if (service == 0x54) {
            int data = 2 + 2 * request[1];
            intervals.add(List.of(little(request).getInt(data + 22), little(request).getInt(data + 28)));
        }
        if (service == 0x0A) {
            byte[] data = Arrays.copyOfRange(request, 2 + 2 * request[1], request.length);
            for (int i = 0; i < little(data).getShort(0); i++) {
                note(Arrays.copyOfRange(data, little(data).getShort(2 + 2 * i), data.length));
            }
        }
    }

    private static ByteBuffer little(byte[] octets) {
        return ByteBuffer.wrap(octets).order(ByteOrder.LITTLE_ENDIAN);
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
