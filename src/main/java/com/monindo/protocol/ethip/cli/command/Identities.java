package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.DeviceIdentity;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.MalformedMessageException;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.client.EthipClient;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** The identity of a device: from ListIdentity, or from the Identity object behind a route. */
final class Identities {

    private Identities() {
    }

    /** Reads the identity: ListIdentity for a direct device, the Identity object for a routed one. */
    static DeviceIdentity read(EthipClient client, Device device) {
        if (device.target().route().isEmpty()) {
            return BaseCommand.await(client.identify(device.target()));
        }
        CipData d = BaseCommand.await(client.getAllAttributes(device.target(), new ClassId(1), new InstanceId(1)));
        return parse(d);
    }

    /** The attributes 1 to 7 of the Identity object, as Get_Attributes_All gives them. */
    static DeviceIdentity parse(CipData d) {
        if (d.length() < 15 || d.length() < 15 + d.unsigned(14, 1)) {
            throw new MalformedMessageException("the identity reply is too short");
        }
        int length = (int) d.unsigned(14, 1);
        String name = new String(d.bytes(), 15, length, StandardCharsets.ISO_8859_1);
        return new DeviceIdentity((int) d.unsigned(0, 2), (int) d.unsigned(2, 2), (int) d.unsigned(4, 2),
                (int) d.unsigned(6, 1), (int) d.unsigned(7, 1), (int) d.unsigned(8, 2), d.unsigned(10, 4), name, 0xFF);
    }

    /** The JSON form. */
    static Map<String, Object> json(DeviceIdentity i) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("vendorId", i.vendorId());
        m.put("deviceType", i.deviceType());
        m.put("productCode", i.productCode());
        m.put("revision", i.revisionMajor() + "." + i.revisionMinor());
        m.put("status", i.status());
        m.put("serialNumber", i.serialNumber());
        m.put("productName", i.productName());
        return m;
    }
}
