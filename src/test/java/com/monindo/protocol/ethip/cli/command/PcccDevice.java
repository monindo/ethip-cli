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
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** A controller with PCCC data files on loopback, for the tests. Each file has one element. It has nothing else. */
final class PcccDevice implements Closeable {

    /** The data of each file, by number, as the SLC commands transfer it. */
    final Map<Integer, byte[]> files = new ConcurrentHashMap<>();
    /** The type and the data of each file, by number, as the typed commands of a PLC-5 transfer them. */
    final Map<Integer, byte[]> typed = new ConcurrentHashMap<>();
    /** The functions that this controller does not have. */
    final Set<Integer> refused = ConcurrentHashMap.newKeySet();
    final AtomicInteger writes = new AtomicInteger();
    private final ServerSocket socket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());

    PcccDevice() throws IOException {
        Thread.ofPlatform().daemon().start(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket client = socket.accept();
                    Thread.ofPlatform().daemon().start(() -> serve(client));
                } catch (IOException e) {
                    return;
                }
            }
        });
    }

    String address() {
        return "127.0.0.1:" + socket.getLocalPort();
    }

    private void serve(Socket client) {
        try (client) {
            DataInputStream in = new DataInputStream(client.getInputStream());
            while (true) {
                byte[] head = in.readNBytes(24);
                if (head.length < 24) {
                    return;
                }
                ByteBuffer h = little(head);
                byte[] data = in.readNBytes(h.getShort(2));
                int command = h.getShort(0);
                if (command == 0x66) {
                    return;
                }
                byte[] answer = switch (command) {
                    case 0x65 -> data;
                    case 0x6F -> message(data);
                    default -> new byte[0];
                };
                h.putShort(2, (short) answer.length).putInt(4, 1).putInt(8, command == 0x65 || command == 0x6F ? 0 : 1);
                client.getOutputStream().write(join(head, answer));
            }
        } catch (IOException e) {
            // The client is gone.
        }
    }

    /** The answer to an unconnected message: two CPF items, the second one with the request. */
    private byte[] message(byte[] data) {
        byte[] request = Arrays.copyOfRange(data, 16, data.length);
        byte[] pccc = Arrays.copyOfRange(request, 2 + 2 * request[1], request.length);
        byte[] reply = request[0] == 0x4B ? join(new byte[] {(byte) 0xCB, 0, 0, 0}, execute(pccc))
                : new byte[] {(byte) (request[0] | 0x80), 0, 8, 0};
        return join(Arrays.copyOf(data, 14), little(new byte[2]).putShort((short) reply.length).array(), reply);
    }

    private byte[] execute(byte[] request) {
        byte[] head = Arrays.copyOf(request, 11);
        head[7] |= 0x40;
        int function = request[11] & 0xFF;
        byte[] rest = Arrays.copyOfRange(request, 12, request.length);
        boolean slc = function == 0xA2 || function == 0xAA;
        // SLC: size, file, type, element, subelement. PLC-5: offset, total, then 0x06, file, element.
        int file = slc ? rest[1] : rest[5];
        Map<Integer, byte[]> store = slc ? files : typed;
        byte[] now = store.get(file);
        if (now == null || refused.contains(function) || slc && rest[0] > now.length || !slc && little(rest).getShort(2) > 1) {
            head[8] = (byte) 0xF0;
            return join(head, new byte[] {0x07});
        }
        byte[] value = Arrays.copyOfRange(rest, slc ? 5 : 7, rest.length);
        int words = now.length - 2;
        switch (function) {
            case 0xA2 -> {
                return join(head, Arrays.copyOf(now, rest[0]));
            }
            case 0x68 -> {
                return join(head, now);
            }
            case 0x01 -> {
                return join(head, Arrays.copyOfRange(now, words, now.length));
            }
            default -> {
                writes.incrementAndGet();
                store.put(file, function == 0x00 ? join(Arrays.copyOf(now, words), value) : value);
                return head;
            }
        }
    }

    static byte[] hex(String text) {
        return HexFormat.of().parseHex(text);
    }

    private static ByteBuffer little(byte[] octets) {
        return ByteBuffer.wrap(octets).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static byte[] join(byte[]... parts) {
        ByteBuffer out = ByteBuffer.allocate(Arrays.stream(parts).mapToInt(p -> p.length).sum());
        Arrays.stream(parts).forEach(out::put);
        return out.array();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
