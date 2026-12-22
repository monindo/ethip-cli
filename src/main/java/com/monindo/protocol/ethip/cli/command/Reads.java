package com.monindo.protocol.ethip.cli.command;

import com.monindo.protocol.ethip.AttributeId;
import com.monindo.protocol.ethip.CipData;
import com.monindo.protocol.ethip.CipValue;
import com.monindo.protocol.ethip.ClassId;
import com.monindo.protocol.ethip.InstanceId;
import com.monindo.protocol.ethip.TagName;
import com.monindo.protocol.ethip.TagValue;
import com.monindo.protocol.ethip.cli.Session;
import com.monindo.protocol.ethip.cli.resolve.DataRef;
import com.monindo.protocol.ethip.cli.resolve.Device;
import com.monindo.protocol.ethip.cli.resolve.Structures;
import com.monindo.protocol.ethip.cli.resolve.Values;
import com.monindo.protocol.ethip.client.logix.LogixClient;
import com.monindo.protocol.ethip.client.logix.LogixStructure;
import com.monindo.protocol.ethip.client.pccc.FileType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads one data name of a device. */
final class Reads {

    private Reads() {
    }

    /** A value: its JSON form, its data type and its table text. */
    record Value(Object json, String type, String text) {

        static Value of(TagValue v) {
            return new Value(Values.json(v), Values.typeOf(v).map(Enum::name).orElse("STRUCT"), Values.plain(v));
        }

        static Value of(CipData d) {
            return new Value(d.hex(), "octets", d.hex());
        }

        static Value of(List<String> strings) {
            Object json = strings.size() == 1 ? strings.get(0) : strings;
            return new Value(json, "STRING", String.join(" ", strings));
        }
    }

    /** Reads a tag; a structure shows its members when the device gives its template. */
    private static Value tag(LogixClient logix, TagName name, int count) {
        TagValue value = BaseCommand.await(logix.readTag(name, count));
        if (value.elements().get(0) instanceof CipValue.Structure structure) {
            var decoded = Structures.decode(logix, name, structure);
            if (decoded.isPresent()) {
                List<Object> json = new ArrayList<>();
                List<String> text = new ArrayList<>();
                for (LogixStructure s : decoded.get()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("structureHandle", s.value().handle());
                    m.put("hex", s.value().data().hex());
                    m.put("type", s.typeName());
                    m.put(s.asText().isPresent() ? "text" : "members", Structures.content(s));
                    json.add(m);
                    text.add(Structures.plain(s));
                }
                return new Value(json.size() == 1 ? json.get(0) : json, "STRUCT", String.join(" ", text));
            }
        }
        return Value.of(value);
    }

    /** Reads a tag, a PCCC address or a CIP path. */
    static Value read(Session session, Device device, DataRef ref, int count) {
        var client = session.client();
        return switch (ref) {
            case DataRef.Tag t -> tag(client.logix(device.target()), t.name(), count);
            case DataRef.Pccc p -> {
                session.requireOriginator("PCCC");
                var pccc = client.pccc(device.target());
                yield p.address().type() == FileType.STRING
                        ? Value.of(BaseCommand.await(pccc.readStrings(p.address(), count)))
                        : Value.of(BaseCommand.await(pccc.read(p.address(), count)));
            }
            case DataRef.Attribute a -> Value.of(BaseCommand.await(a.attribute().isPresent()
                    ? client.getAttribute(device.target(), new ClassId(a.classId()), new InstanceId(a.instance()),
                            new AttributeId(a.attribute().getAsInt()))
                    : client.getAllAttributes(device.target(), new ClassId(a.classId()),
                            new InstanceId(a.instance()))));
        };
    }
}
