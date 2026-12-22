package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.EthipException;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.client.EthipClient;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** The network settings of a device, from its TCP/IP Interface and Ethernet Link objects. */
final class Networks {

    private Networks() {
    }

    /**
     * Reads what the device gives.
     *
     * @param client the client
     * @param device the device
     * @param failed gets the name and the reason of each attribute that cannot be read
     * @return the values by name
     */
    static Map<String, Object> read(EthipClient client, Device device, BiConsumer<String, String> failed) {
        Map<String, Object> values = new LinkedHashMap<>();
        Reader r = (name, cls, attribute, decode) -> {
            try {
                CipData d = BaseCommand.await(client.getAttribute(device.target(), new ClassId(cls),
                        new InstanceId(1), new AttributeId(attribute)));
                values.put(name, decode.apply(d));
            } catch (EthipException | IndexOutOfBoundsException e) {
                failed.accept(name, e.getMessage());
            }
        };
        r.read("interfaceStatus", 0xF5, 1, d -> d.unsigned(0, 4));
        r.read("configurationCapability", 0xF5, 2, d -> d.unsigned(0, 4));
        r.read("configurationControl", 0xF5, 3, d -> d.unsigned(0, 4));
        r.read("interface", 0xF5, 5, Networks::configuration);
        r.read("hostName", 0xF5, 6, d -> text(d, 0));
        r.read("speedMbps", 0xF6, 1, d -> d.unsigned(0, 4));
        r.read("linkFlags", 0xF6, 2, d -> d.unsigned(0, 4));
        r.read("macAddress", 0xF6, 3, d -> HexFormat.ofDelimiter(":").formatHex(d.bytes()));
        return values;
    }

    @FunctionalInterface
    private interface Reader {
        void read(String name, int cls, int attribute, Function<CipData, Object> decode);
    }

    private static Object configuration(CipData d) {
        Map<String, Object> m = new LinkedHashMap<>();
        String[] names = {"address", "mask", "gateway", "nameServer", "nameServer2"};
        for (int i = 0; i < names.length; i++) {
            long v = d.unsigned(4 * i, 4);
            m.put(names[i], (v >>> 24) + "." + (v >>> 16 & 255) + "." + (v >>> 8 & 255) + "." + (v & 255));
        }
        m.put("domain", text(d, 20));
        return m;
    }

    private static String text(CipData d, int at) {
        int length = (int) d.unsigned(at, 2);
        return new String(d.bytes(), at + 2, length, StandardCharsets.ISO_8859_1);
    }
}
